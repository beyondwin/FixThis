import assert from 'node:assert/strict';
import test from 'node:test';
import { nodeTestFiles, readCiTestCoverage, testFilesRunBy, workflowCommands } from './ci-test-coverage.mjs';

// Tests that cannot run in the pull-request workflow, each with its reason.
const runElsewhere = new Map([]);

test('every Node test runs in CI or states why it does not', () => {
  const covered = readCiTestCoverage();
  const missing = nodeTestFiles().filter((file) => !covered.has(file) && !runElsewhere.has(file));
  assert.deepEqual(missing, [], 'Add the test to scripts/console-tests.json or the scripts:test command');
});

test('exceptions name existing tests that CI does not already run', () => {
  const covered = readCiTestCoverage();
  const all = new Set(nodeTestFiles());
  for (const [file, reason] of runElsewhere) {
    assert.ok(all.has(file), `${file} no longer exists`);
    assert.ok(!covered.has(file), `${file} already runs in CI`);
    assert.ok(reason.trim(), `${file} needs a reason`);
  }
});

test('CI names only existing test files', () => {
  const all = new Set(nodeTestFiles());
  assert.deepEqual([...readCiTestCoverage()].filter((file) => !all.has(file)), []);
});

test('coverage follows nested npm scripts, console groups, and direct commands', () => {
  const commands = workflowCommands([
    'jobs:',
    '  one:',
    '    steps:',
    '      - run: npm run outer',
    '      - name: Direct',
    '        if: always()',
    '        run: node --test scripts/direct-test.mjs',
    '      - run: |',
    '          npm run ignored',
    '      - name: Skipped step',
    '        if: false',
    '        run: npm run skipped',
    '      - name: Condition on the next line',
    '        if:',
    '          false',
    '        run: npm run skipped',
    '  main-only:',
    "    if: github.ref == 'refs/heads/main'",
    '    steps:',
    '      - run: npm run skipped',
    '  condition-last:',
    '    steps:',
    '      - run: npm run skipped',
    '    if: false',
  ].join('\n'));
  assert.deepEqual(commands, ['npm run outer', 'node --test scripts/direct-test.mjs']);

  const files = testFilesRunBy(commands, {
    npmScripts: {
      outer: 'npm run inner && node scripts/run-console-tests.mjs all',
      inner: 'node --test scripts/inner-test.mjs scripts/perf/nested-test.mjs',
    },
    consoleGroups: { session: ['scripts/session-test.mjs'], draft: ['scripts/draft-test.mjs'] },
  });
  assert.deepEqual([...files].sort(), [
    'scripts/direct-test.mjs',
    'scripts/draft-test.mjs',
    'scripts/inner-test.mjs',
    'scripts/perf/nested-test.mjs',
    'scripts/session-test.mjs',
  ]);
  assert.throws(() => testFilesRunBy(['npm run typo'], { npmScripts: {}, consoleGroups: {} }), /Unknown npm script: typo/);
});
