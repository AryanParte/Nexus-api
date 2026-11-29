import assert from "node:assert/strict";
import { mkdir, readFile, writeFile } from "node:fs/promises";
import { createHash, randomUUID } from "node:crypto";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { chromium } from "playwright";
const root = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  "../..",
);
const base = new URL(process.env.NEXUS_BASE_URL || "http://127.0.0.1:9080");
assert.ok(
  base.protocol === "http:" &&
    ["localhost", "127.0.0.1", "[::1]"].includes(base.hostname) &&
    !base.username &&
    !base.password &&
    base.pathname === "/" &&
    !base.search &&
    !base.hash,
);
const out = path.resolve(
  process.env.NEXUS_EVIDENCE_DIR ||
    path.join(root, "work/evidence/phase8-browser"),
);
await mkdir(out, { recursive: true });
const report = {
  status: "RUNNING",
  checks: [],
  screenshots: [],
  unexpectedErrors: [],
  startedAt: new Date().toISOString(),
};
const save = () =>
  writeFile(
    path.join(out, "workflow-report.json"),
    JSON.stringify(report, null, 2) + "\n",
  );
await save();
let browser, context, page;
function record(name) {
  report.checks.push({ name, status: "PASS" });
  console.log("PASS " + name);
}
async function shot(name) {
  await page.evaluate(() => window.scrollTo(0, 0));
  const file = path.join(out, name + ".png");
  await page.screenshot({ path: file, fullPage: true, animations: "disabled" });
  report.screenshots.push({
    path: path.relative(root, file),
    sha256: createHash("sha256")
      .update(await readFile(file))
      .digest("hex"),
  });
}
async function navigate(route) {
  await page.goto(base.origin + "/#" + route);
}
async function get(route) {
  const r = await context.request.get(base.origin + "/api/v1" + route);
  assert.equal(r.status(), 200);
  return r.json();
}
async function patch(route, data) {
  const r = await context.request.patch(base.origin + "/api/v1" + route, {
    data,
    headers: { "X-Nexus-Request": "1" },
  });
  assert.equal(r.status(), 200);
  return r.json();
}
async function exportReport(button) {
  const pending = page.waitForEvent("download");
  await page.getByRole("button", { name: button, exact: true }).click();
  const download = await pending;
  return JSON.parse(await readFile(await download.path(), "utf8"));
}
try {
  browser = await chromium.launch({ headless: true });
  context = await browser.newContext({
    viewport: { width: 1440, height: 1000 },
  });
  context.setDefaultTimeout(15000);
  page = await context.newPage();
  await context.route("**/*", (route) =>
    new URL(route.request().url()).origin === base.origin
      ? route.continue()
      : route.abort(),
  );
  page.on("pageerror", (e) => report.unexpectedErrors.push(e.message));
  page.on("console", (message) => {
    if (message.type() !== "error") return;
    const expectedConflictOrOutage = /status of (409|503)/.test(message.text())
      && message.location().url.startsWith(base.origin + "/api/v1/apis");
    if (!expectedConflictOrOutage) report.unexpectedErrors.push(message.text());
  });
  page.on("request", (r) => {
    const headers = r.headers();
    if ("x-nexus-runner" in headers)
      report.unexpectedErrors.push("Browser sent a runner credential");
    if (new URL(r.url()).origin !== base.origin)
      report.unexpectedErrors.push("External request " + r.url());
  });
  await navigate("registry");
  await page
    .getByRole("heading", { name: "API registry", exact: true })
    .waitFor();
  const suffix = randomUUID().slice(0, 8),
    apiName = "browser-orders-" + suffix,
    consumerName = "browser-invoice-" + suffix;
  const register = page.getByRole("form", { name: "Register an API" });
  await register.getByLabel("API name", { exact: true }).fill("Invalid name");
  assert.equal(await register.getByLabel("API name", { exact: true }).evaluate(input => input.checkValidity()), false);
  await register.getByLabel("API name", { exact: true }).fill(apiName);
  await register.getByLabel("Owner", { exact: true }).fill("commerce-platform");
  await register
    .getByLabel("Description")
    .fill("Orders API for downstream billing and fulfillment.");
  await register.getByRole("button", { name: "Register API" }).click();
  await page.getByRole("heading", { name: apiName, exact: true }).waitFor();
  const apiId = page.url().split("#api/")[1];
  assert.ok(apiId);
  report.apiId = apiId;
  await page.getByLabel("Version line name").fill("invalid/line");
  assert.equal(await page.getByLabel("Version line name").evaluate(input => input.checkValidity()), false);
  await page.getByLabel("Version line name").fill("v1");
  await page
    .getByRole("button", { name: "Add version line", exact: true })
    .click();
  await page.getByRole("heading", { name: "Upload a specification" }).waitFor();
  const original = await readFile(
    path.join(root, "api/examples/orders-v1.json"),
    "utf8",
  );
  await page.getByLabel("Revision label", { exact: true }).fill("1.0.0");
  await page
    .getByLabel("OpenAPI file")
    .setInputFiles({
      name: "orders-v1.json",
      mimeType: "application/json",
      buffer: Buffer.from(original),
    });
  await page
    .getByRole("button", { name: "Upload specification", exact: true })
    .click();
  await page.getByText("1.0.0", { exact: true }).waitFor();
  const [line] = await get("/apis/" + apiId + "/lines");
  const [revision] = await get("/lines/" + line.id + "/revisions");
  record("register-api-line-and-upload-through-ui");
  await navigate("consumers");
  const create = page.getByRole("form", { name: "Register a consumer" });
  await create.getByLabel("Consumer name", { exact: true }).fill(consumerName);
  await create.getByLabel("Consumer owner").fill("finance");
  await create
    .getByRole("button", { name: "Register consumer", exact: true })
    .click();
  await page.getByText(consumerName, { exact: true }).first().waitFor();
  await page.getByLabel("API", { exact: true }).selectOption(apiId);
  await page.getByLabel("Version line", { exact: true }).selectOption(line.id);
  const bind = page.getByRole("form", { name: "Bind a consumer" });
  await bind
    .getByLabel("Consumer to bind")
    .selectOption({ label: consumerName });
  await bind.getByRole("button", { name: "Add binding" }).click();
  await page.getByRole("heading", { name: "Consumer expectations" }).waitFor();
  const pact = JSON.parse(
    await readFile(
      path.join(
        root,
        "examples/consumers/target/pacts/invoice-worker-OrdersProvider.json",
      ),
      "utf8",
    ),
  );
  pact.consumer.name = consumerName;
  await page.getByLabel("Consumer build SHA-256").fill("a".repeat(64));
  await page
    .getByLabel("Pact file")
    .setInputFiles({
      name: "invoice.json",
      mimeType: "application/json",
      buffer: Buffer.from(JSON.stringify(pact)),
    });
  await page
    .getByRole("button", { name: "Register contract", exact: true })
    .click();
  await page
    .getByRole("link", { name: "Download Pact", exact: true })
    .waitFor();
  const selection = page.getByRole("form", {
    name: "Select the required contract",
  });
  await selection
    .getByLabel("Required contract", { exact: true })
    .selectOption({ index: 1 });
  await selection.getByRole("checkbox").check();
  await selection
    .getByRole("button", { name: "Protect this contract" })
    .click();
  await page.getByText("Protected", { exact: true }).waitFor();
  const migration = page.getByRole("form", { name: "Start a migration" });
  await migration.getByRole("checkbox").check();
  await migration.getByRole("button", { name: "Mark migrating" }).click();
  await page.getByText("Migration is in progress.", { exact: false }).waitFor();
  record("register-consumer-contract-pin-and-start-protected-migration");
  await shot("consumers");
  await navigate("api/" + apiId);
  await page.getByRole("heading", { name: "Upload a specification" }).waitFor();
  const broken = JSON.parse(original);
  broken.paths = {};
  await page.getByLabel("Revision label").fill("2.0.0-candidate");
  await page
    .getByLabel("OpenAPI file")
    .setInputFiles({
      name: "breaking.json",
      mimeType: "application/json",
      buffer: Buffer.from(JSON.stringify(broken)),
    });
  await page
    .getByRole("button", { name: "Upload specification", exact: true })
    .click();
  await page.getByText("2.0.0-candidate", { exact: true }).waitFor();
  const candidate = (await get("/lines/" + line.id + "/revisions")).find(
    (r) => r.label === "2.0.0-candidate",
  );
  await shot("registry");
  await navigate("compare");
  await page.getByLabel("API", { exact: true }).selectOption(apiId);
  await page.getByLabel("Baseline version line").selectOption(line.id);
  await page.getByLabel("Candidate version line").selectOption(line.id);
  await page.getByLabel("Baseline revision").selectOption(revision.id);
  await page.getByLabel("Candidate revision").selectOption(candidate.id);
  await page
    .getByRole("button", { name: "Compare specifications", exact: true })
    .click();
  await page
    .getByRole("heading", { name: "Breaking changes detected" })
    .waitFor();
  await page.getByText(consumerName, { exact: true }).waitFor();
  await page.getByText("Migration guidance", { exact: true }).waitFor();
  await page
    .getByRole("button", { name: "Informational", exact: true })
    .click();
  await page.getByText("No findings in this category.").waitFor();
  await page.getByRole("button", { name: "Blocking", exact: true }).click();
  await page
    .getByText("API path removed without deprecation", { exact: true })
    .waitFor();
  const analysis = await exportReport("Export report JSON");
  assert.equal(analysis.structuralDecision, "BLOCK");
  assert.equal(
    analysis.consumers.find((c) => c.consumer_name === consumerName).status,
    "MIGRATING",
  );
  report.analysisId = analysis.id;
  record("compare-filter-impact-migration-guidance-and-json-export");
  await shot("compatibility");
  await navigate("releases");
  await page.getByText("Evaluate a release candidate", { exact: true }).click();
  const builder = page.getByRole("form", {
    name: "Evaluate a release candidate",
  });
  await builder
    .getByLabel("Provider image ID")
    .fill("sha256:" + "0".repeat(64));
  await builder.getByLabel("Configuration SHA-256").fill("0".repeat(64));
  const surface = builder.getByRole("region", { name: "Served surface 1" });
  await surface.getByLabel("API", { exact: true }).selectOption(apiId);
  await surface
    .getByLabel("Version line", { exact: true })
    .selectOption(line.id);
  await surface.getByLabel("Served revision").selectOption(candidate.id);
  await surface.getByLabel("Analysis baseline").selectOption(revision.id);
  await surface.getByRole("checkbox").check();
  await builder
    .getByRole("button", { name: "Evaluate compatibility gate" })
    .click();
  await page.getByRole("heading", { name: "Release is blocked" }).waitFor();
  const decision = await exportReport("Export decision JSON");
  assert.equal(decision.decision, "BLOCK");
  assert.ok(decision.reasons.length);
  report.decisionId = decision.id;
  await page.reload();
  await page.getByRole("heading", { name: "Release is blocked" }).waitFor();
  await navigate("releases");
  await page.locator('a[href="#decision/' + decision.id + '"]').click();
  await page.getByRole("heading", { name: "Release is blocked" }).waitFor();
  record("structured-release-evaluation-history-and-reload");
  let api = await get("/apis/" + apiId);
  api = await patch("/apis/" + apiId, {
    owner: api.owner,
    description: "Concurrent edit",
    expectedRevision: api.revision,
  });
  await page.getByRole("button", { name: "Check current state" }).click();
  await page
    .getByText("Registry changed since this decision.", { exact: false })
    .waitFor();
  record("stale-release-evidence-is-visible");
  await shot("release-decision");
  await navigate("api/" + apiId);
  await page.getByText("Edit API details", { exact: true }).click();
  await page.getByLabel("API owner", { exact: true }).fill("reviewed-owner");
  await patch("/apis/" + apiId, {
    owner: api.owner,
    description: "Another concurrent edit",
    expectedRevision: api.revision,
  });
  await page.getByRole("button", { name: "Save details" }).click();
  await page
    .getByRole("alert")
    .getByText("STALE_REVISION", { exact: false })
    .waitFor();
  record("optimistic-conflict-retains-form-and-requires-review");
  if (process.env.NEXUS_PACT_EVIDENCE) {
    const real = JSON.parse(
      await readFile(process.env.NEXUS_PACT_EVIDENCE, "utf8"),
    );
    await navigate("verification/" + real.modes["wrong-type"].verification.id);
    await page
      .getByRole("heading", { name: "Selected interactions failed" })
      .waitFor();
    await page.getByText("invoice-worker", { exact: true }).waitFor();
    record("real-pact-failure-visible-separately-from-structural-impact");
    await shot("verification");
  }
  await navigate("registry");
  await page
    .getByRole("heading", { name: "API registry", exact: true })
    .waitFor();
  await page
    .getByRole("navigation")
    .getByRole("link", { name: "Compatibility", exact: true })
    .focus();
  await page.keyboard.press("Enter");
  await page
    .getByRole("heading", { name: "Compatibility", exact: true })
    .waitFor();
  record("keyboard-navigation");
  await page.setViewportSize({ width: 390, height: 844 });
  await navigate("analysis/" + analysis.id);
  await page
    .getByRole("heading", { name: "Breaking changes detected" })
    .waitFor();
  const width = await page.evaluate(() => ({
    viewport: innerWidth,
    document: document.documentElement.scrollWidth,
  }));
  assert.ok(width.document <= width.viewport, JSON.stringify(width));
  record("mobile-report-without-page-overflow");
  await shot("mobile-report");
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.route("**/api/v1/apis?*", (route) =>
    route.fulfill({
      status: 503,
      contentType: "application/problem+json",
      body: JSON.stringify({
        detail: "Database temporarily unavailable.",
        code: "DATABASE_UNAVAILABLE",
        requestId: "phase8-controlled-outage",
      }),
    }),
  );
  await navigate("registry");
  await page
    .getByRole("alert")
    .getByText("phase8-controlled-outage", { exact: false })
    .waitFor();
  await page.unroute("**/api/v1/apis?*");
  await page.getByRole("button", { name: "Refresh registry" }).click();
  await page.getByRole("heading", { name: apiName, exact: true }).waitFor();
  assert.equal(await page.getByRole("alert").count(), 0);
  record("unavailable-registry-and-explicit-retry");
  assert.deepEqual(report.unexpectedErrors, []);
  record("no-script-errors-external-requests-or-runner-credentials");
  report.status = "PASS";
} catch (e) {
  report.status = "FAIL";
  report.error = String(e.stack || e);
  console.error(report.error);
  if (page) await shot("failure").catch(() => {});
  process.exitCode = 1;
} finally {
  if (context) await context.close();
  if (browser) await browser.close();
  report.finishedAt = new Date().toISOString();
  await save();
  console.log(report.status + ": " + out);
}
