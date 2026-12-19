#!/usr/bin/env node
import assert from 'node:assert/strict';
import { startFakeBridge } from './console-fixture/fakeBridgeServer.mjs';
import {
  buildConsoleReliabilityReport,
  summarizeRequests,
  writeConsoleReliabilityReports,
} from './console-reliability-report.mjs';

async function loadPlaywright() {
  return import('playwright');
}

async function withBrowser(fn) {
  const playwright = await loadPlaywright();
  const fixture = await startFakeBridge({ scenario: 'happy-path' });
  const browser = await playwright.chromium.launch({ headless: true });
  try {
    const context = await browser.newContext({ viewport: { width: 1024, height: 768 } });
    await fn({ fixture, context });
  } finally {
    await browser.close();
    await fixture.close();
  }
}

async function waitUntil(predicate, timeoutMs = 8000) {
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    if (predicate()) return;
    await new Promise((resolve) => setTimeout(resolve, 25));
  }
  throw new Error('timed out waiting for condition');
}

const reliabilityObservations = [];

function recordReliabilityObservation(observation) {
  reliabilityObservations.push(observation);
}

async function openConsolePage(context, url) {
  const page = await context.newPage();
  await page.goto(url, { waitUntil: 'domcontentloaded' });
  await page.waitForFunction(() => Boolean(window.FixThisConsoleDebug?.getState), null, { timeout: 8000 });
  return page;
}

async function postJson(page, path, body, etag) {
  return page.evaluate(async ({ path, body, etag }) => {
    const response = await fetch(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', ...(etag ? { 'If-Match': etag } : {}) },
      body: JSON.stringify(body),
    });
    return {
      status: response.status,
      etag: response.headers.get('ETag'),
      json: await response.json(),
    };
  }, { path, body, etag });
}

async function createDraftAnnotation(page, comment) {
  await page.waitForFunction(
    () => Boolean(window.FixThisConsoleDebug.getState().preview?.screen),
    null,
    { timeout: 8000 },
  );
  await page.click('#annotateToolButton');
  await page.waitForSelector('#snapshot[data-tool-mode="annotate"]');
  await page.waitForSelector('#snapshotImage');
  await page.waitForFunction(() => {
    const image = document.getElementById('snapshotImage');
    return Boolean(image?.complete && image.naturalWidth >= 0);
  }, null, { timeout: 8000 });
  const imageBox = await page.locator('#snapshotImage').boundingBox();
  assert.ok(imageBox, 'expected snapshot image before creating draft annotation');
  await page.mouse.move(imageBox.x + 40, imageBox.y + 40);
  await page.mouse.down();
  await page.mouse.move(imageBox.x + 130, imageBox.y + 110);
  await page.mouse.up();
  await page.waitForSelector('#annotationCommentInput');
  await page.fill('#annotationCommentInput', comment);
  await page.waitForFunction(
    () => !document.getElementById('sendAgentButton')?.disabled,
    null,
    { timeout: 8000 },
  );
}

async function testTwoTabSseSync() {
  await withBrowser(async ({ fixture, context }) => {
    const second = await openConsolePage(context, fixture.url);
    await openConsolePage(context, fixture.url);
    await waitUntil(() => fixture.eventClientCount() >= 2);

    const item = fixture.seedAnnotation({ itemId: 'item-sse-sync', comment: 'Sync me' });
    fixture.emitSessionUpdated();

    await second.waitForFunction(
      () => window.FixThisConsoleDebug.getState().session?.items?.some((candidate) => candidate.itemId === 'item-sse-sync'),
      null,
      { timeout: 8000 },
    );
    const visible = await second.evaluate(() => window.FixThisConsoleDebug.getState().session.items.map((candidate) => candidate.itemId));
    assert.ok(visible.includes(item.itemId), `receiver tab did not see ${item.itemId}: ${visible.join(', ')}`);
  });
}

