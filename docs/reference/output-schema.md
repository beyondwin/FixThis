# FixThis Output Schema

A feedback session is one JSON document. FixThis saves it, returns it from MCP
tools, and serves it to Studio. The three outputs share the same fields, with
the differences listed below.

| Output | Shape | Difference from the saved file |
| --- | --- | --- |
| `.fixthis/feedback-sessions/<session-id>/session.json` | [Session](#feedback-session-schema) | Newer changes may still be in the [event log](#event-log-and-checkpoints) |
| `fixthis_read_feedback` JSON | Session | Adds `staleAfterHandoff` to each item. Without `itemId` or `includeAll`, `items` holds only sent, unresolved items |
| `GET /api/session` | Session | Adds `staleAfterHandoff` to each item |
| `fixthis_list_feedback_sessions`, `GET /api/sessions` | [Session summary](#feedback-session-summary) | Counts only |
| `fixthis_list_feedback` | [Queue summary](#feedback-queue-summary) | Counts and short items |

`staleAfterHandoff` is `true` when an item changed after it was last copied or
sent. It is computed for each response and never saved.

`fixthis_read_feedback` also returns Markdown. Its `detailMode` is `precise`
unless the caller asks for `compact` or `full`, and it never changes the JSON.
**Copy Prompt** uses the `compact` form.

Field tables group fields by how they behave:

- **Required** — always written. FixThis skips a session that lacks one.
- **Defaulted** — always written. A missing field reads as its default, so
  older files still load. Empty collections are written as `[]`.
- **Nullable** — omitted when unset.

Protected field names: `items`, `screens`, `itemId`, `screenId`,
`targetEvidence`, `targetReliability`, `sourceCandidates`.

## Target Fields

### `targetEvidence`

Generated when Copy Prompt or Save to MCP persists written pending
annotations. The field can be absent when the captured screen lacks enough context.

- `identityHint` — strict test tags (`comp:<ComposableName>:<variant>`,
  `screen:<ComposableName>:<id>`, or `comp.<ComposableName>.<id>`) or stable
  labels
- `occurrence` — ordinal/count over captured merged nodes
- `sourceInterpretation` — top candidate summary
- `evidenceQuality` — `BASIC` or `STRUCTURED`
- `screenshotKinds` — e.g. `full`, `crop`
- `warnings` — confidence constraints, not task priority

### `targetReliability`

This field rates the evidence behind a selection. Read it alongside
`targetEvidence` and `sourceCandidates`. The note’s severity is separate.

- `confidence`: `HIGH`, `MEDIUM`, `LOW`, `UNKNOWN`
- `reasons`: e.g. `STRICT_COMPOSABLE_IDENTITY`, `MEANINGFUL_COMPOSE_NODE`,
  `STRONG_SOURCE_CANDIDATE`, `MEDIUM_SOURCE_CANDIDATE`
- `warnings`: `VISUAL_AREA_ONLY`, `NO_MEANINGFUL_COMPOSE_TARGET`,
  `POSSIBLE_VIEW_INTEROP`, `LOW_SOURCE_CANDIDATE_MARGIN`,
  `SOURCE_INDEX_STALE`, `SCREEN_FINGERPRINT_MISMATCH_FORCED`,
  `SCREEN_FINGERPRINT_UNAVAILABLE`, `SENSITIVE_TEXT_REDACTED`

Compact Markdown renders `targetConfidence=<enum>` and `targetAction=`
(`inspect-source-first`, `inspect-and-corroborate`,
`treat-source-paths-as-hints`, `verify-manually`). Those tokens are renderer
output, not persisted JSON fields.

## Feedback Session Schema

| Group | Fields |
| --- | --- |
| Required | `sessionId`, `packageName`, `projectRoot`, `createdAtEpochMillis`, `updatedAtEpochMillis` |
| Defaulted | `schemaVersion`, `screens`, `items`, `verificationReceipts`, `runtimeEvidence`, `runtimeEvidencePolicy`, `handoffBatches`, `status`, `nextItemSequenceNumber` |
| Nullable | — |

- `screens` — saved evidence snapshots, not live preview frames
- `items` — feedback queue
- `runtimeEvidence` — local attachments; do not commit
- `runtimeEvidencePolicy` — `auto_on_handoff`, `manual`, `off`. A missing
  field reads as `manual`; new sessions store `auto_on_handoff`
- `status` — `active`, `ready_for_agent`, `closed`

## Feedback Session Summary

`sessions[]` fields: `sessionId`, `packageName`, `projectRoot`,
`createdAtEpochMillis`, `updatedAtEpochMillis`, `status`, `screensCount`,
`itemsCount`, `unresolvedItemsCount`, `draftItemsCount`,
`inProgressItemsCount`, `sentBatchesCount`.

`skippedSessions[]` lists sessions that could not be read: `path`, `message`.

## Feedback Queue Summary

`fixthis_list_feedback` fields: `sessionId`, `packageName`, `status`,
`screensCount`, `itemsCount`, `draftItemsCount`, `sentBatchesCount`,
`unresolvedSentItemsCount`, `items`.

`items[]` fields: `itemId`, `screenId`, `status`, `delivery`,
`staleAfterHandoff`, `comment`.

## Feedback Console Connection Status

`GET /api/connection` / `POST /api/app/launch`. Not persisted in session JSON.

- `state`: `WELCOME`, `READY`, `OPEN_APP`, `STARTING`, `RECONNECT`,
  `CHOOSE_DEVICE`, `CHECK_PHONE`, `UNSUPPORTED_BUILD`
- `headline`, `message`
- `primaryAction`: `START`, `OPEN_APP`, `RECONNECT`, `TRY_AGAIN`,
  `CHOOSE_DEVICE`, `CAPTURE`
- `selectedDevice`, `devices`, `packageName`
- `canCapture`, `canNavigate`, `canUseCachedWork`
- `details.deviceState`, `details.bridgeState`, `details.rawError`

Device summary: `serial`, `state`, `label`, `selected`. Launch is attempted
only from `WELCOME` or `OPEN_APP`.

## Captured Screen Schema

Created when Copy Prompt / Save to MCP persists a freeze, or by capture /
navigate with `captureAfter`.

| Group | Fields |
| --- | --- |
| Required | `screenId`, `capturedAtEpochMillis`, `displayName` |
| Defaulted | `roots`, `sourceIndexAvailable`, `errors` |
| Nullable | `activityName`, `screenshot`, `orientation`, `widthPx`, `heightPx`, `densityDpi`, `windowMode`, `systemUiVisible`, `systemUiKind`, `fingerprint` |

`fingerprint` has 16 characters. Without it, FixThis skips the mismatch check.

## Feedback Navigation Result

`fixthis_navigate_app`: `performed`, `action` (`back`/`tap`/`swipe`),
`activityName`, `message`, `screen`, `captureError`.

## Feedback Item Schema

| Group | Fields |
| --- | --- |
| Required | `itemId`, `screenId`, `createdAtEpochMillis`, `updatedAtEpochMillis`, `target`, `comment` |
| Defaulted | `nearbyNodes`, `sourceCandidates`, `editSurfaceCandidates`, `severity`, `delivery`, `status`, `runtimeEvidenceIds` |
| Nullable | `selectedNode`, `screenshotCrop`, `label`, `sequenceNumber`, `clientWorkspaceId`, `clientDraftItemId`, `handoffBatchId`, `sentAtEpochMillis`, `lastHandedOffAtEpochMillis`, `agentSummary`, `resolutionVerificationReceiptId`, `targetEvidence`, `targetReliability` |

- `screenId` — shared by items saved from one freeze
- `target.type` — `semantics_node` or `visual_area`
- `severity` — `low`, `med`, `high`
- `sequenceNumber` — stable after save
- `delivery` — `draft` or `sent`
- `clientWorkspaceId`, `clientDraftItemId` — retry idempotency
- `status` — `open`, `ready`, `in_progress`, `resolved`,
  `needs_clarification`, `wont_fix`. Treat `ready` as `open`

## Feedback Verification Receipt Schema

Append-only. Verification never changes item status.

| Group | Fields |
| --- | --- |
| Required | `receiptId`, `itemId`, `baselineScreenId`, `createdAtEpochMillis`, `verdict`, `checks`, `assertions` |
| Defaulted | — |
| Nullable | `currentActivity`, `currentScreenFingerprint`, `installedAtEpochMillis`, `afterScreenshot`, `matchedTargetSummary` |

- `verdict` — `pass`, `warn`, `fail`
- `checks` — up to 16 `{kind, outcome, message}` (message ≤ 512 chars)
- `assertions` — `text_present`, `text_absent`, `target_present`

### `runtimeEvidence`

Copy Prompt never starts collection. Save to MCP collects `baseline` only
for a single screen when policy is `auto_on_handoff`.

| Group | Fields |
| --- | --- |
| Required | `evidenceId`, `type`, `capturedAtEpochMillis`, `packageName`, `summary` |
| Defaulted | `warnings`, `status`, `trigger` |
| Nullable | `deviceSerial`, `timeRangeEpochMillis`, `artifactPath`, `captureCommand`, `captureId`, `screenCapturedAtEpochMillis`, `captureStartedAtEpochMillis`, `captureCompletedAtEpochMillis`, `proximity`, `failureReason` |

- `type` — `logcat_window`, `frame_summary`, `memory_summary`,
  `trace_artifact`
- `status` — `complete`, `partial`, `failed`, `unsupported`
- `trigger` — `handoff_auto`, `console_manual`, `mcp_manual`,
  `manual_attachment`
- `proximity` — `near` ≤ 3s, `delayed` ≤ 15s, `stale` after that

Warnings: `capture_deferred`, `sensitive_logs_possible`, `artifact_missing`,
`output_truncated`, `redaction_applied`, `process_restarted`,
`context_changed`, `stale_window`, `cumulative_not_windowed`,
`timestamp_filter_unsupported`, `pid_filter_unsupported`.

Failure reasons: `device_unavailable`, `device_changed`,
`package_unavailable`, `process_not_running`, `collector_unsupported`,
`permission_denied`, `capture_timeout`, `context_changed`,
`artifact_write_failed`, `quota_exceeded`, `artifact_missing`.

Device/install/package/session/item/`screenId` drift fails closed. PID or
fingerprint drift is partial evidence with warnings.

Capture result (`fixthis_collect_runtime_evidence` / Save to MCP
`runtimeEvidence`): `attempted`, `captureId`, `status`, `attachmentIds`,
`linkedItemIds`, `artifactDirectory`, `warnings`, `failureReason`,
`skippedReason` (`manual`/`off`/`multiple_screens`).

Handoff Markdown `runtimeEvidenceAttempt` includes attempted, status, mapped
reason, ≤8 warnings. No ids, paths, commands, or raw bodies.

Storage:

```text
.fixthis/runtime-evidence/<session-id>/<capture-id>/
├── logcat.txt
├── memory-summary.txt
├── frame-summary.txt
└── manifest.json
```

Limits: logcat 512 KiB, memory/frame 128 KiB each, bundle 2 MiB, project
root 250 MiB. POSIX dirs `0700`, files `0600`. Summaries 240 chars.
Handoff renders ≤3 attachments / 180 summary chars each. Raw collector
output never enters session JSON, MCP results, or Markdown.

### `editSurfaceCandidates`

Additive MCP/session field. Inspection hints, not a replacement for
`sourceCandidates`.

- `kind`: `CONTAINER_COLOR`, `TEXT_COLOR`, `TYPOGRAPHY`, `SPACING`,
  `CHIP_COLOR`, `COMPONENT_RENDERER`, `UNKNOWN`
- `file`, `repoFile`, `line`
- `confidence`: `HIGH`, `MEDIUM`, `LOW`, `NONE`
- `reasons`: `STYLE_INTENT`, `LAYOUT_INTENT`, `TYPOGRAPHY_INTENT`,
  `TARGET_OWNER`, `SELECTED_TEXT_RENDERER`, `COMPONENT_DEFINITION`,
  `CALL_SITE`, `LIST_ITEM_SPACING`, `COMPONENT_CONTAINER`
- `role`: `CALL_SITE`, `COMPONENT_DEFINITION`, `COPY_OR_DATA`,
  `LAYOUT_OR_STYLE`, `VISUAL_AREA`, `INTEROP_RISK`
- `confidenceBasis`, `note` (compact Markdown `action:`)

## Feedback Delivery

Annotate freezes. Selection creates a pending item. Copy Prompt / Save to
MCP persists written comments onto one `screenId`. Pin-only leftovers stay
browser-local for Copy Prompt and are dropped after a successful Save to MCP.
A batch of saved notes can span multiple screens. The batch preserves
the selected item order and each note retains its original screen.

Save to MCP applies runtime-evidence policy while items are still draft,
then writes `delivery: "sent"`, `handoffBatchId`, `sentAtEpochMillis`, and
`handoffBatches`. No external AI API.

Browser recovery: `localStorage["fixthis.workspace.<sessionId>.<workspaceId>"]`.
Not part of persisted session JSON.

Retries with `workspaceId` + `draftItemId` do not duplicate items. Keyless
pre-v0.4 local data is unsupported.

## Feedback Handoff Batch

| Group | Fields |
| --- | --- |
| Required | `batchId`, `sequenceNumber`, `createdAtEpochMillis`, `itemIds` |
| Defaulted | — |
| Nullable | `markdownSnapshot` |

## Source Candidates

Best-effort ranked hints.

- `file` (module-relative), `repoFile`, `line`, `score` 0–1
- `matchedTerms`, `matchReasons`
- `confidence`: `HIGH`, `MEDIUM`, `LOW`, `NONE`
- `ranking`, `scoreMargin`, `evidenceStrength` (`STRONG`/`MEDIUM`/`WEAK`)
- `riskFlags` (`AREA_SELECTION`, `TEXT_ONLY`, `NEARBY_ONLY`,
  `ACTIVITY_ONLY`, `ARBITRARY_LITERAL`, `LEGACY_FALLBACK`)
- `caution`, `stale` (`true`/`false`/`null`), `staleReason`,
  `ownerComposable`

`LEGACY_FALLBACK` is the serialized token for untyped fallback evidence. It
does not mean pre-v0.4 browser recovery is supported.

The current source-index `schemaVersion` is `1.3`. It carries typed `signals`,
root `testTagConventions`, and the original lists (`symbols`, `text`,
`contentDescriptions`, `testTags`, `stringResources`, `roles`,
`activityNames`). The [source-matching reference](source-matching.md#source-index-schema)
defines the signal kinds and decoding behavior.

Root metadata (`schemaVersion` ≥ `1.1`): `sourceRoot.kind`
(`gradle-project`), `sourceRoot.gradlePath`, `sourceRoot.projectDir`,
`entries[].repoFile`. Resolve order: `repoFile`,
`sourceRoot.projectDir + file`, `projectRoot + file`, unique suffix
fallback.

Match reasons: `selected text`, `selected contentDescription`,
`selected testTag`, `selected role`, `selected stringResource`,
`selected resolved stringResource`, `nearby text`,
`nearby contentDescription`, `nearby testTag`, `nearby role`, `activity`.

## Screenshot Paths

App cache:

```text
context.cacheDir/fixthis/<yyyy-MM-dd>/screen-<uuid>-full.png
context.cacheDir/fixthis/<yyyy-MM-dd>/screen-<uuid>-crop.png
```

Desktop session artifacts:

```text
.fixthis/feedback-sessions/<session-id>/artifacts/screens/<screen-id>/<screen-id>-full.png
.fixthis/feedback-sessions/<session-id>/artifacts/screens/<screen-id>/<screen-id>-crop.png
.fixthis/feedback-sessions/<session-id>/verification/<receipt-id>/after.png
```

HTTP URLs carry originating `sessionId`. Failures land in
`screenshot.captureFailedReason` or `captureError`; the annotation remains
valid.

## Error Codes

```json
{ "code": "NO_ACTIVITY", "message": "...", "details": {} }
```

Inspection: `NO_ACTIVITY`, `NO_DECOR_VIEW`, `ROOT_DISCOVERY_FAILED`,
`SEMANTICS_MERGED_INSPECTION_FAILED`,
`SEMANTICS_UNMERGED_INSPECTION_FAILED`.

Save conflict: `screen_fingerprint_mismatch` (HTTP 409) with
`frozenFingerprint` and `currentFingerprint`.

## Event Log And Checkpoints

```text
.fixthis/feedback-sessions/<session-id>/session.json
.fixthis/feedback-sessions/<session-id>/events/*.jsonl
.fixthis/feedback-sessions/<session-id>/events/checkpoint.json
.fixthis/feedback-sessions/<session-id>/events/archive/
```

Events are fsync + rename before in-memory update. Restart replays active
events over the snapshot. Compaction writes `checkpoint.json`
(`schemaVersion`, `sessionId`, `compactedThroughSequenceNumber`,
`snapshotUpdatedAtEpochMillis`, `createdAtEpochMillis`) then archives
covered events. Corrupt checkpoints are skipped, not replayed twice.
