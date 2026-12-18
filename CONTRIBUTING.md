# Contributing

## Prerequisites

| Tool | Minimum | Notes |
|---|---|---|
| JDK | 21 | Adoptium Temurin recommended. |
| Android SDK + ADB | Compile SDK from `gradle/libs.versions.toml` | Needed for `:app:assembleDebug` and connected smoke. |
| Node.js | 20.0.0 | Floor via `package.json` `engines` and `.npmrc engine-strict=true`. Node 20 reached upstream EOL on 2026-04-30; use Node 22 or 24 locally. CI keeps one Node 20 lane until the floor changes. |
| Chromium | Version matched to `package-lock.json` | `npx playwright install chromium` after `npm ci`. |

Run `npm ci` and `npx playwright install chromium` once before any
`npm run console:*` script.

## Formatting

```bash
./gradlew spotlessApply   # format locally
./gradlew spotlessCheck   # what CI runs
```

Ignore the historical bulk-format commit in blame:

```bash
git config blame.ignoreRevsFile .git-blame-ignore-revs
```

## Required PR checks

Canonical contract for PRs targeting `main`. GitHub does not enforce these
yet. Live context names and enforcement status:
[`docs/contributing/required-checks.md`](docs/contributing/required-checks.md).

`CI` and `CodeQL` run only when started by hand (Actions > Run workflow, or
`gh workflow run ci.yml --ref <branch>` / `gh workflow run codeql.yml --ref <branch>`).
Pull requests and pushes do not start them. Before merging, run
`npm run prepush` locally, or `npm run release:check` for a release, and start
the workflows by hand when you want GitHub-hosted evidence.

| Check | Workflow | Status |
|---|---|---|
| `Gradle verification` | `.github/workflows/ci.yml` (`gradle-verification`) | Required |
| `Console JavaScript` | `.github/workflows/ci.yml` (`console-js`) | Required |
| `Analyze (java-kotlin)` | `.github/workflows/codeql.yml` | Required |
| `Analyze (javascript-typescript)` | `.github/workflows/codeql.yml` | Required |
| Nightly connected tests | `.github/workflows/connected-tests.yml` | Not a PR check. Needs 14 consecutive green runs |
| Compatibility matrix scheduled | `.github/workflows/nightly-compat.yml` | Not a PR check |

## Console Inner Loop

Console JS live-reloads. Kotlin server is pinned in the JAR.

### `scripts/restart-console.sh` — after Kotlin server changes

Kills the running console, frees the bookmarked port (default `9876`), and
starts a new one pointed at source-tree assets.

```bash
bash scripts/restart-console.sh                 # console only
bash scripts/restart-console.sh --with-app      # also reinstall sample APK
bash scripts/restart-console.sh --dry-run
bash scripts/restart-console.sh --port 9876
```

Port override: `FIXTHIS_CONSOLE_PORT` or `--port`. Also frees stray
`screen` sessions named `fixthis-console-*`.

### `scripts/fixthis-console-dev.sh` — JS-only hot reload

Launches `fixthis console` with `--console-assets-dir`, parses `consoleUrl`,
opens the browser.

```bash
scripts/fixthis-console-dev.sh
scripts/fixthis-console-dev.sh io.github.beyondwin.fixthis.sample
```

### Auto-rebundle

```bash
node scripts/build-console-assets.mjs --watch
```

Produces `app.js` (must be ≤ 195,000 B raw / 59,500 B gzip), `app.js.map`,
and `console-build-meta.json`. The console polls that sidecar and reloads
when the bundle hash changes. Reload is gated on `--console-assets-dir`.

Open **History → Settings** to check the server build hash and reconnect
state after restarting the console. For Point layout changes, follow the
[manual checklist](docs/guides/manual-test-checklist.md) and compare the
[console tour](docs/guides/feedback-console-tour.md) with the running app.

### Documentation consistency

After editing `package.json`, README, AGENTS.md, or this file:

```bash
node scripts/check-doc-consistency.mjs
npm run docs:links:test
```