async function testLatePreviewIsolation() {
  await withBrowser(async ({ fixture, context }) => {
    fixture.createSession({ sessionId: 'session-a', title: 'Session A' });
    fixture.createSession({ sessionId: 'session-b', title: 'Session B' });
    const page = await openConsolePage(context, fixture.url);
    await page.waitForFunction(() => isConsoleEventsConnected(), null, { timeout: 8000 });
    // Switch through the console. It ignores events for a session it did not open.
    await page.click('#historyToggleButton', { timeout: 8000 });
    await page.click('#sessions .session-row[data-session-id="session-b"]', { timeout: 8000 });
    await page.waitForSelector(
      '#sessions .session-row.is-active[data-session-id="session-b"]:not(.is-busy)',
      { state: 'attached', timeout: 8000 },
    );
    fixture.emitPreviewReady('session-a', { previewId: 'old-preview' });
    fixture.emitPreviewReady('session-b', { previewId: 'new-preview' });

    await page.waitForFunction(
      () => window.FixThisConsoleDebug.getState().preview?.previewId === 'new-preview',
      null,
      { timeout: 8000 },
    );
    const preview = await page.evaluate(() => window.FixThisConsoleDebug.getState().preview);
    assert.equal(preview.previewId, 'new-preview');
    assert.notEqual(preview.previewId, 'old-preview');
  });
}

async function testSsePreviewPushDoesNotPollPreview() {
  await withBrowser(async ({ fixture, context }) => {
    const page = await openConsolePage(context, fixture.url);
    await waitUntil(() => fixture.eventClientCount() >= 1);
    const before = fixture.previewRequestCount();
    const sessionPullsBefore = countSessionPulls(fixture);
    const reliabilitySince = Date.now();
    fixture.emitPreviewReady('session-1', { previewId: 'sse-push-only' });
    await page.waitForFunction(
      () => window.FixThisConsoleDebug.getState().preview?.previewId === 'sse-push-only',
      null,
      { timeout: 8000 },
    );
    await new Promise((resolve) => setTimeout(resolve, 1200));
    assert.equal(
      fixture.previewRequestCount(),
      before,
      'connected EventSource should update preview without fallback /api/preview polling',
    );
    const redundantSessionPulls = fixture.getRequestLog().filter((entry) =>
      entry.method === 'GET' &&
      (entry.path === '/api/session' || entry.path === '/api/sessions')
    );
    assert.equal(
      countSessionPulls(fixture),
      sessionPullsBefore,
      `healthy SSE flow should not perform redundant session pulls, got ${JSON.stringify(redundantSessionPulls)}`,
    );
    recordReliabilityObservation({
      name: 'sse-preview-push',
      eventSourceConnected: true,
      requestSummary: summarizeRequests(fixture.getRequestLog(), { since: reliabilitySince }),
      fallbackReasons: [],
    });
  });
}

function countSessionPulls(fixture) {
  return fixture.getRequestLog().filter((entry) =>
    entry.method === 'GET' && (entry.path === '/api/session' || entry.path === '/api/sessions')
  ).length;
}

async function testSaveToMcpDoesNotPullSessionsWhenSseIsConnected() {
  await withBrowser(async ({ fixture, context }) => {
    const page = await openConsolePage(context, fixture.url);
    await waitUntil(() => fixture.eventClientCount() >= 1);
    await page.waitForFunction(
      () => typeof isConsoleEventsConnected === 'function' && isConsoleEventsConnected(),
      null,
      { timeout: 8000 },
    );
    await createDraftAnnotation(page, 'Persist through SSE without extra pull refresh');
    await page.waitForFunction(
      () => typeof isConsoleEventsConnected === 'function' && isConsoleEventsConnected(),
      null,
      { timeout: 8000 },
    );
    const before = countSessionPulls(fixture);
    const reliabilitySince = Date.now();

    await page.click('#sendAgentButton');
    await page.waitForFunction(
      () => window.FixThisConsoleDebug.getState().session?.items?.some((item) => item.delivery === 'sent'),
      null,
      { timeout: 8000 },
    );
    await new Promise((resolve) => setTimeout(resolve, 600));

    assert.equal(
      countSessionPulls(fixture),
      before,
      `healthy EventSource Save to MCP should not issue extra /api/session or /api/sessions pulls; log=${JSON.stringify(fixture.getRequestLog())}`,
    );
    recordReliabilityObservation({
      name: 'save-to-mcp-healthy-sse',
      eventSourceConnected: true,
      requestSummary: summarizeRequests(fixture.getRequestLog(), { since: reliabilitySince }),
      fallbackReasons: ['synchronous-local-preview-refresh'],
    });
  });
}

