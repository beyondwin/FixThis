---
name: fixthis-install-agent
description: Install and verify FixThis in a debug Jetpack Compose Android app. Use when a user asks to install or bootstrap FixThis in an Android app.
---

# FixThis Install Agent

Use when a user asks to install or bootstrap FixThis in an Android app.

Rules:
- FixThis is debug-only and Jetpack Compose-only.
- Do not configure release builds.
- Do not commit `.fixthis/`.
- Prefer `fixthis doctor --project-dir . --json` as the readiness source of truth.
- Use `docs/getting-started/connect-your-agent.md` and `docs/reference/cli.md` for canonical setup details.

Workflow:
1. Preview with `fixthis install-agent --project-dir . --target all --dry-run`. The all target includes user-wide Codex settings.
2. Run `fixthis install-agent --project-dir . --target all --verify --json`.
3. Check `readiness.state` and follow `actions[]` in order. If MCP config was written, tell the user to restart Claude Code, Codex, or Cursor.
4. Call `fixthis_open_feedback_console` only when `readyForMcpTooling` is true.
5. If generated metadata is missing, check that the Gradle plugin is applied, run `./gradlew fixthisSetup`, and rerun doctor.
