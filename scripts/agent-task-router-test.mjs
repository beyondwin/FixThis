import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import test from "node:test";
import {
  buildAgentRouteReport,
  collectChangedFiles,
  collectRepositoryState,
  parseArgs,
  renderAgentRouteMarkdown,
} from "./agent-task-router.mjs";
import {
  CONNECTED_PROOF_COMMAND,
  ROUTES,
  SAFE_FALLBACK_COMMAND,
  selectRoutes,
} from "./agent-route-registry.mjs";

// A Git hook exports these in a linked worktree. Without this, the temporary
// repositories below would write to the repository that started the hook.
for (const name of ["GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_COMMON_DIR"]) delete process.env[name];

const state = {
  branch: "main",
  upstream: "origin/main",
  dirty: false,
  worktreeCount: 1,
};

test("every reported route id and alias selects that route by itself", () => {
  for (const route of ROUTES) {
    for (const task of new Set([route.id, ...route.tasks])) {
      const report = buildAgentRouteReport({ task, repositoryState: state });
      assert.deepEqual(report.routes.map(({ id }) => id), [route.id], task);
    }
  }
});

test("help lists the registry without needing a Git checkout", () => {
  const result = spawnSync(
    process.execPath,
    [path.resolve("scripts/agent-task-router.mjs"), "--help"],
    { encoding: "utf8", cwd: tmpdir() },
  );
  assert.equal(result.status, 0, result.stderr);
  for (const option of ["--task", "--changed", "--base", "--json"]) {
    assert.ok(result.stdout.includes(option), option);
  }
  for (const { id, tasks } of ROUTES) {
    assert.ok(result.stdout.includes(id), id);
    for (const alias of tasks) assert.ok(result.stdout.includes(alias), alias);
  }
});

test("sample changes build the app and instrumented tests without claiming device proof", () => {
  const report = buildAgentRouteReport({
    changedFiles: ["sample/src/main/res/font/sample.ttf", "sample/src/androidTest/Smoke.kt"],
    repositoryState: state,
  });
  assert.deepEqual(report.routes.map(({ id }) => id), ["sample"]);
  assert.deepEqual(report.focusedChecks, [
    "./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon",
  ]);
  assert.equal(report.connectedProof.required, false);
  assert.deepEqual(report.warnings, []);
});

test("console tooling and registered tests route even without a console filename prefix", () => {
  const report = buildAgentRouteReport({
    changedFiles: ["scripts/build-console-assets.mjs", "scripts/undoKeymatch-test.mjs"],
    repositoryState: state,
  });
  assert.deepEqual(report.routes.map(({ id }) => id), ["console"]);
  assert.deepEqual(report.warnings, []);
  assert.ok(report.focusedChecks.includes("node scripts/build-console-assets.mjs --check"));
});

test("Android toolchain files select compatibility checks without release actions", () => {
  for (const file of [
    "settings.gradle.kts",
    "gradle/libs.versions.toml",
    ".github/workflows/nightly-compat.yml",
    "scripts/android-compatibility-docs-test.mjs",
    "docs/reference/compatibility.md",
  ]) {
    const report = buildAgentRouteReport({ changedFiles: [file], repositoryState: state });
    assert.deepEqual(report.warnings, [], file);
    assert.ok(report.focusedChecks.includes("npm run release:compat:test"), file);
    assert.equal(report.broadGate, SAFE_FALLBACK_COMMAND, file);
    assert.equal(report.connectedProof.required, false, file);
  }
});

test("MCP instructions and the CLI surface checker select documentation checks", () => {
  for (const file of [
    "MCP.md",
    "scripts/check-docs-cli-surface.sh",
    "AGENTS.md",
    "README.md",
    "CLAUDE.md",
    "docs/getting-started/agent-install-snippet.md",
  ]) {
    const report = buildAgentRouteReport({ changedFiles: [file], repositoryState: state });
    assert.deepEqual(report.warnings, [], file);
    assert.ok(report.focusedChecks.includes("bash scripts/check-docs-cli-surface.sh"), file);
  }
});

