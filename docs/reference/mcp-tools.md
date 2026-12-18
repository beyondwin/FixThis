# FixThis MCP

The desktop MCP server manages sessions and serves Studio on loopback.
The debug app supplies screen information over ADB and shows the connection
indicator. [Set up a client](../getting-started/connect-your-agent.md).

Codex plugin skills wrap the same CLI and MCP workflows. They do not change
the tool schemas below.

## Repository Sample

Gradle project `:app`, sources under `sample/`, package
`io.github.beyondwin.fixthis.sample`.

```bash
./gradlew :fixthis-cli:installDist :fixthis-mcp:installDist
fixthis-cli/build/install/fixthis/bin/fixthis run --package io.github.beyondwin.fixthis.sample
```

`fixthis run` defaults to `:app:installDebug`.

## Architecture

```text
MCP client
  -> fixthis mcp over stdio
  -> ADB forward
  -> localabstract:fixthis_<packageName>
  -> debug app sidekick
```

The app displays `FixThis console connected` while an authorized browser
heartbeat is recent and `FixThis console waiting` otherwise.

## Feedback Console

Studio stores sessions in `.fixthis/feedback-sessions/`. Its
[HTTP routes](feedback-console-contract.md#http-routes) require the console
token and accept changes only from a local origin.

1. Call `fixthis_open_feedback_console` and wait for **Live preview**.
2. Navigate the app, choose **Annotate**, select a target and write a note.
3. For an agent queue, choose **Save to MCP** and follow the
   [claim and resolution steps](#agent-claimresolve-protocol).
   For a chat, choose **Copy Prompt** and paste the Markdown.

Both actions persist written notes on one frozen frame with a shared
`screenId`. Copying keeps drafts and never starts diagnostics. Saving to
MCP sends a local batch according to the session’s diagnostics policy.

Retries reuse `workspaceId` and `draftItemId`. Screen changes can return
HTTP 409 `screen_fingerprint_mismatch`. Browser recovery uses
`localStorage["fixthis.workspace.<sessionId>.<workspaceId>"]`.
See the [console contract](feedback-console-contract.md#persistence-semantics)
for retry and recovery behavior.

### Connection Recovery API

- `GET /api/connection` — current status
- `POST /api/app/launch` — launch when state is `WELCOME` or `OPEN_APP`

`state`: `WELCOME`, `READY`, `OPEN_APP`, `STARTING`, `RECONNECT`,
`CHOOSE_DEVICE`, `CHECK_PHONE`, `UNSUPPORTED_BUILD`.
`primaryAction`: `START`, `OPEN_APP`, `RECONNECT`, `TRY_AGAIN`,
`CHOOSE_DEVICE`, `CAPTURE`.

## Setup Output

```bash
fixthis setup --package <applicationId>
```

Prints `{ command, args, packageName, projectRoot }`. Use `command` and `args`
as separate values. `--write --target all` merges into Claude Code / Codex /
Cursor config. `--dry-run` previews. Restart the agent after `--write`.

## Stdio Rules

JSON-RPC on stdin. Responses on stdout only. Diagnostics on stderr.
`fixthis-mcp --console` is non-stdio: one startup JSON, then the HTTP server.

Methods: `initialize`, `notifications/initialized`, `notifications/cancelled`,
`tools/list`, `tools/call`, `resources/list`, `resources/read`, `ping`.

## Tools

`fixthis_list_feedback` and `fixthis_read_feedback` default to `delivery: sent`
items that are not yet resolved. Pass `includeAll: true` for everything.

`fixthis_status` — bridge reachability, package, activity, root count,
source-index, protocol `capabilities` (`targetEvidence`, `detailModes`).
`installStale: true` means host sources are newer than the installed APK.
Reinstall before trusting file:line. `installStaleReason` gives the cause; with
`installStale: false` it means freshness could not be fully checked.

`fixthis_get_current_screen` — live activity and semantics nodes. No screenshot,
nothing saved. `includeScreenshot`, `includeSemantics`, and `maxNodes` are
accepted but have no effect.

`fixthis_verify_ui_change` — current-screen text check. `expectedText` required;
case-insensitive substring of any node's text or content description. `role` is
echoed and does not filter. Does not persist a receipt.

`fixthis_verify_feedback` — item-scoped verification against the persisted
baseline. Does not change item status. Session must be active; item must be
`delivery: sent` and `in_progress`.

Arguments: `sessionId?`, `itemId`, `assertions?` (max 8; `kind` is
`text_present`, `text_absent`, or `target_present`).

Request/state failures create no receipt. Prefixes:
`VERIFICATION_ITEM_NOT_SENT:`, `VERIFICATION_ITEM_NOT_IN_PROGRESS:`,
`VERIFICATION_BASELINE_NOT_FOUND:`, `VERIFICATION_ASSERTIONS_INVALID:`,
`VERIFICATION_CONTEXT_CHANGED:`, `VERIFICATION_ARTIFACT_FAILED:`.

Response: text plus `structuredContent.receipt`. No raw semantics or image
bytes. `pass` needs a reachable package, non-stale install, compatible
activity, high/medium target correspondence, at least one assertion, and no
failed/warning checks. Incomplete proof is `warn`. `SOURCE_INSTALL_STALE`,
`SCREEN_CONTEXT_MISMATCH`, `TARGET_NOT_FOUND`, `ASSERTION_FAILED` are `fail`.

A unique stable tag can follow a moved or renamed control. Generic hints,
position, or the ordinal of a repeated label alone cannot establish identity.
Ties, ambiguous duplicates and insufficient context require manual review.
Area targets have no observed node, so each assertion warns, including
`text_absent`. An explicitly absent node still fails.

`fixthis_open_feedback_console` — local console URL with capability in the
fragment. Treat the URL as a secret. Arguments: `packageName?`, `sessionId?`,
`newSession?`.

`fixthis_list_feedback_sessions` — resumable workspaces. `packageName?`,
`includeClosed?`.

`fixthis_capture_screen` — capture into the active session.

`fixthis_navigate_app` — one debug `back`, `tap`, or `swipe`. `tap` needs `x`,`y`.
`swipe` needs `direction`. `captureAfter` defaults true.

`fixthis_list_feedback` — queue summaries. `sessionId?`, `includeAll?` (default
false).

`fixthis_read_feedback` — JSON plus Markdown. `sessionId?`, `itemId?`,
`includeAll?`, `detailMode` (`compact` / `precise` / `full`, default `precise`).
`detailMode` changes Markdown only. JSON stays complete, including
`targetEvidence` and `targetReliability`. Compact Markdown includes `id:`,
`target:`, optional `editSurface:`, and an `agent_protocol:` footer. Same text
as **Copy Prompt**.

`fixthis_claim_feedback` — marks `in_progress`. Call before editing.
`sessionId?`, `itemId`, `agentNote?`. Rejects already-resolved items.

`fixthis_resolve_feedback` — `status` is `resolved`, `needs_clarification`, or
`wont_fix`. Optional `summary`. Optional `verificationReceiptId` for
`resolved` only; must be the latest `pass` or `warn` receipt. Omit it for
receipt-free resolution (`unverified`). Prefixes:
`VERIFICATION_RECEIPT_NOT_FOUND:`, `VERIFICATION_RECEIPT_MISMATCH:`,
`VERIFICATION_RECEIPT_NOT_LATEST:`, `VERIFICATION_RECEIPT_FAILED:`.

### Runtime evidence policy

Host-side, local-only. New sessions: `runtimeEvidencePolicy: "auto_on_handoff"`.
Legacy decode: `manual`.

- `auto_on_handoff` (**Auto**): Save to MCP collects `baseline` once for a
  single screen. A selection spanning screens sends one validated batch
  with `attempted: false` and `skippedReason: "multiple_screens"`. A typed
  evidence failure is recorded and valid feedback still sends.
- `manual` (**Manual**): no automatic collection. Use **Capture diagnostics**
  or `fixthis_collect_runtime_evidence`.
- `off` (**Off**): Studio skips collection. Explicit MCP calls still run.

Copy Prompt never starts collection.

`fixthis_capture_runtime_evidence` — legacy manual attachment. Does not run a
collector. `type`: `logcat_window`, `frame_summary`, `memory_summary`,
`trace_artifact`. `summary` max 240 chars. `artifactPath` must be under
`.fixthis/`.

`fixthis_collect_runtime_evidence` — host ADB collection. Presets: `baseline`,
`logs`, `memory`, `performance`. Returns metadata only (`attempted`,
`captureId`, `status`, `attachmentIds`, `linkedItemIds`, `artifactDirectory`,
`warnings`, `failureReason`, `skippedReason`). The 2,500 ms deadline includes
the start and end context checks on the same device. Each baseline collector
checks the package and PID. The host derives available collectors from the
starting context and reads installation metadata at the context boundaries.
The Bridge `1.3` wire format is unchanged.

### Optional SourceCandidate fields

In `fixthis_read_feedback` JSON, each item's `sourceCandidates` may include:

| Field | Meaning |
| --- | --- |
| `ranking` | 1-based rank |
| `scoreMargin` | `topScore - nextScore` |
| `evidenceStrength` | `STRONG` / `MEDIUM` / `WEAK` |
| `riskFlags` | e.g. `AREA_SELECTION`, `AMBIGUOUS` |
| `caution` | Present when `riskFlags` is non-empty |
| `callSites` | Only for `SHARED_COMPONENT`; capped at 10 |

`SHARED_COMPONENT` caps confidence at medium. `stale: true` means do not edit
by file:line.

`editSurfaceCandidates` are MCP/session hints (`role` = call site, component
definition, copy/data, layout/style, visual area, interop risk). Not bridge
fields.

### Agent claim/resolve protocol

1. `fixthis_list_feedback`
2. `fixthis_read_feedback({itemId})`
3. `fixthis_claim_feedback({itemId})` before any code change
4. Make the change and run the relevant checks.
5. Optionally call `fixthis_verify_feedback({itemId, assertions})` against the updated debug build.
6. When the user asks, `fixthis_resolve_feedback({itemId, status, summary, verificationReceiptId?})`

## Resources

- `fixthis://session/current`
- `fixthis://screen/current`
- `fixthis://screenshot/latest/full.png`
- `fixthis://screenshot/latest/crop.png`
- `fixthis://source-index`

Screenshot resources return a desktop path JSON, not binary image data.

## Cancellation And EOF

`notifications/cancelled` closes the active bridge request. stdin EOF cancels
in-flight work and exits.

## Local Bridge Limits

ADB + debuggable app only. Token via `adb shell run-as`. Length-prefixed JSON,
16 MiB cap. Explicit screenshot paths rejected. Missing/mismatched tokens
rejected. Failures: [Troubleshooting](../guides/troubleshooting.md).
