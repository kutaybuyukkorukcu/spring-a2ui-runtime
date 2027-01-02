#!/usr/bin/env node
/**
 * Drive the Vite demo against the keyless showcase. Requires Playwright
 * on NODE_PATH or installed next to this script. Does not start servers.
 *
 *   node .cursor/skills/verify-spring-a2ui/drive-browser.mjs
 */
import { mkdirSync } from 'node:fs';
import { createRequire } from 'node:module';
import { join } from 'node:path';

const require = createRequire(import.meta.url);
let chromium;
try {
  ({ chromium } = require('playwright'));
} catch {
  try {
    ({ chromium } = require('/tmp/pw/node_modules/playwright'));
  } catch {
    console.error('error: playwright is not installed. npm install playwright && npx playwright install chromium');
    process.exit(2);
  }
}

const FE = process.env.FE_URL ?? 'http://127.0.0.1:3000';
const EVIDENCE = process.env.EVIDENCE_DIR ?? '/tmp/verify-spring-a2ui/evidence/browser';
mkdirSync(EVIDENCE, { recursive: true });

const shot = async (page, name) => {
  const path = join(EVIDENCE, `${name}.png`);
  await page.screenshot({ path, fullPage: true });
  return path;
};

const visible = async (page, text) => {
  const locator = page.getByText(text, { exact: false }).first();
  await locator.waitFor({ state: 'visible', timeout: 15000 });
};

const fail = (message) => {
  console.error(`drive-browser: fail — ${message}`);
  process.exit(1);
};

const browser = await chromium.launch({ headless: true });
const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
const requestIds = [];
page.on('request', (request) => {
  const url = request.url();
  if (url.includes('/a2ui/surface/stream') || url.includes('/a2ui/actions')) {
    requestIds.push({
      url,
      header: request.headers()['x-a2ui-request-id'] ?? null,
    });
  }
});

try {
  await page.goto(FE, { waitUntil: 'networkidle' });
  await visible(page, 'payments-api workspace');
  await visible(page, 'mig-311');
  await visible(page, 'Select a record');
  await shot(page, '01-open');

  await page.getByRole('button', { name: /mig-311/i }).click();
  await visible(page, 'Capture remaining facts');
  await visible(page, 'Layout was not generated.');
  await shot(page, '02-brief');

  await page.getByRole('button', { name: 'Capture remaining facts' }).click();
  await visible(page, 'Submit for review');
  await visible(page, 'Keyless showcase');
  await visible(page, 'Notes');
  await visible(page, 'Rollback window');
  await visible(page, 'Extra risk');
  await shot(page, '03-composed');

  await page.getByLabel('Notes').fill('Staging failed on retry_key unique constraint');
  await page.getByLabel('Rollback window').fill('15-minute restore');
  await page.getByLabel('Extra risk').fill('Customer-facing unique-key failure');
  await shot(page, '04-filled');

  await page.getByRole('button', { name: 'Submit for review' }).click();
  await visible(page, 'Review production change');
  await visible(page, 'Approve change');
  await visible(page, 'Reject');
  await visible(page, 'PENDING_APPROVAL');
  await shot(page, '05-approval');

  await page.getByRole('button', { name: 'Approve change' }).click();
  await visible(page, 'Recorded in your ledger');
  await visible(page, 'APPROVED');
  await visible(page, '15-minute restore');
  await shot(page, '06-approved');

  await page.getByRole('button', { name: 'Reset' }).click();
  await visible(page, 'Select a record');
  await page.getByRole('button', { name: /mig-311/i }).click();
  await page.getByRole('button', { name: 'Capture remaining facts' }).click();
  await visible(page, 'Submit for review');
  await page.getByLabel('Notes').fill('second run');
  await page.getByLabel('Rollback window').fill('10 min');
  await page.getByLabel('Extra risk').fill('retry');
  await page.getByRole('button', { name: 'Submit for review' }).click();
  await visible(page, 'Reject');
  await page.getByRole('button', { name: 'Reject' }).click();
  await visible(page, 'Write was not applied');
  await visible(page, 'REJECTED');
  await shot(page, '07-rejected');

  await page.getByRole('button', { name: 'Reset' }).click();
  await visible(page, 'Select a record');
  await shot(page, '08-reset');

  const missingHeader = requestIds.filter((entry) => !entry.header);
  if (requestIds.length === 0) {
    fail('no stream or action requests were observed');
  }
  if (missingHeader.length > 0) {
    fail(`missing X-A2UI-Request-Id on ${missingHeader.length} request(s)`);
  }

  console.log('drive-browser: ok');
  console.log(`evidence: ${EVIDENCE}`);
  console.log(`requests: ${requestIds.length}`);
} catch (error) {
  await shot(page, 'failure').catch(() => {});
  fail(error instanceof Error ? error.message : String(error));
} finally {
  await browser.close();
}