test("task and paths select ordered deduplicated routes", () => {
  const routes = selectRoutes({
    task: "console",
    changedFiles: [
      "fixthis-mcp/src/main/console/app.js",
      "fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/session/FeedbackSessionService.kt",
      "fixthis-mcp/src/main/console/app.js",
    ],
  });
  assert.deepEqual(routes.map((route) => route.id), ["mcp-session", "console"]);
});

test("unknown paths return safe fallback and warning", () => {
  const report = buildAgentRouteReport({
    changedFiles: ["future-module/src/new.txt"],
    repositoryState: { ...state, dirty: true, worktreeCount: 2 },
  });
  assert.deepEqual(report.routes, []);
  assert.deepEqual(report.focusedChecks, []);
  assert.equal(report.broadGate, SAFE_FALLBACK_COMMAND);
  assert.match(report.warnings[0], /No route matched future-module/);
});

test("Git preflight warnings force the safe fallback", () => {
  const report = buildAgentRouteReport({
    changedFiles: [],
    repositoryState: state,
    preflightWarnings: ["Git diff is unavailable."],
  });
  assert.equal(report.broadGate, SAFE_FALLBACK_COMMAND);
  assert.deepEqual(report.warnings, ["Git diff is unavailable."]);
});

test("Git preflight warnings override the release gate", () => {
  const report = buildAgentRouteReport({
    task: "release",
    changedFiles: [],
    repositoryState: state,
    preflightWarnings: ["Git diff is unavailable."],
  });
  assert.equal(report.broadGate, SAFE_FALLBACK_COMMAND);
});

test("android and release require canonical connected proof", () => {
  for (const task of ["android-runtime", "release"]) {
    const report = buildAgentRouteReport({
      task,
      changedFiles: [],
      repositoryState: state,
    });
    assert.equal(report.connectedProof.required, true);
    assert.equal(report.connectedProof.command, CONNECTED_PROOF_COMMAND);
    assert.match(report.connectedProof.reason, new RegExp(task === "release" ? "release" : "android-runtime"));
  }
});

test("runtime evidence task and implementation paths select strict connected proof", () => {
  const explicit = buildAgentRouteReport({
    task: "runtime-evidence",
    changedFiles: [],
    repositoryState: state,
  });
  assert.deepEqual(explicit.routes.map((route) => route.id), ["runtime-evidence"]);
  assert.deepEqual(explicit.focusedChecks, [
    "npm run runtime-evidence:smoke:test",
    "npm run runtime-evidence:smoke -- --strict",
  ]);
  assert.equal(explicit.connectedProof.required, true);
  assert.equal(explicit.connectedProof.command, CONNECTED_PROOF_COMMAND);
  assert.equal(
    explicit.focusedChecks.filter((command) => command === CONNECTED_PROOF_COMMAND).length,
    0,
    "connected proof must run only through the dedicated connectedProof phase",
  );

  for (const file of [
    "fixthis-cli/src/main/kotlin/io/github/beyondwin/fixthis/cli/runtime/AndroidRuntimeEvidenceCollector.kt",
    "fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/session/runtime/RuntimeEvidenceCaptureCoordinator.kt",
    "fixthis-mcp/src/main/console/runtimeEvidence.js",
  ]) {
    const report = buildAgentRouteReport({
      changedFiles: [file],
      repositoryState: state,
    });
    assert.ok(report.routes.some((route) => route.id === "runtime-evidence"), file);
    assert.equal(report.connectedProof.required, true, file);
  }

  const releaseDocs = buildAgentRouteReport({
    task: "release-docs",
    changedFiles: [],
    repositoryState: state,
  });
  assert.equal(releaseDocs.connectedProof.required, false);
});

