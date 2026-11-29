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
await mkdir(out, { recursive: true });
const browser = await chromium.launch({ headless: true });
const report = { status: "RUNNING", checks: [], screenshots: [] };
try {
  const page = await browser.newPage({
    viewport: { width: 1440, height: 1000 },
  });
  await page.goto(base + "/#monitoring");
  await page
    .getByRole("heading", { name: "Traffic and platform health" })
    .waitFor();
  if (
    (await page
      .getByRole("link", { name: "Open local Grafana" })
      .getAttribute("href")) !== "http://localhost:3001/d/nexus-overview/nexus"
  )
    throw Error("Missing local dashboard link");
  report.checks.push("Monitoring navigation and sandbox explanation");
  const failures = [];
  page.on("response", (r) => {
    if (r.url().includes("/api/ds/query") && r.status() >= 400)
      failures.push(r.status());
  });
  await page.goto(
    grafana + "/d/nexus-overview/nexus?from=now-5m&to=now&theme=light",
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
  // Wait for Grafana to paint the actual returned data, not just dashboard headings.
  await page.waitForFunction(
    () => document.querySelectorAll("canvas").length >= 4,
    {},
    { timeout: 30000 },
  );
  await page.waitForTimeout(6000);
  if (failures.length) throw Error("Grafana data source query failed");
  if (await page.getByText("Data source not found", { exact: false }).count())
    throw Error("Missing data source");
  const file = path.join(out, "grafana-dashboard.png");
  await page.screenshot({ path: file, fullPage: true });
  report.screenshots.push({
    path: file,
    sha256: createHash("sha256")
      .update(await readFile(file))
      .digest("hex"),
  });
  report.checks.push(
    "Provisioned dashboard renders real local Prometheus data",
  );
  await page
    .getByText("Scrape health", { exact: true })
    .first()
    .scrollIntoViewIfNeeded();
  await page
    .getByText("Release evaluation outcomes", { exact: true })
    .first()
    .waitFor();
  await page.waitForTimeout(6000);
  if (failures.length) throw Error("Platform datasource query failed");
  const platformFile = path.join(out, "grafana-platform.png");
  await page.screenshot({ path: platformFile, fullPage: true });
  report.screenshots.push({
    path: platformFile,
    sha256: createHash("sha256")
      .update(await readFile(platformFile))
      .digest("hex"),
  });
  report.checks.push("Platform evaluation and scrape-health panels rendered");
  report.status = "PASS";
} catch (error) {
  report.status = "FAIL";
  report.error = String(error);
  throw error;
} finally {
  await writeFile(
    path.join(out, "monitoring-report.json"),
    JSON.stringify(report, null, 2),
  );
  await browser.close();
}