async function testEventSourceReconnectRecovery() {
  await withBrowser(async ({ fixture, context }) => {
    const page = await openConsolePage(context, fixture.url);
    await waitUntil(() => fixture.eventClientCount() >= 1);
    fixture.closeEventClients();
    await waitUntil(() => fixture.eventClientCount() >= 1);
    await page.waitForFunction(
      () => window.FixThisConsoleDebug.consoleEventsDiagnostics().reconnectCount >= 1,
      null,
      { timeout: 8000 },
    );
    const reconnectDiagnostics = await page.evaluate(() => window.FixThisConsoleDebug.consoleEventsDiagnostics());
    assert.equal(reconnectDiagnostics.connected, true);
    assert.equal(reconnectDiagnostics.lastFallbackReason, 'eventsource_error');

    const item = fixture.seedAnnotation({ itemId: 'item-after-reconnect', comment: 'Reconnect sync' });
    fixture.emitSessionUpdated();

    await page.waitForFunction(
      () => window.FixThisConsoleDebug.getState().session?.items?.some((candidate) => candidate.itemId === 'item-after-reconnect'),
      null,
      { timeout: 8000 },
    );
    const visible = await page.evaluate(() => window.FixThisConsoleDebug.getState().session.items.map((candidate) => candidate.itemId));
    assert.ok(visible.includes(item.itemId), `reconnected tab did not see ${item.itemId}: ${visible.join(', ')}`);
    recordReliabilityObservation({
      name: 'eventsource-reconnect',
      eventSourceConnected: true,
      requestSummary: summarizeRequests(fixture.getRequestLog()),
      fallbackReasons: ['eventsource-disconnected'],
    });
  });
}

async function testStalePreviewSaveRequiresConfirmation() {
  await withBrowser(async ({ fixture, context }) => {
    const page = await openConsolePage(context, fixture.url);
    await createDraftAnnotation(page, 'Do not save without confirmation');
    fixture.rejectNextBatchForFingerprintMismatch({
      frozenFingerprint: 'frozen-fingerprint',
      currentFingerprint: 'current-fingerprint',
    });

    await page.click('#sendAgentButton');
    await page.waitForFunction(
      () => {
        const sheet = document.getElementById('sessionBoundarySheet');
        return sheet?.dataset.boundaryVariant === 'fingerprintMismatch' && sheet.hidden === false;
      },
      null,
      { timeout: 8000 },
    );
    assert.equal(fixture.currentSession().items.length, 0, 'stale save must not persist before confirmation');

    await page.click('#sessionBoundarySheet [data-boundary-action="cancel"]');
    await page.waitForFunction(
      () => document.getElementById('sessionBoundarySheet')?.hidden === true,
      null,
      { timeout: 8000 },
    );
    assert.equal(fixture.currentSession().items.length, 0, 'cancelled stale save must not persist');
  });
}

async function assertNoSessionPollingUnderHealthySse({ fixture, context }) {
  const page = await openConsolePage(context, fixture.url);
  let sessionPollCount = 0;
  let previewPollCount = 0;
  page.on('request', (request) => {
    const url = request.url();
    // Session fallback polling hits the sessions list endpoint via api.sessions.
    if (/\/api\/sessions(\?|$)/.test(url) && request.method() === 'GET') {
      sessionPollCount += 1;
    }
    // Preview fallback polling hits the live-preview endpoint via refreshPreview().
    // Match the bare /api/preview poll URL only — not /api/preview/<id>/screenshot.
    if (/\/api\/preview(\?|$)/.test(url) && request.method() === 'GET') {
      previewPollCount += 1;
    }
  });
  // Establish a healthy SSE session and let any (dead) polling interval run.
  await page.waitForFunction(
    () => window.FixThisConsoleDebug?.isConsoleEventsConnected?.() === true,
    null,
    { timeout: 8000 },
  );
  // The console performs ONE bootstrap preview fetch during page load (main.js
  // calls refreshPreview() before startConsoleEvents() opens the EventSource,
  // while consoleEventsConnected is still false). That one-time pre-connection
  // fetch is not fallback polling. Reset the counters at the moment SSE reports
  // connected so the assertions measure only the steady-state healthy window —
  // mirroring how the session assertion's /api/sessions (plural list) regex
  // already excludes the bootstrap /api/session (singular) fetch.
  sessionPollCount = 0;
  previewPollCount = 0;
  await new Promise((resolve) => setTimeout(resolve, 3000));
  assert.equal(
    sessionPollCount,
    0,
    `expected zero session-poll fetches under healthy SSE, saw ${sessionPollCount}`,
  );
  assert.equal(
    previewPollCount,
    0,
    `expected zero preview-poll fetches under healthy SSE, saw ${previewPollCount}`,
  );
  // A visibilitychange while SSE is healthy re-invokes startSessionsPolling();
  // it must NOT arm a (dead) fallback timer when SSE is connected.
  await page.evaluate(() => document.dispatchEvent(new Event('visibilitychange')));
  await new Promise((resolve) => setTimeout(resolve, 250));
  const armed = await page.evaluate(() => window.FixThisConsoleDebug?.isSessionsPollingArmed?.() === true);
  assert.equal(armed, false, 'expected no session-polling timer under healthy SSE');
  recordReliabilityObservation({
    name: 'healthy-sse-steady-state',
    eventSourceConnected: true,
    requestSummary: {
      sessionPolls: sessionPollCount,
      previewPolls: previewPollCount,
      eventConnections: 1,
    },
    fallbackReasons: [],
  });
  await page.close();
}