test("unknown explicit task fails instead of returning an empty successful report", () => {
  assert.throws(
    () => buildAgentRouteReport({
      task: "future-task",
      changedFiles: [],
      repositoryState: state,
    }),
    /Unknown task "future-task".*npm run agent:route -- --task/i,
  );
  const cli = spawnSync(
    process.execPath,
    ["scripts/agent-task-router.mjs", "--task", "future-task", "--json"],
    { encoding: "utf8" },
  );
  assert.equal(cli.status, 2);
  assert.equal(cli.stdout, "");
  assert.match(cli.stderr, /Unknown task "future-task"/);
});

test("parseArgs accepts task base changed and json", () => {
  assert.deepEqual(
    parseArgs(["--task", "console", "--base", "origin/main", "--changed", "--json"]),
    { task: "console", base: "origin/main", changed: true, json: true },
  );
  assert.throws(() => parseArgs(["--task"]), /--task requires a value/);
  assert.throws(() => parseArgs(["--unknown"]), /Unknown argument: --unknown/);
});

test("repository state preserves missing upstream and worktree count", () => {
  const outputs = new Map([
    ["branch --show-current", { status: 0, stdout: "topic\n", stderr: "" }],
    ["rev-parse --abbrev-ref --symbolic-full-name @{upstream}", { status: 128, stdout: "", stderr: "no upstream" }],
    ["status --porcelain", { status: 0, stdout: " M AGENTS.md\n", stderr: "" }],
    ["worktree list --porcelain", { status: 0, stdout: "worktree /repo\nHEAD a\n\nworktree /tmp/other\nHEAD b\n", stderr: "" }],
  ]);
  const snapshot = collectRepositoryState({
    runGit: (args) => outputs.get(args.join(" ")),
  });
  assert.deepEqual(snapshot, {
    repositoryState: {
      branch: "topic",
      upstream: null,
      dirty: true,
      worktreeCount: 2,
    },
    warnings: ["Git upstream is unavailable; explicit --base is recommended."],
  });
});

test("changed files union committed staged and working paths", () => {
  const outputs = new Map([
    ["merge-base HEAD origin/main", { status: 0, stdout: "base-sha\n", stderr: "" }],
    ["diff --no-renames --name-only -z base-sha..HEAD", { status: 0, stdout: "AGENTS.md\0", stderr: "" }],
    ["diff --no-renames --name-only -z --cached", { status: 0, stdout: "scripts/agent-task-router.mjs\0", stderr: "" }],
    ["diff --no-renames --name-only -z", { status: 0, stdout: "AGENTS.md\0", stderr: "" }],
    ["ls-files --others --exclude-standard -z", { status: 0, stdout: "", stderr: "" }],
  ]);
  const actual = collectChangedFiles({
    base: "origin/main",
    runGit: (args) => outputs.get(args.join(" ")),
  });
  assert.deepEqual(actual, {
    changedFiles: ["AGENTS.md", "scripts/agent-task-router.mjs"],
    warnings: [],
  });
});

test("missing parent revision returns a preflight warning", () => {
  const outputs = new Map([
    ["rev-parse --verify HEAD^", { status: 128, stdout: "", stderr: "no parent" }],
    ["diff --no-renames --name-only -z HEAD..HEAD", { status: 0, stdout: "", stderr: "" }],
    ["diff --no-renames --name-only -z --cached", { status: 0, stdout: "", stderr: "" }],
    ["diff --no-renames --name-only -z", { status: 0, stdout: "", stderr: "" }],
    ["ls-files --others --exclude-standard -z", { status: 0, stdout: "", stderr: "" }],
  ]);
  const changes = collectChangedFiles({
    runGit: (args) => outputs.get(args.join(" ")),
  });
  const report = buildAgentRouteReport({
    task: "release",
    changedFiles: changes.changedFiles,
    repositoryState: state,
    preflightWarnings: changes.warnings,
  });
  assert.deepEqual(changes.warnings, [
    "Git parent revision is unavailable; using HEAD as the change base.",
  ]);
  assert.equal(report.broadGate, SAFE_FALLBACK_COMMAND);
});

