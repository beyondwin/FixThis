import { cpSync, mkdtempSync, realpathSync, rmSync, symlinkSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = resolve(fileURLToPath(new URL('..', import.meta.url)));

/**
 * Copies the console builder, its sources, and its committed output to a
 * temporary folder. The builder resolves every path from its own location, so
 * tests can build and watch there without touching tracked files.
 */
export function createConsoleBuildWorkspace() {
  // The builder compares import.meta.url with argv, so symlinks must be resolved.
  const root = realpathSync(mkdtempSync(join(tmpdir(), 'fixthis-console-build-')));
  for (const path of [
    'package.json',
    'scripts/build-console-assets.mjs',
    'fixthis-mcp/src/main/console',
    'fixthis-mcp/src/main/resources/console',
  ]) {
    cpSync(join(repoRoot, path), join(root, path), { recursive: true });
  }
  symlinkSync(realpathSync(join(repoRoot, 'node_modules')), join(root, 'node_modules'), 'dir');
  return {
    root,
    script: join(root, 'scripts/build-console-assets.mjs'),
    sourceDir: join(root, 'fixthis-mcp/src/main/console'),
    outputDir: join(root, 'fixthis-mcp/src/main/resources/console'),
    dispose: () => rmSync(root, { recursive: true, force: true }),
  };
}
