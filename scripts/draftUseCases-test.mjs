import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const sources = [
  'draftWorkspace.js',
  'draftWorkspaceHistory.js',
  'draftPorts.js',
  'draftApiAdapter.js',
  'draftUseCases.js',
].map((name) => readFileSync(resolve(root, 'fixthis-mcp/src/main/console', name), 'utf8')).join('\n');
const factory = new Function(`${sources}; return {
  createEmptyDraftWorkspace,
  createFakeDraftPorts,
  startDraftFreeze,
  addDraftItem,
  updateDraftItem,
  deleteDraftItem,
  persistDraftWorkspace,
  resolveDraftBoundary,
  resolveLifecycleBoundary
};`);
const m = factory();

test('startDraftFreeze captures session preview context through ports', async () => {
  const ports = m.createFakeDraftPorts({
    ids: { nextWorkspaceId: () => 'ws-a', nextDraftItemId: () => 'draft-unused' },
    clock: { now: () => 1234 },
    preview: {
      capture: async () => ({ previewId: 'preview-a', screen: { screenId: 'screen-a', fingerprint: 'fp-a' }, activity: 'MainActivity' }),
      screenshotUrl: (previewId, sessionId) => `/api/preview/${previewId}/screenshot/full?sessionId=${sessionId}`,
    },
  });
  const workspace = await m.startDraftFreeze(m.createEmptyDraftWorkspace(), {
    sessionId: 'session-a',
    selectedDeviceSerial: 'device-a',
  }, ports);
  assert.equal(workspace.workspaceId, 'ws-a');
  assert.equal(workspace.context.sessionId, 'session-a');
  assert.equal(workspace.context.previewId, 'preview-a');
  assert.equal(workspace.context.screenFingerprint, 'fp-a');
});

test('add update delete use cases use stable draft item ids and history', () => {
  const ports = m.createFakeDraftPorts({ ids: { nextDraftItemId: () => 'draft-1', nextWorkspaceId: () => 'ws-unused' } });
  let workspace = {
    workspaceId: 'ws-a',
    revision: 1,
    lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a' },
    screen: {},
    screenshotUrl: '/shot.png',
    items: [],
    history: { undoStack: [], redoStack: [] },
  };
  workspace = m.addDraftItem(workspace, { targetType: 'area', bounds: { left: 1, top: 1, right: 2, bottom: 2 }, label: 'Area' }, ports);
  assert.equal(workspace.items[0].draftItemId, 'draft-1');
  workspace = m.updateDraftItem(workspace, 'draft-1', { comment: 'fix' });
  assert.equal(workspace.items[0].comment, 'fix');
  workspace = m.deleteDraftItem(workspace, 'draft-1');
  assert.equal(workspace.items.length, 0);
  assert.equal(workspace.history.undoStack.at(-1).kind, 'delete');
});

test('updateDraftItem can update typing state without polluting undo history', () => {
  let workspace = {
    workspaceId: 'ws-a',
    revision: 1,
    lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a' },
    screen: {},
    screenshotUrl: '/shot.png',
    items: [{ draftItemId: 'draft-1', comment: '', label: 'Old label' }],
    history: { undoStack: [], redoStack: [] },
  };

  workspace = m.updateDraftItem(workspace, 'draft-1', { comment: 'typing' }, { recordHistory: false });

  assert.equal(workspace.revision, 2);
  assert.equal(workspace.items[0].comment, 'typing');
  assert.equal(workspace.history.undoStack.length, 0);
});

test('persistDraftWorkspace returns conflict without clearing workspace', async () => {
  const workspace = {
    workspaceId: 'ws-a',
    revision: 2,
    lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a', screenFingerprint: 'fp-a' },
    screen: { screenId: 'screen-a' },
    items: [{ draftItemId: 'draft-1', targetType: 'area', bounds: { left: 1, top: 1, right: 2, bottom: 2 }, comment: 'fix' }],
  };
  const ports = m.createFakeDraftPorts({
    feedbackApi: {
      saveDraftWorkspace: async () => ({ conflict: { error: 'screen_fingerprint_mismatch' } }),
    },
  });
  const result = await m.persistDraftWorkspace(workspace, ports);
  assert.equal(result.workspace.lifecycle, 'conflict');
  assert.equal(result.workspace.items.length, 1);
});

