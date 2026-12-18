import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { createInterface } from 'node:readline';
import { existsSync, statSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { setTimeout as wait } from 'node:timers/promises';
import { createConsoleBuildWorkspace } from './console-build-workspace.mjs';

async function waitFor(predicate, timeoutMs = 5000, stepMs = 50) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (await predicate()) return true;
    await wait(stepMs);
  }
  throw new Error('waitFor: predicate never became true');
}

test('watch mode rewrites artifacts atomically on source change', async (t) => {
  const { root, sourceDir, outputDir, dispose } = createConsoleBuildWorkspace();
  const probeFile = join(sourceDir, 'devReloadProbe.js');
  writeFileSync(probeFile, '// @requires (none)\n// probe: 1\n');

  const child = spawn(
    'node',
    ['scripts/build-console-assets.mjs', '--watch'],
    {
      cwd: root,
      stdio: ['ignore', 'pipe', 'pipe'],
      env: { ...process.env, FIXTHIS_BUNDLE_REPRODUCIBLE: '1' },
    },
  );
  let exited = false;
  child.once('exit', () => { exited = true; });
  t.after(() => {
    if (!exited) child.kill('SIGKILL');
    dispose();
  });

  // Count `[watch] rebuilt at ...` log lines so we know exactly when the
  // watcher has finished a rebuild — guards against fs.watch racing with the
  // initial in-flight rebuild.
  let rebuildCount = 0;
  createInterface({ input: child.stdout }).on('line', (line) => {
    if (line.startsWith('[watch] rebuilt at ')) rebuildCount += 1;
  });

  // Wait for the initial build to complete.
  await waitFor(() => rebuildCount >= 1, 10000);
  const metaPath = join(outputDir, 'console-build-meta.json');
  assert.ok(existsSync(metaPath), 'initial rebuild should commit console-build-meta.json');
  const firstMtime = statSync(metaPath).mtimeMs;

  // Touch the probe to trigger a rebuild.
  await wait(100);
  writeFileSync(probeFile, '// @requires (none)\n// probe: 2\n');

  await waitFor(() => rebuildCount >= 2 && statSync(metaPath).mtimeMs > firstMtime, 10000);

  // After stopping the watcher, --check must pass against the produced artifacts.
  child.kill('SIGINT');
  await new Promise((r) => child.once('exit', r));

  const check = spawn(
    'node',
    ['scripts/build-console-assets.mjs', '--check'],
    { cwd: root, stdio: 'inherit', env: { ...process.env, FIXTHIS_BUNDLE_REPRODUCIBLE: '1' } },
  );
  const code = await new Promise((r) => check.once('exit', r));
  assert.equal(code, 0, '--check should pass against watch-mode artifacts');
});
