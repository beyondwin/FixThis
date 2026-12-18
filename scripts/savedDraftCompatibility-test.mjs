// Drafts that the 1.6.0 console left in localStorage must stay recoverable.
// The fixture was copied from a browser. Do not regenerate it from newer code.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { chromium } from 'playwright';
import { startFakeBridge } from './console-fixture/fakeBridgeServer.mjs';

const saved = JSON.parse(readFileSync(new URL('./console-fixture/saved-drafts-v1.6.0.json', import.meta.url), 'utf8'));
const indexKey = 'fixthis.workspace.index.session-1';
const workspaceKey = 'fixthis.workspace.session-1.workspace-saved-by-1-6-0';

async function openConsole(t, storage) {
  const fixture = await startFakeBridge({ scenario: 'happy-path' });
  t.after(() => fixture.close());
  const browser = await chromium.launch();
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' });
  page.setDefaultTimeout(10_000);
  await page.addInitScript((entries) => {
    if (sessionStorage.getItem('seeded')) return;
    sessionStorage.setItem('seeded', '1');
    for (const [key, value] of Object.entries(entries)) localStorage.setItem(key, JSON.stringify(value));
  }, storage);
  await page.goto(fixture.url);
  await page.waitForFunction(() => document.querySelector('#snapshotImage')?.naturalWidth);
  return page;
}

function draftItems(page) {
  return page.evaluate(() => FixThisConsoleDebug.getDraftWorkspace().items.map(
    ({ comment, severity, status, targetType, bounds }) => ({ comment, severity, status, targetType, bounds }),
  ));
}

test('a draft saved by 1.6.0 resumes with its comments and bounds', async (t) => {
  const page = await openConsole(t, saved);

  await page.getByRole('button', { name: 'Resume draft' }).click();
  await page.waitForFunction(() => FixThisConsoleDebug.getDraftWorkspace().items.length === 2);

  assert.deepEqual(
    await draftItems(page),
    saved[workspaceKey].items.map(({ comment, severity, status, targetType, bounds }) => (
      { comment, severity, status, targetType, bounds })),
  );
});

test('discarding a draft saved by 1.6.0 removes it and keeps other sessions', async (t) => {
  const otherKey = 'fixthis.workspace.session-2.workspace-other';
  const other = { ...saved[workspaceKey], sessionId: 'session-2', workspaceId: 'workspace-other' };
  const page = await openConsole(t, {
    ...saved,
    'fixthis.workspace.index.session-2': ['workspace-other'],
    [otherKey]: other,
  });

  await page.getByRole('button', { name: 'Discard' }).click();
  await page.waitForFunction((key) => !localStorage.getItem(key), workspaceKey);

  assert.deepEqual(await draftItems(page), []);
  assert.deepEqual(JSON.parse(await page.evaluate((key) => localStorage.getItem(key), otherKey)), other);
});

test('the console still saves drafts under the 1.6.0 keys and fields', async (t) => {
  const page = await openConsole(t, {});
  await page.click('#annotateToolButton');
  await page.waitForSelector('#snapshot[data-tool-mode=annotate]');
  const { x, y } = await page.locator('#snapshotImage').boundingBox();
  await page.mouse.move(x + 120, y + 120);
  await page.mouse.down();
  await page.mouse.move(x + 40, y + 40);
  await page.mouse.up();
  await page.locator('#annotationCommentInput').fill('New note');
  await page.waitForFunction((key) => {
    const [workspaceId] = JSON.parse(localStorage.getItem(key) || '[]');
    const raw = workspaceId && localStorage.getItem(`fixthis.workspace.session-1.${workspaceId}`);
    return raw && JSON.parse(raw).items[0]?.comment === 'New note';
  }, indexKey);

  const written = await page.evaluate((key) => {
    const [workspaceId] = JSON.parse(localStorage.getItem(key));
    return JSON.parse(localStorage.getItem(`fixthis.workspace.session-1.${workspaceId}`));
  }, indexKey);
  const missing = (before, after) => Object.keys(before).filter((field) => !(field in after));
  assert.deepEqual(missing(saved[workspaceKey], written), []);
  assert.deepEqual(missing(saved[workspaceKey].context, written.context), []);
  assert.deepEqual(missing(saved[workspaceKey].items[0], written.items[0]), []);
  assert.equal(written.schemaVersion, 2);
});