test('persistDraftWorkspace treats stale draft save as conflict without clearing workspace', async () => {
  const workspace = {
    workspaceId: 'ws-a',
    revision: 2,
    lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a', screenFingerprint: 'fp-a' },
    screen: { screenId: 'screen-a' },
    items: [{ draftItemId: 'draft-1', targetType: 'area', bounds: { left: 1, top: 1, right: 2, bottom: 2 }, comment: 'save me' }],
  };
  const ports = m.createFakeDraftPorts({
    feedbackApi: {
      saveDraftWorkspace: async () => ({
        staleDraft: {
          state: 'STALE_PREVIEW',
          serverDraft: { sessionId: 'session-a', items: [{ itemId: 'server-item' }] },
        },
        etag: '"1"',
      }),
    },
  });

  const result = await m.persistDraftWorkspace(workspace, ports);

  assert.equal(result.workspace.lifecycle, 'conflict');
  assert.equal(result.workspace.items.length, 1);
  assert.equal(result.conflict.error, 'stale_draft');
  assert.equal(result.session, null);
});

test('persistDraftWorkspace can retry stale draft save with overwrite resolver', async () => {
  const calls = [];
  const workspace = {
    workspaceId: 'ws-a',
    revision: 2,
    lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a', screenFingerprint: 'fp-a' },
    screen: { screenId: 'screen-a' },
    items: [{ draftItemId: 'draft-1', targetType: 'area', bounds: { left: 1, top: 1, right: 2, bottom: 2 }, comment: 'save me' }],
  };
  const ports = m.createFakeDraftPorts({
    feedbackApi: {
      saveDraftWorkspace: async (_request, init = {}) => {
        calls.push(init);
        if (!init.ifMatch) {
          return {
            staleDraft: { state: 'STALE_PREVIEW', serverDraft: { sessionId: 'session-a', items: [] } },
            etag: '"1"',
          };
        }
        return { sessionId: 'session-a', items: [{
          itemId: 'item-1', clientWorkspaceId: _request.workspaceId, clientDraftItemId: _request.items[0].draftItemId,
        }] };
      },
    },
    staleDraftConflict: {
      resolve: async ({ feedbackApi, request }) => ({
        action: 'overwrite',
        retry: () => feedbackApi.saveDraftWorkspace(request, { ifMatch: '*' }),
      }),
    },
  });

  const result = await m.persistDraftWorkspace(workspace, ports);

  assert.equal(calls.length, 2);
  assert.equal(calls[1].ifMatch, '*');
  assert.equal(result.workspace.lifecycle, 'empty');
  assert.equal(result.session.sessionId, 'session-a');
  assert.deepEqual(result.itemIds, ['item-1']);
});

test('resolveDraftBoundary keep saves recoverable workspace without discard', async () => {
  const saved = [];
  const workspace = { workspaceId: 'ws-a', context: { sessionId: 'session-a' }, items: [{ draftItemId: 'draft-1' }] };
  const ports = m.createFakeDraftPorts({
    boundaryPrompt: { choose: async () => 'keep' },
    storage: { saveWorkspace: (value) => saved.push(value) },
  });
  const result = await m.resolveDraftBoundary(workspace, { kind: 'open-session' }, ports);
  assert.equal(result.choice, 'keep');
  assert.equal(saved[0].workspaceId, 'ws-a');
});

test('resolveLifecycleBoundary cancels context change when pending recovery has comments', async () => {
  const recovery = {
    schemaVersion: 2,
    sessionId: 'session-a',
    workspaceId: 'ws-recovery',
    revision: 1,
    lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a' },
    screen: {},
    screenshotUrl: '/shot.png',
    items: [{ draftItemId: 'draft-1', comment: 'recover this' }],
  };
  const prompts = [];
  const ports = m.createFakeDraftPorts({
    recoveryPrompt: {
      choose: async (nextRecovery, action) => {
        prompts.push([nextRecovery.workspaceId, action.kind]);
        return 'cancel';
      },
    },
  });

  const result = await m.resolveLifecycleBoundary({
    action: 'new-session',
    activeWorkspace: m.createEmptyDraftWorkspace(),
    pendingRecovery: recovery,
    ports,
  });

  assert.equal(result.outcome, 'cancel');
  assert.equal(result.nextPendingRecovery, recovery);
  assert.deepEqual(prompts, [['ws-recovery', 'new-session']]);
});

test('resolveLifecycleBoundary clears pending recovery only after explicit clear choice', async () => {
  const deleted = [];
  const recovery = {
    schemaVersion: 2,
    sessionId: 'session-a',
    workspaceId: 'ws-recovery',
    context: { sessionId: 'session-a' },
    items: [{ draftItemId: 'draft-1', comment: 'recover this' }],
  };
  const ports = m.createFakeDraftPorts({
    recoveryPrompt: { choose: async () => 'clear' },
    storage: { deleteWorkspace: (sessionId, workspaceId) => deleted.push([sessionId, workspaceId]) },
  });

  const result = await m.resolveLifecycleBoundary({
    action: 'delete-session',
    targetSessionId: 'session-a',
    activeWorkspace: m.createEmptyDraftWorkspace(),
    pendingRecovery: recovery,
    ports,
  });

  assert.equal(result.outcome, 'continue');
  assert.equal(result.nextPendingRecovery, null);
  assert.deepEqual(deleted, [['session-a', 'ws-recovery']]);
});

