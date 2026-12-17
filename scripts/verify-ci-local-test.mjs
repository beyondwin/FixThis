import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { chmodSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import test from "node:test";

const repoRoot = path.resolve(import.meta.dirname, "..");
const script = path.join(repoRoot, "scripts/verify-ci-local.sh");
const parentExists = spawnSync("git", ["rev-parse", "--verify", "HEAD^"], { cwd: repoRoot }).status === 0;

function runVerify(args, env = {}) {
  return spawnSync("bash", [script, ...args], {
    cwd: repoRoot,
    encoding: "utf8",
    env: { ...process.env, ...env },
  });
}

function commandLines(output) {
  return output
    .split("\n")
    .filter((line) => line.startsWith("RUN "))
    .map((line) => line.replace(/^RUN /, ""));
}

test("pre-push hook hides the pushing repository from commands it runs", (t) => {
  const stubs = mkdtempSync(path.join(tmpdir(), "fixthis-pre-push-"));
  t.after(() => rmSync(stubs, { recursive: true, force: true }));
  const npm = path.join(stubs, "npm");
  writeFileSync(npm, "#!/usr/bin/env bash\nenv | grep '^GIT_' || true\n");
  chmodSync(npm, 0o755);

  // Git exports these to hooks when the push starts from a linked worktree.
  const result = spawnSync("bash", [path.join(repoRoot, ".githooks/pre-push")], {
    encoding: "utf8",
    env: {
      ...process.env,
      PATH: `${stubs}${path.delimiter}${process.env.PATH}`,
      FIXTHIS_SKIP_PRE_PUSH: "",
      GIT_DIR: path.join(stubs, "repository"),
      GIT_WORK_TREE: stubs,
      GIT_INDEX_FILE: path.join(stubs, "index"),
    },
  });

  assert.equal(result.status, 0, result.stderr);
  assert.doesNotMatch(result.stdout, /^GIT_(DIR|WORK_TREE|INDEX_FILE)=/m);
});

test("--fast lists the quick CI mirror without Gradle", () => {
  const result = runVerify(["--fast", "--list"], {
    FIXTHIS_VERIFY_BASE: "HEAD",
    FIXTHIS_VERIFY_CHANGED_FILES: "README.md\n",
  });

  assert.equal(result.status, 0, result.stderr || result.stdout);
  const commands = commandLines(result.stdout);
  assert.deepEqual(commands, [
    "node scripts/check-doc-consistency.mjs",
    "npm run docs:links:test",
    "npm run ci:local:test",
    "npm run agent:route:test",
    "npm run docs:agent-guidance:test",
    "npm run plugin:contract:test",
    "node scripts/check-release-readiness.mjs",
    "npm run release:compat:test",
    "npm run release:version:check",
    "npm run docs:agent-bootstrap:test",
    "npm run evidence:test",
    "npm run first-run:smoke:test",
    "npm run detekt:baseline:check",
    "npm run checks:observation:test",
    "node scripts/build-console-assets.mjs --check",
    "bash scripts/check-surface-zindex.sh",
    "node --check fixthis-mcp/src/main/resources/console/app.js",
    "npm run console:test:all",
    "npm run scripts:test",
    "node --test scripts/fixthis-smoke-test.mjs",
    "npm run release:package:test",
    "npm run perf:test",
    "node scripts/check-whitespace.mjs diff --check HEAD..HEAD",
    "node scripts/check-whitespace.mjs diff --check",
  ]);
});

test("--prepush lists only formatting-adjacent and fast hygiene checks", () => {
  const result = runVerify(["--prepush", "--list"], {
    FIXTHIS_VERIFY_BASE: "HEAD",
    FIXTHIS_VERIFY_CHANGED_FILES: "README.md\n",
  });

  assert.equal(result.status, 0, result.stderr || result.stdout);
  const commands = commandLines(result.stdout);
  assert.deepEqual(commands, [
    "node scripts/check-doc-consistency.mjs",
    "npm run docs:links:test",
    "npm run agent:route:test",
    "npm run docs:agent-guidance:test",
    "npm run plugin:contract:test",
    "npm run detekt:baseline:check",
    "node scripts/build-console-assets.mjs --check",
    "bash scripts/check-surface-zindex.sh",
    "node --check fixthis-mcp/src/main/resources/console/app.js",
    "npm run console:test:fast",
    parentExists
      ? "node scripts/check-whitespace.mjs diff --check HEAD^..HEAD"
      : "node scripts/check-whitespace.mjs diff-tree --check --root -r HEAD",
    "node scripts/check-whitespace.mjs diff --cached --check",
    "node scripts/check-whitespace.mjs diff --check",
  ]);
});

test("every local mode includes agent semantic contracts", () => {
  for (const mode of ["--prepush", "--fast", "--changed-only", "--full"]) {
    const result = runVerify([mode, "--list"], {
      FIXTHIS_VERIFY_BASE: "HEAD",
      FIXTHIS_VERIFY_CHANGED_FILES: "AGENTS.md\n",
    });
    assert.equal(result.status, 0, result.stderr || result.stdout);
    const commands = commandLines(result.stdout);
    assert.ok(commands.includes("npm run agent:route:test"));
    assert.ok(commands.includes("npm run docs:agent-guidance:test"));
    assert.ok(commands.includes("npm run plugin:contract:test"));
  }
});

test("--prepush does not add Gradle checks even for Kotlin or Gradle changes", () => {
  const result = runVerify(["--prepush", "--list"], {
    FIXTHIS_VERIFY_BASE: "HEAD",
    FIXTHIS_VERIFY_CHANGED_FILES: "fixthis-mcp/src/main/kotlin/io/beyondwin/Foo.kt\n",
  });

  assert.equal(result.status, 0, result.stderr || result.stdout);
  assert.doesNotMatch(result.stdout, /RUN \.\/gradlew /);
  assert.doesNotMatch(result.stdout, /:fixthis-compose-core:test/);
});

test("--full lists quick checks plus the Gradle CI command", () => {
  const result = runVerify(["--full", "--list"], {
    FIXTHIS_VERIFY_BASE: "HEAD",
    FIXTHIS_VERIFY_CHANGED_FILES: "README.md\n",
  });

  assert.equal(result.status, 0, result.stderr || result.stdout);
  assert.match(
    result.stdout,
    /RUN \.\/gradlew spotlessCheck detekt :fixthis-compose-core:apiCheck :fixthis-compose-core:test :fixthis-cli:test :fixthis-mcp:test :fixthis-compose-sidekick:testDebugUnitTest :fixthis-gradle-plugin:test :app:assembleDebug :fixthis-cli:installDist :fixthis-mcp:installDist --no-daemon/,
  );
});

test("--changed-only skips Gradle for docs-only changes", () => {
  const result = runVerify(["--changed-only", "--list"], {
    FIXTHIS_VERIFY_BASE: "HEAD",
    FIXTHIS_VERIFY_CHANGED_FILES: "docs/contributing/release-readiness.md\n",
  });

  assert.equal(result.status, 0, result.stderr || result.stdout);
  assert.doesNotMatch(result.stdout, /RUN \.\/gradlew /);
});

test("--changed-only includes Gradle for Kotlin or Gradle changes", () => {
  const result = runVerify(["--changed-only", "--list"], {
    FIXTHIS_VERIFY_BASE: "HEAD",
    FIXTHIS_VERIFY_CHANGED_FILES: "fixthis-mcp/src/main/kotlin/io/beyondwin/Foo.kt\n",
  });

  assert.equal(result.status, 0, result.stderr || result.stdout);
  assert.match(result.stdout, /RUN \.\/gradlew /);
});

test("--changed-only includes Gradle for static analysis and formatting inputs", () => {
  for (const file of ["config/detekt/detekt.yml", "config/detekt/baseline-fixthis-cli.xml", ".editorconfig", "gradlew.bat"]) {
    const result = runVerify(["--changed-only", "--list"], {
      FIXTHIS_VERIFY_BASE: "HEAD",
      FIXTHIS_VERIFY_CHANGED_FILES: file + "\n",
    });
    assert.equal(result.status, 0, result.stderr || result.stdout);
    assert.match(result.stdout, /RUN \.\/gradlew /, file + " must trigger Gradle");
  }
});

test("invalid Git base fails instead of silently selecting a smaller gate", () => {
  const result = runVerify(["--changed-only", "--list", "--base", "refs/heads/fixthis-missing-base"], {
    FIXTHIS_VERIFY_CHANGED_FILES: "",
  });
  assert.notEqual(result.status, 0);
  assert.match(result.stderr, /Git command failed|Unable to resolve merge-base/);
  assert.doesNotMatch(result.stdout, /^RUN /m);
});

test("unknown flags fail with usage", () => {
  const result = runVerify(["--not-a-mode"]);

  assert.equal(result.status, 2);
  assert.match(result.stderr, /unknown flag: --not-a-mode/);
  assert.match(result.stderr, /Usage: scripts\/verify-ci-local\.sh/);
});