The consistency check validates local files and heading anchors in maintained
Markdown, including new untracked docs. Frozen specs/plans, tagged release
notes, and `CHANGELOG.md` are excluded; their navigation READMEs and
`docs/releases/unreleased.md` remain checked. The regression suite checks the
link validator itself.

After editing README.md, AGENTS.md, CLAUDE.md, MCP.md,
`docs/getting-started/agent-install-snippet.md`, or CLI command/flag surface:

```bash
bash scripts/check-docs-cli-surface.sh
```

### Repository Agent Kit

List task IDs and aliases, then request a route by task or changed paths.
The router prints recommended checks without running them. Use any returned
route ID as a `--task` value. Use `--base origin/main` for a comparison
against main, or omit it to use the upstream.

```bash
npm run agent:route -- --help
npm run agent:route -- --task console --json
npm run agent:route -- --changed --base origin/main
```

After editing root or nested `AGENTS.md`, `.agents/skills`,
`.codex-plugin/skills`, or `scripts/agent-*`, run the following checks.

```bash
npm run agent:route:test
npm run docs:agent-guidance:test
npm run plugin:contract:test
```

The `sample` route builds both APKs on the host. For device execution, see
[connected tests](docs/contributing/connected-tests.md). The `android-toolchain`
route checks catalog and compatibility documentation. Use `release` for
release readiness and publication work.

## Required Local Checks

Local Gradle build cache is on. Configuration cache is still opt-in because
`spotlessCheck` does not reuse it reliably.

Architecture guardrails live in `:fixthis-mcp:test`. Plain-language map:
[`docs/architecture/overview.md`](docs/architecture/overview.md). If a new
dependency direction is needed, record it in `docs/architecture/adr/` first.

### Local Evidence Profiles

```bash
npm run evidence:fast -- --dry-run
npm run evidence:trust
npm run evidence:console
npm run evidence:release
```

Android-connected trust checks report deferred when SDK or a ready emulator
is missing, unless run with `--strict-runtime`.

### Focused Test Loops

```bash
./gradlew :fixthis-mcp:test --tests '*eventlog*' --no-daemon
./gradlew :fixthis-mcp:test --tests '*console*' --no-daemon
./gradlew :fixthis-compose-sidekick:testDebugUnitTest --no-daemon
npm run console:test:fast
npm run console:draft:test
npm run runtime-evidence:smoke:test
./gradlew :fixthis-cli:test :fixthis-mcp:test --no-daemon
```

Named console harnesses:

```bash
npm run console:availability:test
npm run console:pending:test
npm run console:beforeunload:test
npm run console:undo:test
npm run console:activity:test
npm run console:preview:test
npm run console:browser:reliability
npm run console:harness:test
npm run console:fsm:test
npm run console:build:test
npm run console:build:watch:test
npm run console:devReload:test
npm run console:serverBuildChip:test
npm run console:innerloop:test
npm run console:session:test
npm run console:smoke
npm run console:responsive:stress
npm run console:reliability:test
npm run console:harness
npm run console:test:all
```

`scripts/console-tests.json` owns the console test groups, including FSM,
notification, reliability, and tooling tests. `console:test:all` runs every
registered group, deduplicates shared files, and fails if a registered file
is missing. Focused commands such as `console:fsm:test` use the same runner.

`npm run scripts:test` runs the remaining script contracts. CI fails when a
`*-test.mjs` or `*.test.mjs` file is neither reachable from `ci.yml` nor
listed with a reason in `scripts/ci-test-coverage-test.mjs`.

Before pushing routine work:

```bash
npm run prepush
```

That formats Kotlin/Gradle, rebuilds the console bundle, and runs fast push
hygiene. It does not run the full Gradle matrix.

Before a release PR:

```bash
npm run release:check
```

That mirrors required CI gates. `npm run ci:local` is the same full gate.
`npm run ci:local:fast` and `npm run ci:local:changed` are for targeted
debugging. Changed-only selection includes committed, staged, unstaged, and
untracked files. Kotlin, Android, Gradle, Detekt, and EditorConfig inputs
trigger the Gradle gate. Git inspection failures stop verification rather
than silently reducing its scope. Whitespace checks ignore Markdown under
`docs/superpowers/`.