test('resolveLifecycleBoundary save conflict cancels and keeps active workspace', async () => {
  const workspace = {
    workspaceId: 'ws-a',
    revision: 2,
    lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a', screenFingerprint: 'fp-a' },
    screen: { screenId: 'screen-a' },
    items: [{ draftItemId: 'draft-1', targetType: 'area', bounds: { left: 1, top: 1, right: 2, bottom: 2 }, comment: 'save me' }],
  };
  const ports = m.createFakeDraftPorts({
    boundaryPrompt: { choose: async () => 'save' },
    feedbackApi: {
      saveDraftWorkspace: async () => ({ conflict: { error: 'screen_fingerprint_mismatch' } }),
    },
  });

  const result = await m.resolveLifecycleBoundary({
    action: 'open-session',
    targetSessionId: 'session-b',
    activeWorkspace: workspace,
    pendingRecovery: null,
    ports,
  });

  assert.equal(result.outcome, 'cancel');
  assert.equal(result.nextWorkspace.lifecycle, 'conflict');
  assert.equal(result.nextWorkspace.items.length, 1);
});

test('resolveLifecycleBoundary save persists written items without sending blank pins', async () => {
  const savedRequests = [];
  const savedRecovery = [];
  const workspace = {
    workspaceId: 'ws-a',
    revision: 2,
    lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a', screenFingerprint: 'fp-a' },
    screen: { screenId: 'screen-a' },
    screenshotUrl: '/shot.png',
    items: [
      {
        draftItemId: 'draft-written',
        targetType: 'area',
        bounds: { left: 1, top: 1, right: 2, bottom: 2 },
        comment: 'save me',
      },
      {
        draftItemId: 'draft-blank',
        targetType: 'area',
        bounds: { left: 3, top: 3, right: 4, bottom: 4 },
        comment: '',
      },
    ],
  };
  const ports = m.createFakeDraftPorts({
    boundaryPrompt: { choose: async () => 'save' },
    feedbackApi: {
      saveDraftWorkspace: async (request) => {
        savedRequests.push(request);
        if (request.items.some((item) => !String(item.comment || '').trim())) {
          throw new Error('server rejected blank comments');
        }
        return { sessionId: 'session-a', items: [{
          itemId: 'item-1', clientWorkspaceId: request.workspaceId, clientDraftItemId: request.items[0].draftItemId,
        }] };
      },
    },
    storage: {
      saveWorkspace: (value) => savedRecovery.push(value),
      deleteWorkspace: () => {},
    },
  });

  const result = await m.resolveLifecycleBoundary({
    action: 'open-session',
    targetSessionId: 'session-b',
    activeWorkspace: workspace,
    pendingRecovery: null,
    ports,
  });

  assert.equal(result.outcome, 'continue');
  assert.equal(result.nextWorkspace.lifecycle, 'empty');
  assert.deepEqual(savedRequests[0].items.map((item) => item.draftItemId), ['draft-written']);
  assert.deepEqual(savedRecovery, []);
});

test('resolveLifecycleBoundary keep stores active draft and clears active workspace projection', async () => {
  const saved = [];
  const workspace = {
    workspaceId: 'ws-a',
    revision: 2,
    lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a' },
    screen: {},
    screenshotUrl: '/shot.png',
    items: [{ draftItemId: 'draft-1', comment: 'keep me local' }],
  };
  const ports = m.createFakeDraftPorts({
    boundaryPrompt: { choose: async () => 'keep' },
    storage: { saveWorkspace: (value) => saved.push(value) },
  });

  const result = await m.resolveLifecycleBoundary({
    action: 'open-session',
    targetSessionId: 'session-b',
    activeWorkspace: workspace,
    pendingRecovery: null,
    ports,
  });

  assert.equal(result.outcome, 'continue');
  assert.equal(result.nextWorkspace.lifecycle, 'empty');
  assert.equal(saved[0].workspaceId, 'ws-a');
});

function retryWorkspace(keys, draftBase) {
  return {
    workspaceId: 'ws', revision: 1, lifecycle: 'editing',
    context: { sessionId: 'session-a', previewId: 'preview-a', draftBase },
    items: keys.map(draftItemId => ({
      draftItemId, targetType: 'area', bounds: { left: 1, top: 1, right: 2, bottom: 2 }, comment: 'fix',
    })),
  };
}

const savedItem = key => ({ itemId: key, clientWorkspaceId: 'ws', clientDraftItemId: key });

