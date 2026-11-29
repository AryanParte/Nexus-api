import { chromium } from "playwright";
import { mkdir, writeFile, readFile } from "node:fs/promises";
import { createHash } from "node:crypto";
import path from "node:path";
const base = process.env.NEXUS_BASE_URL,
  grafana = process.env.NEXUS_GRAFANA_URL,
  out = process.env.NEXUS_EVIDENCE_DIR;
for (const url of [base, grafana])
  if (!["127.0.0.1", "localhost"].includes(new URL(url).hostname))
    throw Error("Loopback only");
const evidence = JSON.parse(
  await readFile(process.env.NEXUS_RELEASE_EVIDENCE, "utf8"),
);
await mkdir(out, { recursive: true });
const browser = await chromium.launch({ headless: true });
const report = { status: "RUNNING", checks: [], screenshots: [] };
try {
  const page = await browser.newPage({
    viewport: { width: 1440, height: 1000 },
  });
  const errors = [];
  page.on("pageerror", (e) => errors.push(String(e)));
  async function capture(name) {
    const file = path.join(out, name + ".png");
    await page.screenshot({ path: file, fullPage: true });
    report.screenshots.push({
      path: file,
      sha256: createHash("sha256")
        .update(await readFile(file))
        .digest("hex"),
    });
  }
  await page.goto(base + "/#decision/" + evidence.unsafe.decision.id);
  await page.getByRole("heading", { name: "Release is blocked" }).waitFor();
  await page
    .getByText("STRUCTURAL_EVIDENCE_REQUIRED", { exact: true })
    .waitFor();
  await page
    .getByText("TRUSTED_CONTRACT_EVIDENCE_REQUIRED", { exact: true })
    .waitFor();
  await capture("unsafe-release");
  report.checks.push(
    "Real unsafe candidate shows structural and consumer blockers",
  );

  await page.goto(base + "/#consumers");
  await page
    .getByLabel("API", { exact: true })
    .selectOption(evidence.seed.apiId);
  await page
    .getByLabel("Version line", { exact: true })
    .selectOption(evidence.seed.lines.v1);
  const invoice = page.locator("li").filter({
    has: page.getByRole("button", { name: "invoice-worker", exact: true }),
  });
  const fulfillment = page.locator("li").filter({
    has: page.getByRole("button", {
      name: "fulfillment-worker",
      exact: true,
    }),
  });
  await invoice.getByText("RETIRED", { exact: true }).waitFor();
  await invoice.getByText("Historical contract", { exact: true }).waitFor();
  await fulfillment.getByText("ACTIVE", { exact: true }).waitFor();
  await capture("v1-consumers");
  await page
    .getByLabel("Version line", { exact: true })
    .selectOption(evidence.seed.lines.v2);
  await invoice.getByText("ACTIVE", { exact: true }).waitFor();
  await capture("v2-consumer");
  report.checks.push(
    "Migrated invoice is active on v2 while fulfillment stays protected on v1",
  );

  await page.goto(base + "/#attempt/" + evidence.interruption.attemptId);
  await page.getByText("RECOVERED", { exact: true }).waitFor();
  await page.getByRole("heading", { name: "Transition journal" }).waitFor();
  await page.locator(".timeline li").nth(2).waitFor();
  await capture("recovery-journal");
  await page.goto(base + "/#attempt/" + evidence.gatedRestore.attempt.id);
  await page.getByText("SUCCEEDED", { exact: true }).waitFor();
  await page.locator(".timeline li").nth(2).waitFor();
  await capture("active-attempt");
  report.checks.push(
    "Actual recovery and successful activation journals are visible",
  );

  const queryFailures = [];
  page.on("response", (r) => {
    if (r.url().includes("/api/ds/query") && r.status() >= 400)
      queryFailures.push(r.status());
  });
  await page.goto(
    grafana + "/d/nexus-overview/nexus?from=now-15m&to=now&theme=light",
  );
  for (const title of [
    "Provider request rate",
    "Provider server error rate",
    "Provider p95 latency",
    "Version request share",
  ])
    await page
      .getByText(title, { exact: true })
      .first()
      .waitFor({ timeout: 30000 });
  await page.waitForFunction(
    () => document.querySelectorAll("canvas").length >= 4,
    {},
    { timeout: 30000 },
  );
  await page.waitForTimeout(6000);
  if (
    queryFailures.length ||
    (await page.getByText("Data source not found", { exact: false }).count())
  )
    throw Error("Grafana query failure");
  await capture("release-dashboard");
  report.checks.push(
    "Active-provider dashboard renders measured v1/v2 traffic",
  );
  if (errors.length) throw Error(errors.join("; "));
  report.status = "PASS";
} catch (error) {
  report.status = "FAIL";
  report.error = String(error);
  throw error;
} finally {
  await writeFile(
    path.join(out, "release-report.json"),
    JSON.stringify(report, null, 2),
  );
  await browser.close();
}
