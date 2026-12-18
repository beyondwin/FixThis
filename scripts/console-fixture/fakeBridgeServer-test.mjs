import { test } from 'node:test';
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { connect } from 'node:net';
import { startFakeBridge } from './fakeBridgeServer.mjs';

test('startFakeBridge serves the console index and closes cleanly', async () => {
  const fixture = await startFakeBridge({ scenario: 'happy-path' });
  try {
    const response = await fetch(`${fixture.url}/`);
    assert.equal(response.status, 200);
    const body = await response.text();
    assert.match(body, /<title>FixThis/);
  } finally {
    await fixture.close();
  }
});

test('startFakeBridge records POST request log entries', async () => {
  const fixture = await startFakeBridge({ scenario: 'happy-path' });
  try {
    await fetch(`${fixture.url}/api/handoff`, {
      method: 'POST',
      body: JSON.stringify({ ping: 1 }),
      headers: { 'content-type': 'application/json' },
    });
    const log = fixture.getRequestLog();
    const entry = log.find((e) => e.path === '/api/handoff');
    assert.ok(entry, 'expected /api/handoff in request log');
    assert.equal(entry.method, 'POST');
  } finally {
    await fixture.close();
  }
});

test('applyScenario swaps active scenario', async () => {
  const fixture = await startFakeBridge({ scenario: 'happy-path' });
  try {
    await fixture.applyScenario('network-outage');
    const response = await fetch(`${fixture.url}/api/handoff`, { method: 'POST' });
    assert.equal(response.status, 503);
  } finally {
    await fixture.close();
  }
});

test('fake bridge serves core console routes', async () => {
  const fixture = await startFakeBridge({ scenario: 'happy-path' });
  try {
    for (const path of ['/api/session', '/api/sessions', '/api/connection', '/api/devices', '/api/preview']) {
      const response = await fetch(fixture.url + path);
      assert.equal(response.status, 200, path);
      assert.match(response.headers.get('content-type') || '', /application\/json/);
    }
  } finally {
    await fixture.close();
  }
});

test('fake bridge records handoff request count', async () => {
  const fixture = await startFakeBridge({ scenario: 'happy-path' });
  try {
    const response = await fetch(fixture.url + '/api/agent-handoffs', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ sessionId: 'session-1', itemIds: ['item-1'] }),
    });
    assert.equal(response.status, 200);
    assert.equal(fixture.getRequestLog().filter((r) => r.path === '/api/agent-handoffs').length, 1);
  } finally {
    await fixture.close();
  }
});

test('close finishes while a browser is reconnecting to the event stream', async () => {
  const fixture = await startFakeBridge({ scenario: 'happy-path' });
  const { port } = new URL(fixture.url);
  // EventSource reconnects as soon as its stream ends, so a new request can
  // already be in flight when the server starts waiting for connections.
  const reconnecting = connect(Number(port), '127.0.0.1');
  reconnecting.on('error', () => {});
  await once(reconnecting, 'connect');
  reconnecting.write('GET /api/events HTTP/1.1\r\nHost: 127.0.0.1\r\n');
  await new Promise((resolve) => setTimeout(resolve, 50));

  const closed = await Promise.race([
    fixture.close().then(() => true),
    new Promise((resolve) => setTimeout(resolve, 2000, false)),
  ]);
  reconnecting.destroy();
  assert.equal(closed, true, 'close() must not wait for clients that never disconnect');
});
