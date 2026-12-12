# FixThis Privacy

## Local-First Behavior

FixThis runs on your development machine and in the debug app. The desktop
MCP process serves Studio on loopback and connects to the app over ADB.
The Android sidekick requires no network permission. It displays the
console connection status and supplies screen information to the desktop.

| Action | Where the data goes |
| --- | --- |
| Preview a screen | Temporary local preview cache. Live frames stay out of saved session history. |
| Type a note | Browser storage for draft recovery. |
| Copy Prompt | Written notes and their evidence go to the local session. Markdown goes to the clipboard. |
| Save to MCP | A local batch becomes available to the configured client. Auto can attach diagnostics. |

FixThis does not upload your work or call an external AI service. Review
what you paste or make available to a client. The client may send context
to its own provider.

Session files under `.fixthis/feedback-sessions/` include screenshots, source
hints, comments, target evidence, batches and an event log for recovery.
New sessions default to **Auto** diagnostics. Older sessions without a policy
use **Manual**. Change **Settings → Runtime diagnostics policy** for the
current session. Auto skips collection when a batch spans screens so
current diagnostics cannot be attached to unrelated screens.
**Copy Prompt** and **Review** never start collection.

Keep console URLs private. The local server embeds a per-server token in
the page. Mutating `/api/*` requests require `X-FixThis-Console-Token` and
reject non-local origins. Read-only pages and GET APIs remain available
on localhost without that token.

Unsaved pending annotations are mirrored in browser `localStorage` as
DraftWorkspace envelopes under
`fixthis.workspace.<sessionId>.<workspaceId>`, with a per-session index at
`fixthis.workspace.index.<sessionId>`. The mirror may contain comments, target
bounds, frozen screen metadata, the preview id, a local screenshot URL, a
frozen timestamp, lifecycle/revision state, and undo/redo history. Studio ignores
pre-v0.4 `fixthis.pending.<sessionId>` mirrors. Browser draft mirrors
stay local until you recover, recapture, discard, or persist the batch.
Deleting a feedback session clears that session's browser-local DraftWorkspace
entries and per-session workspace index.

## Debug Scope

FixThis is for debug builds only. The sidekick checks that the app is debuggable before starting the bridge. Do not document or ship it as a production feedback feature.

FixThis does not use AccessibilityService and does not inspect other apps.

## Redaction Defaults

Editable text and password fields are redacted from semantics-derived data by default. Semantic metadata such as bounds, role, actions, labels, test tags, and nearby non-sensitive text may still be exported.

Target reliability warnings do not reveal redacted text. When sensitive text
reduces available evidence, FixThis reports `SENSITIVE_TEXT_REDACTED` rather
than the original value.

Redaction applies to structured semantics data. It does not guarantee that pixels in screenshots are redacted.

Runtime collector output has a separate redaction boundary. Authorization and
cookie headers, FixThis tokens, common secret/key/token assignments and query
parameters, JSON secret values, and JWT-like tokens are replaced before
artifact files are committed. The internal redactor validates optional
injected patterns, but console and MCP callers cannot supply patterns. A redacted,
240-character maximum summary is persisted in session JSON. Redaction is
best-effort: application-specific sensitive values that do not match these
rules can remain in local artifacts, so every logcat attachment carries
`sensitive_logs_possible` and should be reviewed before sharing.

## Screenshot Limitations

Set `fixthis.includeScreenshots.set(false)` and rebuild and reinstall the
debug app with a sidekick that supports the opt-out marker. Older
sidekicks ignore the setting and may still capture images. New snapshots retain semantics and omit
the image. Existing artifacts remain on disk. The `redactEditableText`
setting records build metadata only. Even when false, the sidekick keeps
editable values and passwords redacted.

Screenshots are captured from the app window. They may include names, email addresses, account data, messages, payment details, or other sensitive information visible on screen.

FixThis hides its own overlay hosts during capture when possible, but it does not perform automatic PII redaction on screenshot pixels. Review artifacts before sharing them outside the local development workflow.

Review screenshots before sharing exported Markdown or JSON, because those exports can reference local screenshot artifacts and include visible screen context.

## Cache Storage

Screenshots are stored in the debug app cache:

```text
context.cacheDir/fixthis/<yyyy-MM-dd>/
```

CLI/MCP flows may copy screenshot artifacts into the project:

```text
.fixthis/feedback-sessions/<session-id>/
.fixthis/feedback-sessions/<session-id>/events/
.fixthis/preview-cache/<session-id>/
.fixthis/runtime-evidence/<session-id>/<capture-id>/
```

These files are local artifacts and are ignored by git. Treat them like screenshots from a debug device and delete them when no longer needed.
Runtime-evidence directories are created or tightened to owner-only access
(`0700`) and their artifacts, manifests, and quota locks to `0600` on POSIX
filesystems. Other filesystems use the platform's owner-only file controls and
fail closed when those controls cannot be applied.

Automatically collected runtime evidence is bounded to 512 KiB for logcat,
128 KiB each for memory and frame summaries, 2 MiB per committed bundle, and
250 MiB for the project runtime-evidence root. Compact handoff renders at most
three bounded summaries per item. Raw collector bodies are not embedded in
feedback-session JSON, MCP tool responses, or Markdown handoffs; those
surfaces contain only status, warning, correlation, bounded summary, and local
artifact-path metadata.

Use `fixthis clean --project-dir <path>` to remove only
`.fixthis/feedback-sessions/`, `.fixthis/preview-cache/`,
`.fixthis/artifacts/`, and `.fixthis/smoke-reports/`. The command does not
remove `.fixthis/project.json` or unknown `.fixthis` files and directories.
Add `--dry-run` to inspect what would be removed, or `--older-than-days <n>`
to remove only artifact directories older than the cutoff by last-modified
time.

`fixthis clean` does not currently remove `.fixthis/runtime-evidence/`. To
reclaim that quota, stop the local MCP process, review the directory, then
archive or delete only the runtime-evidence bundles you no longer need.

## MCP And ADB Bridge

`fixthis mcp` runs on the desktop as a stdio JSON-RPC server. The MCP server talks to the Android sidekick through ADB port forwarding to a `localabstract:fixthis_<packageName>` socket.

The sidekick writes a session token under app-private storage. The desktop CLI reads it with `adb shell run-as <package> cat files/fixthis/session.json`, and every bridge request includes the token. A mismatched token is rejected by the bridge.

Feedback navigation actions are debug-only touch or key events dispatched inside the app process through the existing sidekick bridge. They do not make the Android app open a network service.

Runtime diagnostics capability is determined on the host from ADB package and
process state. The app-side Bridge `capabilities` object is unchanged and
Bridge protocol remains `1.3`; bridge status/snapshot calls only add local
install, activity, and screen-fingerprint correlation context.

**Forget device** clears the active selection and bridge resources owned
by FixThis. USB and Wi-Fi ADB connections stay available to other tools.

The browser console's recovery card uses local MCP-process HTTP endpoints to diagnose and recover the app connection. `GET /api/connection` checks ADB device state and the sidekick bridge. `POST /api/app/launch` starts the selected or only ready debug app through ADB when recovery requires opening the app. These endpoints are bound to localhost with the rest of the console and do not upload diagnostics, raw bridge errors, screenshots, or feedback.

This bridge is intended for a trusted local development machine with ADB access to a debug app. Do not use it as a remote service boundary.
