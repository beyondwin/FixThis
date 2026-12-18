---
name: fixthis-android-evidence
description: Attach scoped Android runtime evidence to a FixThis feedback item. Use when a user asks to attach logs, frame evidence, memory evidence, or runtime proof to FixThis feedback.
---

# FixThis Android Evidence

Use when a user asks to attach logs, frame evidence, memory evidence, or runtime proof to FixThis feedback.

Rules:
- Runtime evidence is local-first, debug-only, and Jetpack Compose-only.
- Do not commit `.fixthis/`.
- Prefer summaries and local artifact paths over raw logs.
- Non-strict missing Android prerequisites are deferred with exact reasons; strict runs fail.
- Use `docs/reference/mcp-tools.md` for runtime evidence tool arguments and return shapes.

Workflow:
1. Identify the feedback `sessionId` and `itemId`.
2. Call `fixthis_collect_runtime_evidence` with the smallest useful preset: `baseline`, `logs`, `memory`, or `performance`.
3. To attach evidence you already have, such as a trace, call `fixthis_capture_runtime_evidence` with a bounded summary.
4. Re-read the handoff and confirm compact Markdown shows `runtimeEvidence`.
