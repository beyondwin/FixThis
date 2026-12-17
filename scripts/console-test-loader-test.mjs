import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  consoleModuleClosure,
  consoleModuleSourceOrder,
  loadConsoleSymbols,
} from './console-test-loader.mjs';

test('consoleModuleSourceOrder expands dependencies before requested modules', () => {
  const order = consoleModuleSourceOrder(['draftStorageAdapter.js']);
  const requested = order.indexOf('draftStorageAdapter.js');
  const dependency = order.indexOf('domain/consoleBoundary.js');
  assert.ok(requested >= 0, 'requested module is present');
  assert.ok(dependency >= 0 && dependency < requested, 'its dependency comes first');
});

test('loadConsoleSymbols returns requested symbols from evaluated modules', () => {
  const m = loadConsoleSymbols({
    modules: ['undoRedo.js'],
    symbols: ['createHistory', 'recordAdd', 'undo', 'redo'],
  });
  const history = m.createHistory();
  m.recordAdd(history, { itemId: 'item-1' });
  assert.equal(history.undoStack.length, 1);
  assert.equal(typeof m.undo, 'function');
  assert.equal(typeof m.redo, 'function');
});

test('loadConsoleSymbols fails with a clear error for unknown symbols', () => {
  assert.throws(
    () => loadConsoleSymbols({ modules: ['undoRedo.js'], symbols: ['doesNotExist'] }),
    /Console symbol not found: doesNotExist/,
  );
});

test('consoleModuleClosure can be parsed by Function', () => {
  const source = consoleModuleClosure(['draftWorkspace.js']);
  assert.doesNotThrow(() => new Function(`${source}; return true;`));
});