test('two saves carry the successful base into a fresh port without using local edit revision', async () => {
  const attempts = [];
  const ports = () => m.createFakeDraftPorts({ feedbackApi: {
    saveDraftWorkspace: async (_, init) => {
      attempts.push(init);
      return { session: { sessionId: 'session-a', items: [savedItem('A')] }, etag: '"1"', instance: 'one' };
    },
  } });
  const result = await m.persistDraftWorkspace(retryWorkspace(['A']), ports());
  await m.persistDraftWorkspace(retryWorkspace(['A'], result.draftBase), ports());
  assert.equal(attempts[1].ifMatch, '"1"');
  assert.equal(attempts[1].instance, 'one');
});

for (const [requested, response] of [[['A', 'B'], ['B', 'A']], [['A'], ['A', 'C']], [['A'], ['C', 'A']]]) {
  test('draft IDs follow request order ' + requested + ' from ' + response, async () => {
    const ports = m.createFakeDraftPorts({ feedbackApi: {
      saveDraftWorkspace: async () => ({ sessionId: 'session-a', items: response.map(savedItem) }),
    } });
    const result = await m.persistDraftWorkspace(retryWorkspace(requested), ports, { onlyWrittenComments: true });
    assert.deepEqual(result.itemIds, requested);
  });
}

test('missing, foreign and duplicate keys stop delivery and retain recovery', async () => {
  for (const items of [[], [{ ...savedItem('A'), clientWorkspaceId: 'other' }], [savedItem('A'), savedItem('A')]]) {
    let deleted = false;
    const ports = m.createFakeDraftPorts({
      feedbackApi: { saveDraftWorkspace: async () => ({ sessionId: 'session-a', items }) },
      storage: { deleteWorkspace: () => { deleted = true; } },
    });
    await assert.rejects(m.persistDraftWorkspace(retryWorkspace(['A']), ports, { onlyWrittenComments: true }), /draft/i);
    assert.equal(deleted, false);
  }
});

test('boundary cancellation preserves pins, adopting server synchronizes the next save base', async () => {
  const base = { etag: '"5"', instance: 'new' };
  const server = { sessionId: 'session-a', items: [savedItem('C')] };
  for (const action of ['cancel', 'useServer']) {
    const activeWorkspace = retryWorkspace(['A', 'pin'], { etag: '"5"', instance: 'old' });
    activeWorkspace.items[1].comment = '';
    const ports = m.createFakeDraftPorts({
      boundaryPrompt: { choose: async () => 'save' },
      staleDraftConflict: { resolve: async () => ({ action }) },
      feedbackApi: { saveDraftWorkspace: async () => ({ ...base, staleDraft: { serverDraft: server } }) },
    });
    const result = await m.resolveLifecycleBoundary({ action: 'new-session', activeWorkspace, ports });
    if (action === 'cancel') {
      assert.equal(result.outcome, 'cancel');
      assert.deepEqual(result.nextWorkspace.items, activeWorkspace.items);
      assert.equal(result.nextWorkspace.context.draftBase.instance, 'old');
    } else {
      assert.equal(result.savedSession, server);
      assert.deepEqual(result.draftBase, base);
      assert.equal(result.nextWorkspace.lifecycle, 'empty');
      ports.feedbackApi.saveDraftWorkspace = async (_, init) => {
        assert.deepEqual(init, { ifMatch: '"5"', instance: 'new' });
        return { session: server, ...base };
      };
      await m.persistDraftWorkspace(retryWorkspace(['C'], result.draftBase), ports);
    }
  }
});

test('a retry never delivers a stale comment or an already sent key', async () => {
  for (const fields of [{ comment: 'previous text' }, { comment: 'fix', delivery: 'sent' }]) {
    const ports = m.createFakeDraftPorts({
      feedbackApi: { saveDraftWorkspace: async () => ({
        sessionId: 'session-a', items: [{ ...savedItem('A'), ...fields }],
      }) },
      storage: { deleteWorkspace: () => assert.fail('lost pending edits') },
    });
    await assert.rejects(m.persistDraftWorkspace(retryWorkspace(['A']), ports, { onlyWrittenComments: true }), /saved note|already sent/i);
  }
});

test('save and switch keeps the recovery copy when a deduplicated note has older text', async () => {
  let deleted = false;
  const activeWorkspace = retryWorkspace(['A']);
  const ports = m.createFakeDraftPorts({
    boundaryPrompt: { choose: async () => 'save' },
    feedbackApi: { saveDraftWorkspace: async () => ({
      sessionId: 'session-a', items: [{ ...savedItem('A'), comment: 'old' }],
    }) },
    storage: { deleteWorkspace: () => { deleted = true; } },
  });
  await assert.rejects(m.resolveLifecycleBoundary({
    action: 'open-session', targetSessionId: 'other', activeWorkspace, ports,
  }), /saved note/i);
  assert.equal(deleted, false);
  assert.equal(activeWorkspace.items[0].comment, 'fix');
});
