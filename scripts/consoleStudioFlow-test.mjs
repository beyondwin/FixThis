// What a user sees around drafts, handoffs, and session changes. These tests
// use only the page, so they hold no matter how the console keeps its state.
import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { chromium } from 'playwright';
import { startFakeBridge } from './console-fixture/fakeBridgeServer.mjs';

let browser;
before(async () => { browser = await chromium.launch(); });
after(() => browser?.close());

async function launch(t) {
  const fixture = await startFakeBridge({ scenario: 'happy-path' });
  t.after(() => fixture.close());
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' });
  t.after(() => context.close());
  await context.addInitScript(() => {
    window.copied = [];
    Object.defineProperty(navigator, 'clipboard', { value: { writeText: async (text) => { window.copied.push(text); } } });
  });
  await context.route('**/handoff-preview', (route) => route.fulfill({ body: 'prompt text' }));
  await context.route('**/mark-handed-off', (route) => {
    const session = fixture.currentSession();
    const ids = route.request().postDataJSON().itemIds;
    for (const item of session.items) if (ids.includes(item.itemId)) item.delivery = 'sent';
    return route.fulfill({ json: session });
  });
  return { fixture, context };
}

async function openPage(context, fixture) {
  const page = await context.newPage();
  page.setDefaultTimeout(10_000);
  await page.goto(fixture.url);
  await page.waitForFunction(() => document.querySelector('#snapshotImage')?.naturalWidth);
  return page;
}

async function startDraft(page) {
  await page.click('#annotateToolButton');
  await page.waitForSelector('#snapshot[data-tool-mode=annotate]');
  await page.waitForSelector('#draftLockBar:not([hidden])');
}

async function addPin(page, comment) {
  const before = await page.locator('.selection-label').count();
  const { x, y } = await page.locator('#snapshotImage').boundingBox();
  await page.mouse.move(x + 120, y + 120);
  await page.mouse.down();
  await page.mouse.move(x + 40, y + 40);
  await page.mouse.up();
  await page.waitForFunction((count) => document.querySelectorAll('.selection-label').length === count, before + 1);
  await page.locator('#annotationCommentInput').fill(comment);
}

async function draftPage(t, comments) {
  const { fixture, context } = await launch(t);
  const page = await openPage(context, fixture);
  await startDraft(page);
  for (const comment of comments) await addPin(page, comment);
  return { fixture, context, page };
}

const toolbar = (page) => page.evaluate(() => ['annotateToolButton', 'copyPromptButton', 'sendAgentButton']
  .map((id) => document.getElementById(id).disabled));
const storedComments = (page) => page.evaluate(() => Object.entries(localStorage)
  .filter(([key]) => key.startsWith('fixthis.workspace.') && !key.includes('.index.'))
  .flatMap(([, value]) => JSON.parse(value).items.map((item) => item.comment)));
const batches = (fixture) => fixture.getRequestLog().filter((entry) => entry.path === '/api/items/batch').length;

test('the toolbar stays locked until the first session arrives', async (t) => {
  const { fixture, context } = await launch(t);
  let release;
  const held = new Promise((resolve) => { release = resolve; });
  await context.route('**/api/session', async (route) => { await held; await route.continue(); });
  await context.route('**/api/sessions', async (route) => { await held; await route.continue(); });
  const page = await context.newPage();
  page.setDefaultTimeout(10_000);
  await page.goto(fixture.url);
  await page.waitForFunction(() => window.FixThisConsoleDebug);

  assert.deepEqual(await toolbar(page), [true, true, true]);
  assert.equal(await page.locator('#promptReadiness').innerText(), 'No annotations ready');
  assert.equal(await page.locator('#draftLockBar').isHidden(), true);
  assert.equal(await page.locator('#sessionBoundarySheet').isHidden(), true);

  release();
  await page.waitForFunction(() => !document.getElementById('annotateToolButton').disabled);
  assert.deepEqual(await toolbar(page), [false, true, true]);
});

