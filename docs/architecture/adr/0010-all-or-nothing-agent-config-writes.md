# ADR-0010: All-Or-Nothing Agent Config Writes

- Status: Accepted
- Date: 2026-12-17 (records a decision in use since the agent setup work of
  May 2026)

## In short

`setup --write` and `install-agent` change every selected agent config or none
of them. They write through `TwoPhaseConfigCommit`, not file by file.

## Context

One command can edit `.claude/settings.json`, `~/.codex/config.toml`, and
`.cursor/mcp.json`. These files belong to the user and hold unrelated settings.
If the second write fails after the first succeeds, an agent sees a half-finished
setup and cannot tell which client works.

## Decision

1. Skip files whose content does not change.
2. Write every new content to a staging file next to its target.
3. Copy every existing target to a rollback file.
4. Move the staging files into place, atomically where the file system allows.
5. If a move fails, restore the targets already moved and report the failure.

`~/.codex/config.toml` is outside the project. `--target all` outside an Android
project skips it unless `--allow-global` is given.

## Consequences

- A new agent target goes through the same commit. It does not write its own
  file.
- A crash between moves can leave staging or rollback files next to the target.
  They hold config content, so do not delete them without looking.
- The Gradle plugin patch is a separate write and is not part of this commit.

## Alternatives Considered

- **Independent atomic writes.** Each file stays valid, but a failure leaves the
  set half configured.
- **Print instructions only.** Safe, but agents then edit the files themselves.
