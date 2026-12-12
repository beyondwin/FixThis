---
name: fixthis-repository-change
description: Use when implementing, diagnosing, reviewing, or verifying source, test, docs, architecture, console, CLI, sidekick, or Gradle-plugin work inside the FixThis source checkout.
---

# FixThis Repository Change

Use for FixThis source checkout work. Do not use for installing FixThis into an external app.

1. Read root AGENTS.md and run its Git/worktree preflight.
2. List task IDs and aliases with `npm run agent:route -- --help`. Select the matching task, for example `npm run agent:route -- --task sample --json` for the sample app.
3. Read applicable nested AGENTS.md files, then start with the returned docs and sources.
4. Preserve unrelated dirty changes and make the smallest compatible change.
5. Write the failing focused test before behavior changes.
6. Run returned focused checks from cheapest to broadest.
7. Rerun `npm run agent:route -- --changed --json` against the final diff. Add `--base origin/main` when targeting main instead of the upstream. Inspect warnings and separate unrelated changes.
8. Run newly applicable focused checks, the returned broad gate, and connected proof when required. Routing alone runs no checks.
9. Report PASS, FAIL, DEFERRED, or SKIPPED with evidence, reason, and residual risk.
10. Recheck branch, upstream, dirty state, and worktrees.

Never modify personal or project Codex configuration in this workflow. Commit, merge, push, publish, resolve feedback, or stop a process only when requested.