test("markdown exposes explicit completion evidence states", () => {
  const report = buildAgentRouteReport({
    task: "docs",
    changedFiles: ["README.md"],
    repositoryState: state,
  });
  const markdown = renderAgentRouteMarkdown(report);
  assert.match(markdown, /PASS .* FAIL .* DEFERRED .* SKIPPED/);
  assert.match(markdown, /Residual risk/);
  assert.match(markdown, /NOT RUN|SKIPPED/);
  assert.doesNotMatch(markdown, /node:test reports \d+ pass/);
  assert.doesNotMatch(markdown, /\| npm run agent:route:test \| PASS \|/);
  assert.doesNotMatch(markdown, /\|\s*PASS\s*\|/);
});

test("agent kit integration surfaces use the narrow guidance route", () => {
  for (const file of [
    "scripts/verify-ci-local.sh",
    "scripts/verify-ci-local-test.mjs",
    "scripts/git-changed-files.mjs",
    "scripts/fixthis-plugin-contract-test.mjs",
    ".github/workflows/ci.yml",
    "package.json",
    "package-lock.json",
  ]) {
    assert.deepEqual(
      selectRoutes({ changedFiles: [file] }).map((route) => route.id),
      ["agent-guidance"],
      file,
    );
  }
});

test("real Git inventory routes untracked, staged and moved Android files with non-ASCII paths", (t) => {
  const cwd = mkdtempSync(path.join(tmpdir(), "fixthis-routes-"));
  t.after(() => rmSync(cwd, { recursive: true, force: true }));
  const git = (...args) => {
    const result = spawnSync("git", args, { cwd, encoding: "utf8" });
    assert.equal(result.status, 0, result.stderr);
    return result;
  };
  git("init", "-q");
  writeFileSync(path.join(cwd, ".gitignore"), "build/\n");
  git("add", ".gitignore");
  git("-c", "user.name=Test", "-c", "user.email=test@example.invalid", "commit", "-qm", "Initial");
  const file = "fixthis-compose-sidekick/src/main/새 파일.kt";
  mkdirSync(path.dirname(path.join(cwd, file)), { recursive: true });
  writeFileSync(path.join(cwd, file), "// New source\n");
  mkdirSync(path.join(cwd, "build"));
  writeFileSync(path.join(cwd, "build/ignored.kt"), "// Generated\n");
  const changes = collectChangedFiles({ cwd, base: "HEAD" });
  assert.deepEqual(changes, { changedFiles: [file], warnings: [] });
  assert.equal(buildAgentRouteReport({ ...changes, repositoryState: state }).connectedProof.required, true);
  git("add", file);
  assert.deepEqual(collectChangedFiles({ cwd, base: "HEAD" }), changes);
  git("-c", "user.name=Test", "-c", "user.email=test@example.invalid", "commit", "-qm", "Add source");
  mkdirSync(path.join(cwd, "archive"));
  const moved = "archive/새 파일.kt";
  git("mv", file, moved);
  for (const base of ["HEAD", "HEAD^"]) {
    if (base === "HEAD^") git("-c", "user.name=Test", "-c", "user.email=test@example.invalid", "commit", "-qm", "Move source");
    const movedChanges = collectChangedFiles({ cwd, base });
    assert.deepEqual(new Set(movedChanges.changedFiles), new Set([file, moved]));
    assert.equal(buildAgentRouteReport({ ...movedChanges, repositoryState: state }).connectedProof.required, true);
  }
});

test("invalid Git base fails the shared CLI instead of printing an empty change list", () => {
  const result = spawnSync(process.execPath, ["scripts/git-changed-files.mjs", "--base", "refs/heads/missing-base-for-test"], { encoding: "utf8" });
  assert.notEqual(result.status, 0);
  assert.match(result.stderr, /Unable to resolve|Git command failed/);
});