test('the lock bar follows the draft from start to cancel', async (t) => {
  const { page } = await draftPage(t, ['first']);

  assert.match(await page.locator('#draftLockBar').innerText(), /^Locked · /);
  assert.deepEqual(await toolbar(page), [false, false, false]);
  await page.waitForFunction(() => Object.values(localStorage).some((value) => value.includes('first')));

  await page.locator('#clearLocal').evaluate((button) => button.click());
  await page.locator('#sessionBoundarySheet').getByRole('button', { name: 'Clear local draft' }).click();
  await page.waitForSelector('#draftLockBar', { state: 'hidden' });
  assert.deepEqual(await toolbar(page), [false, true, true]);
  assert.deepEqual(await storedComments(page), []);
});

test('editing an earlier pin changes only that pin', async (t) => {
  const { page } = await draftPage(t, ['first', 'second']);
  const pin = (number) => page.locator(`[data-pin-numbers="${number}"]`);

  await pin(1).click();
  await page.locator('#annotationCommentInput').fill('first again');
  await pin(2).click();

  assert.equal(await page.locator('#annotationCommentInput').inputValue(), 'second');
  assert.deepEqual(await storedComments(page), ['first again', 'second']);
});

test('a late save conflict keeps every comment when focus moved meanwhile', async (t) => {
  const { fixture, page } = await draftPage(t, ['first', 'second']);
  const pin = (number) => page.locator(`[data-pin-numbers="${number}"]`);
  let release;
  const held = new Promise((resolve) => { release = resolve; });
  await page.route('**/api/items/batch', async (route) => {
    await held;
    await route.fulfill({ status: 412, json: { error: 'STALE_PREVIEW', serverDraft: fixture.currentSession() } });
  });

  await pin(1).click();
  const requested = page.waitForRequest('**/api/items/batch');
  await page.click('#sendAgentButton');
  await requested;
  const image = await page.locator('#snapshotImage').boundingBox();
  await page.mouse.click(image.x + image.width - 20, image.y + image.height - 20);
  await page.waitForSelector('#annotationCommentInput', { state: 'detached' });
  release();
  await page.click('[data-boundary-action=cancel]');
  await pin(2).click();

  assert.equal(await page.locator('#annotationCommentInput').inputValue(), 'second');
  assert.deepEqual(await storedComments(page), ['first', 'second']);
});

test('Copy Prompt copies written notes and keeps an empty pin locked on its frame', async (t) => {
  const { fixture, page } = await draftPage(t, ['copy me', '']);

  await page.click('#copyPromptButton');
  await page.waitForFunction(() => document.getElementById('copyPromptButton').innerText.includes('Copied'));

  assert.deepEqual(await page.evaluate(() => window.copied), ['prompt text']);
  assert.deepEqual(fixture.currentSession().items.map((item) => [item.comment, item.delivery]), [['copy me', 'sent']]);
  assert.equal(await page.locator('#draftLockBar').isVisible(), true);
  assert.deepEqual(await toolbar(page), [false, true, true]);
});

test('Save to MCP sends once, blocks repeat clicks, and returns to the live preview', async (t) => {
  const { fixture, page } = await draftPage(t, ['send me']);
  let release;
  const held = new Promise((resolve) => { release = resolve; });
  await page.route('**/api/agent-handoffs', async (route) => { await held; await route.continue(); });

  const requested = page.waitForRequest('**/api/agent-handoffs');
  await page.click('#sendAgentButton');
  await requested;
  assert.deepEqual((await toolbar(page)).slice(1), [true, true]);
  assert.match(await page.locator('#promptReadiness').innerText(), /Preparing handoff/);

  release();
  await page.waitForFunction(() => document.getElementById('error').textContent.startsWith('Saved to MCP'));
  await page.waitForSelector('#draftLockBar', { state: 'hidden' });
  assert.deepEqual(fixture.currentSession().items.map((item) => [item.comment, item.delivery]), [['send me', 'sent']]);
  assert.equal(batches(fixture), 1);
  assert.deepEqual(await storedComments(page), []);
});

