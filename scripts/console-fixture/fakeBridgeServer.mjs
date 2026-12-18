import { readFileSync } from 'node:fs';
import http from 'node:http';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const root = resolve(here, '..', '..');

const indexHtml = readFileSync(resolve(root, 'fixthis-mcp/src/main/resources/console/index.html'), 'utf8');
const stylesCss = readFileSync(resolve(root, 'fixthis-mcp/src/main/resources/console/styles.css'), 'utf8');
const appJs = readFileSync(resolve(root, 'fixthis-mcp/src/main/resources/console/app.js'), 'utf8');
const transparentPng = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAFgwJ/lm7F1wAAAABJRU5ErkJggg==',
  'base64',
);
const fakeScreenshotSvg = [
  '<svg xmlns="http://www.w3.org/2000/svg" width="400" height="800" viewBox="0 0 400 800">',
  '<rect width="400" height="800" rx="28" fill="#f7fafc"/>',
  '<rect x="32" y="72" width="336" height="80" rx="14" fill="#dbeafe"/>',
  '<rect x="70" y="110" width="260" height="80" rx="16" fill="#2563eb"/>',
  '<rect x="48" y="240" width="304" height="380" rx="18" fill="#ffffff" stroke="#cbd5e1"/>',
  '</svg>',
].join('');

const pageHtml = indexHtml
  .replace('<!-- FIXTHIS_STYLES -->', () => `<style>${stylesCss}</style>`)
  .replace('<!-- FIXTHIS_SCRIPT -->', () => `<script>${appJs}</script>`);

const SCENARIOS = {
  'happy-path': () => ({}),
  'network-outage': () => ({
    handoffStatus: 503,
    pollErrno: 'ECONNREFUSED',
  }),
  'slow-handoff': () => ({
    handoffDelayMs: 6000,
  }),
  'multi-tab': () => ({}),
  'blocked-welcome': () => ({
    forceState: 'WELCOME',
  }),
  'first-run-ready': () => ({
    forceState: 'READY',
    readiness: {
      state: 'READY',
      cause: 'Debug app and FixThis sidekick are connected.',
      verify: 'Capture a screen from the feedback console.',
      fix: 'No recovery action required.',
      nextAction: 'Capture screen',
      details: {},
    },
  }),
  'unsupported-build': () => ({
    forceState: 'UNSUPPORTED_BUILD',
    readiness: {
      state: 'UNSUPPORTED_BUILD',
      cause: 'This build cannot expose the FixThis bridge.',
      verify: 'adb shell run-as <applicationId> ls files/fixthis/session.json',
      fix: 'Install a debuggable build with the FixThis sidekick enabled.',
      nextAction: 'Install a debuggable build with FixThis enabled.',
      details: { rawError: 'run-as: package not debuggable' },
    },
  }),
};

function initialSession() {
  const now = Date.now();
  return {
    schemaVersion: '1.0',
    sessionId: 'session-1',
    packageName: 'io.github.beyondwin.fixthis.sample',
    projectRoot: '/repo',
    ordinal: 1,
    status: 'active',
    createdAtEpochMillis: now,
    updatedAtEpochMillis: now,
    nextItemSequenceNumber: 1,
    screens: [],
    items: [],
    handoffBatches: [],
  };
}

function sessionSummary(session) {
  return {
    sessionId: session.sessionId,
    ordinal: session.ordinal,
    status: session.status,
    updatedAtEpochMillis: session.updatedAtEpochMillis,
    openItemCount: session.items.filter((item) => item.status !== 'resolved').length,
    resolvedItemCount: session.items.filter((item) => item.status === 'resolved').length,
    itemCount: session.items.length,
    screenCount: session.screens.length,
  };
}

