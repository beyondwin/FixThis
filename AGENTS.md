# FixThis repository guide for agents

FixThis supports debug builds of Jetpack Compose apps. The Android sidekick
shows connection status and serves a local socket. Desktop `fixthis-mcp` owns
HTTP, MCP, the browser console, sessions, and the feedback queue. Users select
and annotate UI in the console. See the [sample walkthrough](README.md#quick-start-sample-app-to-agent-handoff).

## Start

1. Identify the requested outcome. Keep explanations, diagnosis, and reviews
   read-only unless the user also requests changes. Complete authorized work
   without repeated approval. Ask only when a missing decision affects scope
   or correctness. User instructions take precedence over skill guidelines.
   If a skill blocks work, explain which rule applies.
2. Before editing, run `git status --short --branch`,
   `git log -5 --oneline --decorate`, and `git worktree list --porcelain`.
   Check who owns existing work and preserve unrelated changes.
3. Read the [docs index](docs/index.md) and [project map](docs/guides/project-map.md).
   Follow the nested `AGENTS.md` in each affected subtree
   ([core](fixthis-compose-core/AGENTS.md), [sidekick](fixthis-compose-sidekick/AGENTS.md),
   [MCP and console](fixthis-mcp/AGENTS.md), [scripts](scripts/AGENTS.md)).
4. List tasks and aliases with `npm run agent:route -- --help`. Run
   `npm run agent:route -- --task agent-guidance --json` for this file.
   Substitute the matching task for other work, such as `sample` for the
   demo app, `console` for the browser, or `release-docs` for release notes.
5. Start with the returned `docs` and `sources`. Check current code first,
   [reference contracts](docs/index.md#reference-contracts) for public behavior,
   and [ADRs](docs/architecture/adr/README.md) for architectural decisions.
   Do not commit plans or specs: move decisions to ADRs and behavior to
   reference. Keep tagged release notes frozen and record new release notes in [unreleased.md](docs/releases/unreleased.md).

## Change

- Make the smallest compatible change. For behavior changes, reproduce the
  problem with a failing focused test first.
- Keep `:fixthis-compose-core` pure Kotlin. Keep Android UI, sidekick, Gradle
  plugin, CLI, MCP, browser DTOs, and `.fixthis/` paths outside it.
- Keep the runtime debug-only. Views, Flutter, and remote services are outside
  V1. Update both ends of the bridge and the [protocol](docs/reference/bridge-protocol.md)
  together when changing the wire format.
- Preserve [persisted JSON fields](docs/reference/output-schema.md) and backward
  decoding. Keep Copy Prompt and Save to MCP aligned. Runtime evidence is
  optional, local, bounded, and redacted. Never include raw captures in handoffs.
- Use canonical generators. After editing `fixthis-mcp/src/main/console/`, run
  `FIXTHIS_BUNDLE_REPRODUCIBLE=1 node scripts/build-console-assets.mjs`,
  then `node scripts/build-console-assets.mjs --check`.
  Never hand-edit generated bundles or build outputs.
- Keep `.fixthis/`, screenshots, reports, fixture workspaces, and personal agent
  state out of commits. Leave `~/.codex` and project `.codex` untouched.

### Feedback queue

For **Save to MCP**, list and read the requested items, then claim each
`itemId` before editing. Verify the change and resolve only when requested.
**Copy Prompt** works without a queue. In either flow, check the screenshot,
target confidence, and source candidates against the code before picking an
edit site. See [agent workflow](docs/guides/agents.md) and
[MCP tool signatures](docs/reference/mcp-tools.md#agent-claimresolve-protocol).

## Verify

1. Run the route's `focusedChecks` from cheapest to broadest. Follow the
   [contributor checks](CONTRIBUTING.md#documentation-consistency) for docs.
   For this file, also run `node scripts/check-doc-consistency.mjs`,
   `npm run docs:links:test`, and `bash scripts/check-docs-cli-surface.sh`.
2. Rerun `npm run agent:route -- --changed --json` on the final diff. Use
   `--base origin/main` when comparing against main instead of the upstream.
   This includes committed changes since the base, staged and unstaged edits,
   and untracked files. Separate pre-existing work from this task. Inspect
   unmatched paths manually using the project map.
3. The router only recommends checks. Run any newly applicable focused checks
   and the returned `broadGate`. For unmatched paths run `npm run ci:local:changed`.
   Use [CONTRIBUTING.md](CONTRIBUTING.md#required-local-checks) for push and
   release checks. `npm run prepush` formats files and rebuilds the bundle.
4. When `connectedProof.required` is true, run `npm run android:proof -- --strict`
   once for the final diff. Check `build/reports/fixthis-android-proof/` and
   report any [device blocker](CONTRIBUTING.md#connected-device-checks).
5. Use fresh results for the final diff. After checks pass, repeat or expand
   only for new changes, failures, or unresolved concerns.

## Finish

- Review the final diff, including staged and new files. Run `git diff --check`
  and `git diff --cached --check`. Recheck branch, upstream, status, and worktrees.
- Report exact commands, results, report paths, and local versus remote Git state.
  Mark each check PASS, FAIL, DEFERRED, or SKIPPED. Explain the reason and
  residual risk for deferred or skipped checks.
- Commit, merge, push, tag, publish, resolve feedback, or stop processes only
  when requested.