async function testNoSessionPollingUnderHealthySse() {
  await withBrowser(assertNoSessionPollingUnderHealthySse);
}

async function testRepeatedSaveToMcpIdempotency() {
  await withBrowser(async ({ fixture, context }) => {
    const page = await openConsolePage(context, fixture.url);
    const preview = await page.evaluate(async () => {
      const response = await fetch('/api/preview');
      return response.json();
    });
    const body = {
      sessionId: 'session-1',
      previewId: preview.previewId,
      workspaceId: 'workspace-idempotent',
      screen: preview.screen,
      items: [{
        draftItemId: 'draft-idempotent',
        targetType: 'area',
        bounds: { left: 10, top: 10, right: 80, bottom: 80 },
        comment: 'Save once only',
      }],
    };

    const first = await postJson(page, '/api/items/batch', body);
    assert.equal((await postJson(page, '/api/items/batch', body)).status, 412);
    const duplicate = await postJson(page, '/api/items/batch', body, first.etag);

    assert.equal(first.status, 200);
    assert.equal(duplicate.status, 200);
    const saved = fixture.currentSession().items.filter((item) => item.clientDraftItemId === 'draft-idempotent');
    assert.equal(saved.length, 1);
  });
}

async function testReplayOverflowDiagnostics() {
  await withBrowser(async ({ fixture, context }) => {
    const page = await openConsolePage(context, fixture.url);
    await waitUntil(() => fixture.eventClientCount() >= 1);
    const pullsBefore = countSessionPulls(fixture);
    fixture.emitReplayOverflow();
    await page.waitForFunction(
      () => window.FixThisConsoleDebug.consoleEventsDiagnostics().replayOverflowCount >= 1,
      null,
      { timeout: 8000 },
    );
    await page.waitForFunction(
      () => window.FixThisConsoleDebug.getState().session?.sessionId === 'session-1',
      null,
      { timeout: 8000 },
    );
    const diagnostics = await page.evaluate(() => window.FixThisConsoleDebug.consoleEventsDiagnostics());
    assert.equal(diagnostics.lastFallbackReason, 'replay_overflow');
    assert.ok(
      countSessionPulls(fixture) > pullsBefore,
      'replay overflow should trigger the documented recovery refresh',
    );
    recordReliabilityObservation({
      name: 'replay-overflow-diagnostics',
      eventSourceConnected: diagnostics.connected,
      requestSummary: summarizeRequests(fixture.getRequestLog()),
      fallbackReasons: ['replay_overflow'],
    });
  });
}