function fakePreview(sessionId = 'session-1') {
  const now = Date.now();
  return {
    previewId: 'preview-1',
    sessionId,
    capturedAtEpochMillis: now,
    screen: {
      screenId: 'screen-1',
      capturedAtEpochMillis: now,
      displayName: 'Fake screen',
      roots: [],
      sourceIndexAvailable: false,
      screenshot: { desktopFullPath: '/tmp/fixthis-fake-preview.png' },
    },
    screenshotUrl: '/api/preview/preview-1/screenshot/full',
    fingerprint: 'fake-fingerprint',
  };
}

function json(res, body, status = 200) {
  res.writeHead(status, { 'content-type': 'application/json', 'cache-control': 'no-store' });
  res.end(JSON.stringify(body));
}

function sseFrame(name, data, id) {
  return `id: ${id}\nevent: ${name}\ndata: ${JSON.stringify(data)}\n\n`;
}

function readJson(req) {
  return new Promise((resolveRead) => {
    let body = '';
    req.setEncoding('utf8');
    req.on('data', (chunk) => { body += chunk; });
    req.on('end', () => {
      try {
        resolveRead(body ? JSON.parse(body) : {});
      } catch (_) {
        resolveRead({});
      }
    });
  });
}

export async function startFakeBridge(options = {}) {
  const initial = options.scenario ?? 'happy-path';
  if (!SCENARIOS[initial]) {
    throw new Error(`unknown scenario: ${initial}`);
  }
  let activeScenario = initial;
  let scenarioState = SCENARIOS[activeScenario]();
  let session = initialSession();
  const sessionsById = new Map([[session.sessionId, session]]);
  const previewDelays = new Map();
  const requestLog = [];
  const eventClients = new Set();
  let eventId = 0;
  const revisions = new Map();
  const revision = () => revisions.get(session.sessionId) || 0;
  function draftHeaders(res) {
    res.setHeader('X-FixThis-Draft-Instance', 'fixture');
    res.setHeader('X-FixThis-Draft-Revision', '"' + revision() + '"');
  }
  const savedDraftKeys = new Set();
  let nextFingerprintMismatch = null;

  function createSession({ sessionId, title } = {}) {
    const now = Date.now();
    const id = sessionId || `session-${sessionsById.size + 1}`;
    const next = {
      ...initialSession(),
      sessionId: id,
      title: title || id,
      ordinal: sessionsById.size + 1,
      createdAtEpochMillis: now,
      updatedAtEpochMillis: now,
    };
    sessionsById.set(id, next);
    return next;
  }

  function activeSession() {
    return session;
  }

  function openSession(sessionId) {
    const next = sessionsById.get(sessionId);
    if (next) {
      session = next;
    }
    return activeSession();
  }

  function delayPreviewForSession(sessionId, delayMs) {
    previewDelays.set(sessionId, Number(delayMs) || 0);
  }

  async function maybeDelayPreview(sessionId) {
    const delayMs = previewDelays.get(sessionId) || 0;
    if (delayMs > 0) await new Promise((resolve) => setTimeout(resolve, delayMs));
  }

  function emitEvent(name, data) {
    eventId += 1;
    const frame = sseFrame(name, data, eventId);
    for (const client of eventClients) {
      client.write(frame);
    }
  }

  const server = http.createServer(async (req, res) => {
    const url = new URL(req.url ?? '/', 'http://127.0.0.1');
    const entry = { method: req.method, path: url.pathname, time: Date.now() };
    requestLog.push(entry);

    if (req.method === 'GET' && (url.pathname === '/' || url.pathname === '/index.html')) {
      res.writeHead(200, { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store' });
      res.end(pageHtml);
      return;
    }
    if (url.pathname === '/api/server-version' && req.method === 'GET') {
      json(res, { serverBuildEpochMs: 0, serverGitSha: 'fake' });
      return;
    }
    if (url.pathname === '/api/events' && req.method === 'GET') {
      res.writeHead(200, {
        'content-type': 'text/event-stream; charset=utf-8',
        'cache-control': 'no-store',
        connection: 'keep-alive',
      });
      eventClients.add(res);
      res.write(sseFrame('snapshot', {
        session,
        sessions: { sessions: Array.from(sessionsById.values()).map(sessionSummary) },
        connection: {
          state: scenarioState.forceState || 'READY',
          connection: 'connected',
          selectedDevice: { serial: 'fake-device', label: 'Fake Device', state: 'device', selected: true },
        },
      }, ++eventId));
      req.on('close', () => eventClients.delete(res));
      return;
    }
    if (url.pathname.endsWith('/screenshot/full') && req.method === 'GET') {
      res.writeHead(200, { 'content-type': 'image/svg+xml; charset=utf-8', 'cache-control': 'no-store' });
      res.end(fakeScreenshotSvg);
      return;
    }

    const outageApiPaths = ['/api/session', '/api/sessions', '/api/agent-handoffs'];
    if (scenarioState.pollErrno === 'ECONNREFUSED' && outageApiPaths.includes(url.pathname)) {
      req.socket.destroy();
      return;
    }

    if (url.pathname === '/api/session' && req.method === 'GET') {
      draftHeaders(res);
      json(res, session);
      return;
    }
    if (url.pathname === '/api/session/open' && req.method === 'POST') {
      const body = await readJson(req);
      if (body.newSession) {
        const next = createSession();
        session = next;
      } else if (body.sessionId) {
        openSession(body.sessionId);
      }
      session.updatedAtEpochMillis = Date.now();
      emitEvent('session-updated', { sessionId: session.sessionId, session });
      emitEvent('sessions-updated', { sessionId: session.sessionId, sessions: { sessions: Array.from(sessionsById.values()).map(sessionSummary) } });
      draftHeaders(res);
      json(res, session);
      return;
    }
    if (url.pathname === '/api/sessions' && req.method === 'GET') {
      json(res, { sessions: Array.from(sessionsById.values()).map(sessionSummary) });
      return;
    }
    if (url.pathname === '/api/connection' && req.method === 'GET') {
      json(res, {
        state: scenarioState.forceState || 'READY',
        connection: 'connected',
        headline: 'Connected',
        message: 'Fake bridge connected',
        primaryAction: 'CAPTURE',
        packageName: session.packageName,
        selectedDevice: { serial: 'fake-device', label: 'Fake Device', state: 'device', selected: true },
        devices: [{ serial: 'fake-device', label: 'Fake Device', state: 'device', selected: true }],
        details: { bridgeState: 'connected' },
        readiness: scenarioState.readiness || {
          state: 'READY',
          cause: 'Debug app and FixThis sidekick are connected.',
          verify: 'Capture a screen from the feedback console.',
          fix: 'No recovery action required.',
          nextAction: 'Capture screen',
          details: {},
        },
      });
      return;
    }
    if (url.pathname === '/api/devices' && req.method === 'GET') {
      json(res, {
        devices: [{ serial: 'fake-device', label: 'Fake Device', state: 'device', selected: true }],
        selectedSerial: 'fake-device',
      });
      return;
    }
    if (url.pathname === '/api/device/select' && req.method === 'POST') {
      json(res, {
        devices: [{ serial: 'fake-device', label: 'Fake Device', state: 'device', selected: true }],
        selectedSerial: 'fake-device',
      });
      return;
    }
    if (url.pathname === '/api/preview' && req.method === 'GET') {
      const previewSessionId = url.searchParams.get('sessionId') || session.sessionId;
      await maybeDelayPreview(previewSessionId);
      const preview = fakePreview(previewSessionId);
      emitEvent('preview-ready', { sessionId: previewSessionId, preview });
      json(res, preview);
      return;
    }
    if (url.pathname === '/api/items/batch' && req.method === 'POST') {
      const body = await readJson(req);
      draftHeaders(res);
      const tag = req.headers['if-match'];
      const instance = req.headers['x-fixthis-draft-instance'];
      const current = '"' + revision() + '"';
      if (tag !== '*' && ((tag ? tag !== current : revision() !== 0) || (instance && instance !== 'fixture'))) {
        res.setHeader('ETag', current);
        json(res, { state: 'STALE_PREVIEW', serverDraft: session }, 412);
        return;
      }
      if (nextFingerprintMismatch && body.forceMismatchOverride !== true) {
        const conflict = nextFingerprintMismatch;
        nextFingerprintMismatch = null;
        json(res, {
          error: 'screen_fingerprint_mismatch',
          frozenFingerprint: conflict.frozenFingerprint || body.frozenFingerprint || 'frozen-fingerprint',
          currentFingerprint: conflict.currentFingerprint || 'current-fingerprint',
        }, 409);
        return;
      }
      const now = Date.now();
      const screen = {
        ...(body.screen || fakePreview(session.sessionId).screen),
        screenshot: { desktopFullPath: '/tmp/fixthis-first-run-smoke.png' },
      };
      if (!session.screens.some((candidate) => candidate.screenId === screen.screenId)) {
        session.screens.push(screen);
      }
      const items = Array.isArray(body.items) ? body.items : [];
      for (const draft of items) {
        const draftKey = body.workspaceId && draft.draftItemId ? `${session.sessionId}:${body.workspaceId}\u0000${draft.draftItemId}` : null;
        if (draftKey && savedDraftKeys.has(draftKey)) continue;
        if (draftKey) savedDraftKeys.add(draftKey);
        session.items.push({
          itemId: `item-${session.items.length + 1}`,
          screenId: screen.screenId,
          createdAtEpochMillis: now,
          updatedAtEpochMillis: now,
          target: {
            type: draft.targetType || 'visual_area',
            boundsInWindow: draft.bounds || { left: 10, top: 10, right: 80, bottom: 80 },
          },
          label: draft.label || 'First-run annotation',
          severity: draft.severity || 'med',
          comment: draft.comment || 'First-run annotation',
          sequenceNumber: session.items.length + 1,
          delivery: 'draft',
          status: 'open',
          clientWorkspaceId: body.workspaceId || null,
          clientDraftItemId: draft.draftItemId || null,
        });
      }
      session.updatedAtEpochMillis = now;
      revisions.set(session.sessionId, revision() + 1);
      res.setHeader('ETag', '"' + revision() + '"');
      session.nextItemSequenceNumber = session.items.length + 1;
      emitEvent('session-updated', { sessionId: session.sessionId, session });
      emitEvent('sessions-updated', { sessionId: session.sessionId, sessions: { sessions: Array.from(sessionsById.values()).map(sessionSummary) } });
      json(res, session);
      return;
    }
    if (url.pathname === '/api/agent-handoffs' && req.method === 'POST') {
      const body = await readJson(req);
      if (scenarioState.handoffStatus) {
        json(res, { error: 'outage' }, scenarioState.handoffStatus);
        return;
      }
      if (scenarioState.handoffDelayMs) {
        await new Promise((r) => setTimeout(r, scenarioState.handoffDelayMs));
      }
      const itemIds = Array.isArray(body.itemIds) ? body.itemIds : [];
      const now = Date.now();
      session.updatedAtEpochMillis = now;
      session.items = session.items.map((item) => itemIds.includes(item.itemId)
        ? { ...item, delivery: 'sent', sentAtEpochMillis: now, lastHandedOffAtEpochMillis: now }
        : item);
      emitEvent('session-updated', { sessionId: session.sessionId, session });
      emitEvent('sessions-updated', { sessionId: session.sessionId, sessions: { sessions: Array.from(sessionsById.values()).map(sessionSummary) } });
      json(res, { session, prompt: 'Fake handoff prompt' });
      return;
    }

    if (url.pathname === '/api/handoff' && req.method === 'POST') {
      if (scenarioState.handoffStatus) {
        res.writeHead(scenarioState.handoffStatus, { 'content-type': 'text/plain' });
        res.end('outage');
        return;
      }
      if (scenarioState.handoffDelayMs) {
        await new Promise((r) => setTimeout(r, scenarioState.handoffDelayMs));
      }
      res.writeHead(200, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ ok: true }));
      return;
    }

    if (url.pathname.startsWith('/api/session/')) {
      if (scenarioState.pollErrno === 'ECONNREFUSED') {
        req.socket.destroy();
        return;
      }
      res.writeHead(200, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ ok: true }));
      return;
    }

    res.writeHead(404, { 'content-type': 'text/plain' });
    res.end('not found');
  });

  await new Promise((resolveListen) => server.listen(0, '127.0.0.1', resolveListen));
  const address = server.address();
  const url = `http://127.0.0.1:${address.port}`;

  const fixture = {
    url,
    consoleUrl: url,
    getRequestLog: () => requestLog.slice(),
    createSession,
    openSession,
    currentSession: () => session,
    delayPreviewForSession,
    seedAnnotation: (overrides = {}) => {
      const now = Date.now();
      const screen = {
        screenId: overrides.screenId || 'screen-1',
        capturedAtEpochMillis: now,
        displayName: 'Fake screen',
        roots: [],
        sourceIndexAvailable: false,
      };
      if (!session.screens.some((candidate) => candidate.screenId === screen.screenId)) {
        session.screens.push(screen);
      }
      const item = {
        itemId: overrides.itemId || `item-${session.items.length + 1}`,
        screenId: screen.screenId,
        createdAtEpochMillis: now,
        updatedAtEpochMillis: now,
        target: {
          type: 'visual_area',
          boundsInWindow: { left: 10, top: 10, right: 80, bottom: 80 },
        },
        label: overrides.label || 'Fake button',
        severity: 'med',
        comment: overrides.comment || 'Seeded annotation',
        sequenceNumber: session.items.length + 1,
        delivery: 'draft',
        status: 'open',
      };
      session.items.push(item);
      session.updatedAtEpochMillis = now;
      session.nextItemSequenceNumber = session.items.length + 1;
      return item;
    },
    closeEventClients: () => {
      for (const client of Array.from(eventClients)) client.end();
      eventClients.clear();
    },
    emitSessionUpdated: () => {
      emitEvent('session-updated', { sessionId: session.sessionId, session });
      emitEvent('sessions-updated', { sessionId: session.sessionId, sessions: { sessions: Array.from(sessionsById.values()).map(sessionSummary) } });
      return session;
    },
    emitPreviewReady: (sessionId = session.sessionId, overrides = {}) => {
      const preview = { ...fakePreview(sessionId), ...overrides };
      emitEvent('preview-ready', { sessionId, preview });
      return preview;
    },
    emitReplayOverflow: () => {
      emitEvent('replay-overflow', { reason: 'test overflow' });
    },
    rejectNextBatchForFingerprintMismatch: (conflict = {}) => {
      nextFingerprintMismatch = {
        frozenFingerprint: conflict.frozenFingerprint || 'frozen-fingerprint',
        currentFingerprint: conflict.currentFingerprint || 'current-fingerprint',
      };
    },
    previewRequestCount: () => requestLog.filter((entry) =>
      entry.method === 'GET' && entry.path === '/api/preview'
    ).length,
    eventClientCount: () => eventClients.size,
    runScenario: async ({ scenario, overrides = {} } = {}) => {
      if (!SCENARIOS[scenario]) {
        throw new Error(`unknown scenario: ${scenario}`);
      }
      activeScenario = scenario;
      scenarioState = { ...SCENARIOS[scenario](), ...overrides };
    },
    applyScenario: async (name) => fixture.runScenario({ scenario: name }),
    close: async () => {
      for (const client of Array.from(eventClients)) client.end();
      eventClients.clear();
      const closed = new Promise((resolveClose) => server.close(resolveClose));
      // A browser that is still open reconnects its event stream right away.
      server.closeAllConnections();
      await closed;
    },
  };
  return fixture;
}

export const FIXTURE_SCENARIO_KEYS = Object.keys(SCENARIOS);
