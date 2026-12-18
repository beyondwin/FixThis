// The console bundle joins its modules into one script, so a module can use a
// name from any other. This reads what each module really uses. `@requires` is
// only the order in which the files are joined.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { runInNewContext } from 'node:vm';
import { parse } from 'acorn';
import { analyze } from 'eslint-scope';
import { consoleSourceFiles } from './build-console-assets.mjs';

const sourceDir = fileURLToPath(new URL('../fixthis-mcp/src/main/console/', import.meta.url));

const BROWSER_GLOBALS = [
  'AbortController', 'CSS', 'EventSource', 'Headers', 'MutationObserver', 'Node', 'ResizeObserver',
  'clearInterval', 'clearTimeout', 'console', 'document', 'fetch', 'localStorage', 'location', 'matchMedia',
  'navigator', 'requestAnimationFrame', 'sessionStorage', 'setInterval', 'setTimeout', 'window',
];
const LANGUAGE_GLOBALS = runInNewContext('Object.getOwnPropertyNames(globalThis)');

// Modules that use each other in a circle. Take a module out of the circle and
// delete its line. Do not add one.
const KNOWN_CYCLE = [
  'annotationCollections.js',
  'annotations.js',
  'api.js',
  'boundaryDialogVariants.js',
  'connection.js',
  'consoleApp.js',
  'devices.js',
  'events.js',
  'history.js',
  'historyPendingDedupe.js',
  'historySessionRow.js',
  'inspectorFooterActions.js',
  'main.js',
  'notificationCenter.js',
  'pendingRecoveryUi.js',
  'pollingBrowserAdapter.js',
  'presentation/annotationDetailView.js',
  'presentation/annotationListView.js',
  'presentation/previewRegionView.js',
  'presentation/promptReadinessView.js',
  'presentation/selectionOverlayView.js',
  'presentation/sourceNavigation.js',
  'presentation/studioPanels.js',
  'preview.js',
  'previewBrowserAdapter.js',
  'prompt.js',
  'rendering.js',
  'runtimeEvidence.js',
  'sessions-polling.js',
  'shortcuts.js',
  'staleness.js',
  'state.js',
  'studioWorkflowAdapter.js',
  'verificationReceipt.js',
];

function readModule(source) {
  const options = { ecmaVersion: 2022, sourceType: 'script' };
  const { globalScope } = analyze(parse(source, { ...options, ranges: true }), options);
  return {
    declares: globalScope.variables.map((variable) => variable.name),
    uses: [...new Set(globalScope.through.map((reference) => reference.identifier.name))],
  };
}

function problems(modules, knownCycle) {
  const owner = new Map();
  const found = [];
  for (const [file, { declares }] of modules) {
    for (const name of declares) {
      if (owner.has(name)) found.push(`${name} is declared in both ${owner.get(name)} and ${file}`);
      owner.set(name, file);
    }
  }
  const known = new Set([...BROWSER_GLOBALS, ...LANGUAGE_GLOBALS]);
  const uses = new Map();
  for (const [file, module] of modules) {
    for (const name of module.uses) {
      if (!owner.has(name) && !known.has(name)) found.push(`${file} uses ${name}, which no module declares`);
    }
    uses.set(file, new Set(module.uses.map((name) => owner.get(name)).filter((other) => other && other !== file)));
  }
  const reaches = (from, to) => {
    const seen = new Set();
    const queue = [...uses.get(from)];
    while (queue.length) {
      const file = queue.pop();
      if (file === to) return true;
      if (seen.has(file)) continue;
      seen.add(file);
      queue.push(...uses.get(file));
    }
    return false;
  };
  for (const file of uses.keys()) {
    const inCycle = reaches(file, file);
    if (inCycle && !knownCycle.includes(file)) found.push(`${file} joined the dependency cycle`);
    if (!inCycle && knownCycle.includes(file)) found.push(`${file} left the cycle. Delete it from KNOWN_CYCLE`);
  }
  for (const file of knownCycle) if (!uses.has(file)) found.push(`${file} is gone. Delete it from KNOWN_CYCLE`);
  return found;
}

const modulesOf = (sources) => new Map(Object.entries(sources).map(([file, source]) => [file, readModule(source)]));

test('console modules use only declared names and add nothing to the cycle', () => {
  const sources = Object.fromEntries(consoleSourceFiles(sourceDir)
    .map((file) => [file, readFileSync(sourceDir + file, 'utf8')]));
  assert.deepEqual(problems(modulesOf(sources), KNOWN_CYCLE), []);
});

test('an undeclared name, a double declaration, and a new cycle are reported', () => {
  const modules = modulesOf({
    'a.js': 'function a() { return b() + missing; }',
    'b.js': 'function b() { return a(); }',
    'c.js': 'function a() { return document.title; }',
    'd.js': 'const d = 1;',
  });
  assert.deepEqual(problems(modules, ['d.js', 'e.js']), [
    'a is declared in both a.js and c.js',
    'a.js uses missing, which no module declares',
    'd.js left the cycle. Delete it from KNOWN_CYCLE',
    'e.js is gone. Delete it from KNOWN_CYCLE',
  ]);
  const cycle = modulesOf({ 'a.js': 'function a() { b(); }', 'b.js': 'function b() { a(); }' });
  assert.deepEqual(problems(cycle, ['a.js']), ['b.js joined the dependency cycle']);
});
