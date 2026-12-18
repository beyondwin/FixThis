# Saved-data compatibility fixtures

`v1.6.0/feedback-sessions/` holds synthetic sessions that the 1.6.0 store wrote
to disk. Treat these files as user data: never edit or regenerate them to make a
test pass. Add a new version folder when the storage format gains a new shape.

| Session | What it covers |
| --- | --- |
| `snapshot-only` | `session.json` without an event log |
| `event-replay` | A snapshot and its full event log |
| `checkpointed` | A compacted snapshot, a checkpoint, and later events |
| `closed` | A closed session |

`v1.6.0/expected/` records what FixThis returns for those sessions: the restored
state, MCP tool output, and console HTTP responses. `SavedSessionCompatibilityTest`
compares them. Two tests first rewind the snapshot in a temporary copy, so the
events have to restore the feedback. To accept an intended, additive change to
the output, run:

```bash
FIXTHIS_RECORD_COMPAT=1 ./gradlew :fixthis-mcp:test --tests '*SavedSessionCompatibilityTest' --rerun-tasks --no-daemon
```

Review the diff field by field. A removed or renamed field breaks existing
sessions or clients and needs a major release.

Browser drafts saved by 1.6.0 are in
`scripts/console-fixture/saved-drafts-v1.6.0.json` and follow the same rule.