Runtime-evidence changes, before the full release gate:

```bash
./gradlew :fixthis-cli:test :fixthis-mcp:test --no-daemon
npm run runtime-evidence:smoke:test
npm run console:test:fast
npm run handoff:eval:test
./gradlew spotlessCheck detekt --no-daemon
node scripts/check-doc-consistency.mjs
bash scripts/check-docs-cli-surface.sh
npm run release:package:test
```

Install the tracked pre-push hook:

```bash
npm run hooks:install
```

Bypass only for an emergency: `FIXTHIS_SKIP_PRE_PUSH=1 git push`.

Inspect the current command set without running it:

```bash
npm run ci:local -- --list
npm run ci:local:changed -- --list
npm run ci:local:test
```

`scripts/verify-ci-local.sh` defines the local gate. Its regression tests
cover mode selection and run in CI with the documentation and console tests.

If you edited `fixthis-mcp/src/main/console/`, rebundle first:

```bash
FIXTHIS_BUNDLE_REPRODUCIBLE=1 node scripts/build-console-assets.mjs
```

Console harness (nightly Playwright matrix against a fake bridge):

```bash
npm run console:harness
node scripts/console-harness.mjs --matrix network-outage
node scripts/console-harness.mjs --matrix slow-handoff --viewport mobile-390 --headed
```

Env: `FIXTHIS_HARNESS_MATRIX`, `FIXTHIS_HARNESS_VIEWPORTS`,
`FIXTHIS_HARNESS_HEADED`. Failures land under `output/playwright/`.

If you changed Gradle build logic:

```bash
./gradlew help --warning-mode all --no-daemon
```

That should print no Gradle deprecation warnings.

## Connected Device Checks

```bash
npm run android:proof -- --strict
npm run android:proof -- --strict --continue
```

Reports under `build/reports/fixthis-android-proof/`. Do not commit them.

Focused children:

```bash
scripts/fixthis-smoke.sh --package io.github.beyondwin.fixthis.sample
npm run real-copy-prompt:smoke -- --strict
npm run agent-loop:smoke -- --strict
npm run runtime-evidence:smoke -- --strict
npm run external-fixture:matrix -- --strict
```

Release-decision extras:

```bash
npm run release:drift
npm run release:drift:test
npm run external-fixture:matrix:test
npm run release:gate
npm run release:gate:test
```

Host-only:

```bash
scripts/fixthis-smoke.sh --package io.github.beyondwin.fixthis.sample --host-only
```

When connected smoke is skipped, record one of:
`SKIPPED_HOST_ONLY`, `SKIPPED_ADB_NOT_FOUND`, `SKIPPED_NO_DEVICE`,
`SKIPPED_UNAUTHORIZED_DEVICE`, `SKIPPED_OFFLINE_DEVICE`,
`SKIPPED_LOCKED_DEVICE`, `SKIPPED_WIRELESS_ADB_LOST`,
`SKIPPED_MULTIPLE_DEVICES`.

## Performance Measurement

See [`scripts/perf/README.md`](scripts/perf/README.md). Active baseline:
`docs/perf/baseline-2026-05-18-linux.json` (GitHub Ubuntu runner). Local Mac
numbers are informational.

## Local Artifacts

`.fixthis/feedback-sessions/`, `.fixthis/preview-cache/`,
`.fixthis/artifacts/`, `.fixthis/smoke-reports/`, and
`.fixthis/runtime-evidence/` can contain screenshots or redacted-but-still-
sensitive diagnostics. Do not commit them.

## Compatibility Checklist

- Existing persisted sessions still decode.
- MCP JSON field names stay unless the PR explains a migration.
- CLI flags and output shape stay unless the PR explains the break.
- Compose public APIs stay source-compatible unless the PR explains the break.
- New coroutine code does not hold monitor locks around disk or bridge I/O.
