# Working with agents

[Connect your client](../getting-started/connect-your-agent.md) first.
Use **Copy Prompt** for a conversation and **Save to MCP** when you want
to track a note through review and resolution.

## Work from the MCP queue

Ask the agent to handle a specific note or batch. For example, ask it to
change the label on Home and leave the other notes for review.

Use the [queue protocol](../reference/mcp-tools.md#agent-claimresolve-protocol)
for each requested item.

1. Find the saved `itemId` with `fixthis_list_feedback`.
2. Read the comment and evidence with `fixthis_read_feedback`.
3. Call `fixthis_claim_feedback` before editing. This marks the item
   `in_progress`. Pass `agentNote` if useful.
4. Make and verify the change. For supported assertions,
   `fixthis_verify_feedback` can produce a verification receipt.

When you want the agent to resolve the verified items, ask explicitly.

> Resolve the verified Home label note and include the test result in the summary.

`fixthis_resolve_feedback` takes `resolved`, `needs_clarification`, or
`wont_fix`.

For additional diagnostics, `fixthis_collect_runtime_evidence` accepts
`baseline`, `logs`, `memory` or `performance`. New sessions collect a
baseline on **Save to MCP** by default. Choose **Manual** or **Off** to
skip that step.

## Work from a copied prompt

Paste the Markdown into your chat. It gives the agent the comment, target
evidence, severity and any likely source locations. Copying leaves the
notes as drafts and starts no diagnostics. The agent needs access to the
project to open any local paths in the prompt.

## Shared behavior

- Both modes are local. Save to MCP writes `.fixthis/feedback-sessions/<id>/`.
  Runtime evidence stays under `.fixthis/runtime-evidence/`. Do not commit it.
- JSON is complete. Markdown is compact but includes item and session IDs.
  See [output schema](../reference/output-schema.md) and
  [handoff rationale](../design/handoff-prompt-rationale.md).
- Written annotations on one frozen preview share one screenshot. Pin-only leftovers
  stay local for Copy Prompt and are dropped for Save to MCP.
- Draft saves reuse browser draft ids, so retries do not duplicate items. Work
  from `itemId`, not `draftItemId`.
- For visual or style requests, read `editSurface` / `role=` before assuming
  the top source candidate is the edit site.
- If the frozen preview fingerprint no longer matches the live screen, the
  console asks to re-capture, force-save, or cancel.

### Target reliability warnings

`targetReliability` and `targetConfidence=` describe how well the evidence
identifies the selection. Severity records the reviewer’s priority.

| Signal | Meaning |
| --- | --- |
| `HIGH` | Strong start. Still verify screenshot and code. |
| `MEDIUM` | Inspect listed candidates. The right call site may be nearby. |
| `LOW` | Use screenshot, bounds, comment, nearby labels first. |
| `VISUAL_AREA_ONLY` | User drew an area, not a Compose node. |
| `NO_MEANINGFUL_COMPOSE_TARGET` | No useful Compose node covered the pixels. |
| `POSSIBLE_VIEW_INTEROP` | May be AndroidView / WebView. Do not assume Compose rendered it. |
| `LOW_SOURCE_CANDIDATE_MARGIN` | Top candidates are close. Inspect runners-up. |
| `SOURCE_INDEX_STALE` | Reinstall the debug APK before trusting file/line. |
| `SCREEN_FINGERPRINT_MISMATCH_FORCED` | User force-saved after the screen changed. |
| `SCREEN_FINGERPRINT_UNAVAILABLE` | Mismatch check was skipped. |
| `SENSITIVE_TEXT_REDACTED` | Sensitive text was withheld. |

## Next

- [Console tour](feedback-console-tour.md)
- [MCP tools](../reference/mcp-tools.md)
- [CLI](../reference/cli.md)
