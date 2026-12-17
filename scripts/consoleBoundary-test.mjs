import { test } from 'node:test';
import assert from 'node:assert/strict';
import { loadConsoleSymbols } from './console-test-loader.mjs';

const m = loadConsoleSymbols({
  modules: ['domain/consoleBoundary.js'],
  symbols: [
    'errorBoundary',
    'normalizeStoredJson',
  ],
});

test('normalizeStoredJson handles malformed storage text', () => {
  assert.deepEqual(
    m.normalizeStoredJson('{bad json'),
    m.errorBoundary('invalid_storage_payload', 'Storage payload is not valid JSON.'),
  );
});
