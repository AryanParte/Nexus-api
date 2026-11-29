import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const base = new URL(process.env.NEXUS_BASE_URL || 'http://127.0.0.1:9080');
assert.equal(base.protocol, 'http:', 'Use the local HTTP application endpoint');
assert.ok(['127.0.0.1', 'localhost', '[::1]'].includes(base.hostname), 'Browser checks are limited to loopback');
assert.ok(!base.username && !base.password && !base.search && !base.hash && base.pathname === '/',
  'Supply an origin without credentials, query, fragment, or path');

const out = path.resolve(process.env.NEXUS_EVIDENCE_DIR || path.join(root, 'work/evidence/phase2-browser'));
await mkdir(out, { recursive: true });
const reportFile = path.join(out, 'browser-report.json');
const apiUrl = new URL('/api/v1/system', base).href;
const uuid = /^[\da-f]{8}-[\da-f]{4}-[\da-f]{4}-[\da-f]{4}-[\da-f]{12}$/i;
const report = {
  status: 'RUNNING', startedAt: new Date().toISOString(), baseUrl: base.origin,
  browser: 'Chromium', checks: [], screenshots: [], unexpectedErrors: [],
};
await writeFile(reportFile, JSON.stringify(report, null, 2) + '\n');

let browser;
const contexts = [];

function record(name, detail) {
  report.checks.push({ name, status: 'PASS', ...detail });
  console.log(`PASS ${name}`);
}

async function context(options = {}) {
  const session = await browser.newContext({ viewport: { width: 1440, height: 960 }, ...options });
  contexts.push(session);
  await session.route('**/*', async (route) => {
    const requested = new URL(route.request().url());
    if (requested.origin !== base.origin) {
      report.unexpectedErrors.push(`Unexpected external request: ${requested.origin}${requested.pathname}`);
      await route.abort();
      return;
    }
    await route.continue();
  });
  return session;
}

function observe(page, { expected503 = false } = {}) {
  page.on('pageerror', (error) => report.unexpectedErrors.push(`Uncaught JavaScript: ${error.message}`));
  page.on('console', (message) => {
    if (message.type() !== 'error') return;
    const location = message.location().url;
    if (expected503 && location === apiUrl && /status of 503/.test(message.text())) return;
    report.unexpectedErrors.push(`Console error: ${message.text()} (${location})`);
  });
}

async function ready(page) {
  await page.getByRole('heading', { name: 'Your workspace is connected' }).waitFor();
  assert.equal(await page.getByText('Connected', { exact: true }).count(), 2);
  assert.equal(await page.getByRole('alert').count(), 0);
}

async function screenshot(page, filename, label) {
  const target = path.join(out, filename);
  await page.screenshot({ path: target, fullPage: true, animations: 'disabled' });
  report.screenshots.push({
    label, path: path.relative(root, target),
    sha256: createHash('sha256').update(await readFile(target)).digest('hex'),
  });
}

try {
  browser = await chromium.launch({ headless: true });
  report.browserVersion = browser.version();
  const desktopContext = await context();
  const response = await desktopContext.request.get(apiUrl, { timeout: 10_000 });
  assert.equal(response.status(), 200, 'The browser test requires a ready real backend');
  const system = await response.json();
  assert.equal(system.status, 'UP');
  assert.equal(system.database.status, 'UP');
  assert.match(system.installationId, uuid);
  report.installationId = system.installationId;
  record('real-backend-response', { installationId: system.installationId });

  const desktop = await desktopContext.newPage();
  observe(desktop);
  await desktop.goto(base.origin, { waitUntil: 'domcontentloaded' });
  await ready(desktop);
  await desktop.getByText('Connection details', { exact: true }).click();
  await desktop.getByText(system.installationId, { exact: true }).waitFor();
  record('desktop-live-status-and-installation');
  const refreshed = desktop.waitForResponse((item) => item.url() === apiUrl && item.status() === 200);
  await desktop.getByRole('button', { name: 'Refresh', exact: true }).click();
  assert.equal((await (await refreshed).json()).installationId, system.installationId);
  await ready(desktop);
  await desktop.getByText('Connection details', { exact: true }).click();
  await desktop.getByText(system.installationId, { exact: true }).waitFor();
  record('refresh-uses-real-backend');
  await screenshot(desktop, 'desktop.png', 'Desktop live workspace at 1440 by 960');

  const mobileContext = await context({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });
  const mobile = await mobileContext.newPage();
  observe(mobile);
  await mobile.goto(base.origin, { waitUntil: 'domcontentloaded' });
  await ready(mobile);
  const width = await mobile.evaluate(() => ({
    viewport: window.innerWidth,
    document: document.documentElement.scrollWidth,
    body: document.body.scrollWidth,
  }));
  assert.ok(Math.max(width.document, width.body) <= width.viewport, `Horizontal overflow: ${JSON.stringify(width)}`);
  record('mobile-layout-without-horizontal-overflow', { width });
  await screenshot(mobile, 'mobile.png', 'Mobile live workspace at 390 by 844');

  const recoveryContext = await context();
  const recovery = await recoveryContext.newPage();
  observe(recovery, { expected503: true });
  const errorBody = {
    type: 'about:blank', title: 'Service unavailable', status: 503,
    detail: 'Database is temporarily unavailable.', requestId: 'phase2-browser-unavailable',
  };
  await recovery.route(apiUrl, (route) => route.fulfill({
    status: 503, contentType: 'application/problem+json', body: JSON.stringify(errorBody),
  }));
  await recovery.goto(base.origin, { waitUntil: 'domcontentloaded' });
  await recovery.getByRole('heading', { name: 'Connection unavailable' }).waitFor();
  assert.equal(await recovery.getByRole('alert').textContent(), errorBody.detail);
  assert.equal(await recovery.getByText('Not verified', { exact: true }).count(), 2);
  assert.equal(await recovery.getByText('Connected', { exact: true }).count(), 0);
  await recovery.getByText('Connection details', { exact: true }).click();
  await recovery.getByText(errorBody.requestId, { exact: true }).waitFor();
  record('http-503-shows-unverified-state-and-request-id');
  await screenshot(recovery, 'unavailable.png', 'Controlled unavailable state');

  await recovery.unroute(apiUrl);
  const retry = recovery.waitForResponse((item) => item.url() === apiUrl && item.status() === 200);
  await recovery.getByRole('button', { name: 'Try again', exact: true }).click();
  assert.equal((await (await retry).json()).installationId, system.installationId);
  await ready(recovery);
  assert.equal(await recovery.getByText(errorBody.requestId, { exact: true }).count(), 0);
  record('retry-recovers-to-real-backend');

  assert.deepEqual(report.unexpectedErrors, [], 'Unexpected browser errors or external requests');
  record('no-unexpected-javascript-or-console-errors');
  report.status = 'PASS';
} catch (error) {
  report.status = 'FAIL';
  report.error = error instanceof Error ? error.stack : String(error);
  console.error(report.error);
  process.exitCode = 1;
} finally {
  for (const session of contexts) await session.close().catch(() => {});
  if (browser) await browser.close().catch(() => {});
  report.finishedAt = new Date().toISOString();
  await writeFile(reportFile, JSON.stringify(report, null, 2) + '\n');
  console.log(`${report.status}: ${reportFile}`);
}