test('a failed save keeps the draft, and the retry does not store it twice', async (t) => {
  const { fixture, page } = await draftPage(t, ['retry me']);
  let fail = true;
  await page.route('**/api/agent-handoffs', (route) => fail
    ? route.fulfill({ status: 500, json: { error: 'handoff failed' } }) : route.continue());

  await page.click('#sendAgentButton');
  await page.waitForFunction(() => document.getElementById('error').textContent.includes('handoff failed'));
  await page.waitForFunction(() => !document.getElementById('sendAgentButton').disabled);
  fail = false;
  await page.click('#sendAgentButton');
  await page.waitForFunction(() => document.getElementById('error').textContent.startsWith('Saved to MCP'));

  assert.deepEqual(fixture.currentSession().items.map((item) => [item.comment, item.delivery]), [['retry me', 'sent']]);
});

for (const [choice, label] of [['save', 'Save and switch'], ['discard', 'Discard'], ['cancel', 'Cancel']]) {
  test(`changing sessions with a draft: ${choice}`, async (t) => {
    const { fixture, page } = await draftPage(t, ['before switch']);
    fixture.createSession({ sessionId: 'session-b', title: 'Session B' });
    fixture.emitSessionUpdated();
    if (await page.locator('#historyPanel').isHidden()) await page.click('#historyToggleButton');
    await page.click('[data-session-id="session-b"]');

    const sheet = page.locator('#sessionBoundarySheet');
    await sheet.waitFor();
    await sheet.getByRole('button', { name: label, exact: true }).click();
    await sheet.waitFor({ state: 'hidden' });

    if (choice === 'cancel') {
      assert.equal(fixture.currentSession().sessionId, 'session-1');
      assert.equal(await page.locator('#draftLockBar').isVisible(), true);
      assert.equal(await page.locator('.selection-label').count(), 1);
      return;
    }
    await page.waitForSelector('[data-session-id="session-b"][aria-current="true"]', { state: 'attached' });
    await page.waitForSelector('#draftLockBar', { state: 'hidden' });
    assert.equal(await page.locator('.selection-label').count(), 0);
    assert.deepEqual(await storedComments(page), []);
    assert.equal(batches(fixture), choice === 'save' ? 1 : 0);
  });
}

test('a draft survives a reload with its notes', async (t) => {
  const { page } = await draftPage(t, ['one', 'two']);
  await page.waitForFunction(() => Object.values(localStorage).some((value) => value.includes('"two"')));

  page.on('dialog', (dialog) => dialog.accept());
  await page.reload();
  await page.waitForFunction(() => document.querySelector('#snapshotImage')?.naturalWidth);
  const resume = page.getByRole('button', { name: 'Resume draft' });
  await Promise.race([resume.waitFor(), page.waitForSelector('#draftLockBar:not([hidden])')]);
  if (await resume.isVisible()) await resume.click();

  await page.waitForSelector('#draftLockBar:not([hidden])');
  await page.waitForFunction(() => document.querySelectorAll('.selection-label').length === 2);
  assert.deepEqual(await storedComments(page), ['one', 'two']);
});

test('a draft from a closed tab is offered in the next one', async (t) => {
  const { fixture, context, page } = await draftPage(t, ['left behind']);
  await page.waitForFunction(() => Object.values(localStorage).some((value) => value.includes('left behind')));
  await page.close({ runBeforeUnload: false });

  const next = await openPage(context, fixture);
  const resume = next.getByRole('button', { name: 'Resume draft' });
  await Promise.race([resume.waitFor(), next.waitForSelector('#draftLockBar:not([hidden])')]);
  if (await resume.isVisible()) await resume.click();
  await next.waitForSelector('#draftLockBar:not([hidden])');
  await next.waitForFunction(() => document.querySelectorAll('.selection-label').length === 1);
  assert.deepEqual(await storedComments(next), ['left behind']);
});
