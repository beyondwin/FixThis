# FixThis Feedback Handoff

Rule: source hints are candidates; verify screenshot, target, and code before editing.

- Package: `io.github.beyondwin.fixthis.sample`
Handoff quality: 1 visual area, 1 item without source candidates

Screen log-scre: Checkout
screenshot: /repo/.fixthis/feedback-sessions/x/artifacts/screens/log-screen-1/log-screen-1-full.png
viewport: 1080×2400
activity: MainActivity

[1] Check the footer
  id: event-replay-gen-11
  target: visual area
  targetBoundary=visual-area
  box=(10.0,20.0)-(210.0,120.0)
  unknown
  verify: manual  because=visual-area,missing-source

---
agent_protocol:
  before_work: fixthis_claim_feedback({sessionId, itemId})
  on_user_request: fixthis_resolve_feedback({sessionId, itemId, status: resolved|wont_fix|needs_clarification, summary})
  user_console_reflects_within: 2s
session_id: event-replay