async function testStudioHttp() {
  const { chromium } = await loadPlaywright();
  const browser = await chromium.launch({ headless: true });
  try {
    const context = await browser.newContext({ permissions: ['clipboard-write', 'clipboard-read'] });
    context.setDefaultTimeout(8000);
    const page = await openConsolePage(context, process.env.STUDIO_FIXTURE_URL);
    const other = await openConsolePage(await browser.newContext(), process.env.STUDIO_FIXTURE_URL);
    const responseFor = (tab, suffix) => tab.waitForResponse(res => new URL(res.url()).pathname.endsWith(suffix));
    const submit = async (tab, button, suffix) => {
      const result = responseFor(tab, suffix);
      await tab.click(button);
      return result;
    };
    const copy = async (expectedTag, comment) => {
      const marked = responseFor(page, '/items/mark-handed-off');
      marked.catch(() => {});
      const preview = responseFor(page, '/handoff-preview');
      preview.catch(() => {});
      const saved = await submit(page, '#copyPromptButton', '/items/batch');
      assert.equal(saved.status(), 200);
      assert.equal(saved.request().headers()['if-match'], expectedTag);
      const item = (await saved.json()).items.find(it => it.comment === comment);
      for (const res of await Promise.all([preview, marked])) {
        assert.equal(res.status(), 200);
        assert.deepEqual(res.request().postDataJSON().itemIds, [item.itemId]);
      }
      return saved.headers().etag;
    };
    await createDraftAnnotation(page, 'First');
    await createDraftAnnotation(other, 'Other tab');
    await page.route('**/handoff-preview', route => route.fulfill({ status: 503, json: { error: 'offline' } }), { times: 1 });
    const rejected = responseFor(page, '/handoff-preview');
    const saved = await submit(page, '#copyPromptButton', '/items/batch');
    assert.equal(saved.status(), 200);
    assert.equal(saved.request().headers()['if-match'], undefined);
    assert.equal((await rejected).status(), 503);
    const firstTag = await copy(saved.headers().etag, 'First');
    assert.equal(firstTag, '"2"');
    const stale = await submit(other, '#copyPromptButton', '/items/batch');
    assert.equal(stale.status(), 412);
    await other.click('#sessionBoundarySheet [data-boundary-action="cancel"]');
    assert.equal(await other.inputValue('#annotationCommentInput'), 'Other tab');
    await page.reload();
    await page.waitForFunction(() => window.FixThisConsoleDebug?.getState().session?.items.length === 1);
    await createDraftAnnotation(page, 'Second');
    assert.equal(await copy(firstTag, 'Second'), '"3"');
    await other.close();
    const ids = await page.evaluate(() => window.FixThisConsoleDebug.getState().session.items.map(item => item.itemId));
    assert.equal(ids.length, 2);
    await page.route('**/api/agent-handoffs', route => route.fulfill({ status: 503, json: { error: 'offline' } }), { times: 1 });
    for (const expected of [503, 200]) {
      const sent = await submit(page, '#sendAgentButton', '/api/agent-handoffs');
      assert.deepEqual(sent.request().postDataJSON().itemIds, ids);
      assert.equal(sent.status(), expected);
      if (expected === 200) {
        assert.equal((await sent.json()).runtimeEvidence.skippedReason, 'multiple_screens');
        // A duplicate POST after an acknowledgement is lost must not act like explicit Re-save.
        const original = sent.request();
        assert.equal(original.headers()['x-fixthis-draft-only'], 'true');
        const replay = await context.request.post(original.url(), {
          headers: {
            'X-FixThis-Console-Token': original.headers()['x-fixthis-console-token'],
            'X-FixThis-Draft-Only': 'true',
          },
          data: original.postDataJSON(),
        });
        assert.equal(replay.status(), 409);
      }
    }
  } finally {
    await browser.close();
  }
}

async function run() {
  if (process.argv.includes('--studio')) return testStudioHttp();
  const { execFileSync } = await import('node:child_process');
  execFileSync('./gradlew', [':fixthis-mcp:studioBrowserTest', '--no-daemon'], { stdio: 'inherit' });
  await testTwoTabSseSync();
  await testLatePreviewIsolation();
  await testSsePreviewPushDoesNotPollPreview();
  await testSaveToMcpDoesNotPullSessionsWhenSseIsConnected();
  await testEventSourceReconnectRecovery();
  await testReplayOverflowDiagnostics();
  await testStalePreviewSaveRequiresConfirmation();
  await testNoSessionPollingUnderHealthySse();
  await testRepeatedSaveToMcpIdempotency();
  const report = buildConsoleReliabilityReport({ observations: reliabilityObservations });
  const paths = writeConsoleReliabilityReports(report);
  console.log(`Console reliability report: ${report.status}`);
  console.log(`JSON: ${paths.json}`);
  console.log(`Markdown: ${paths.markdown}`);
  if (report.status !== 'pass') {
    throw new Error(`console reliability report failed: ${paths.json}`);
  }
  console.log('PASS console browser reliability proof');
}

run().catch((error) => {
  // Never print capability URLs from browser call logs.
  console.error(String(error.stack || error).replace(/https?:\/\/[^\s"']+/g, '[fixture]'));
  process.exit(1);
});
