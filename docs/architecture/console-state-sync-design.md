# Console State Sync

Studio receives session and preview updates over server-sent events (SSE)
from `fixthis-mcp`. If the stream drops, polling keeps both the open
annotation and its History row up to date.

## What the browser keeps

| Piece | Source | Drives |
| --- | --- | --- |
| `state.sessionSummaries` | SSE `snapshot` / `sessions-updated`, or fallback `GET /api/sessions` | History rows and activity indicators |
| `state.session` | `GET /api/session` and mutating session routes | Annotation editor, numbered pins, Copy Prompt / Save to MCP |

A save must update both views, including when the panel is in a drawer.

## Current design

`/api/events` streams server state. On connect the server sends a `snapshot`
with the active session, summaries, devices, and connection. Later changes
emit `session-updated`, `sessions-updated`, `devices-updated`,
`connection-updated`, or `preview-ready`.

Session and preview events carry top-level `sessionId`. The browser ignores
them unless they match the active session. `Last-Event-ID` replays from a
256-event ring buffer. `replay-overflow` means do a full refresh.

Fallback polling still fetches `/api/sessions` and `/api/session` in
lockstep while the event stream is down. Healthy EventSource sessions do not
rely on automatic preview or session polling.

SSE and polling use the same functions to apply sessions and previews.

## Rules

- The initial `snapshot` is authoritative.
- Do not apply another session’s preview or item events.
- Keep fallback polling until local evidence shows it is unused.
- Browser DTO changes must match route tests and
  [console contract](../reference/feedback-console-contract.md).
