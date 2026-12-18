# Setup instructions for a coding agent

Paste the following block into your Android app’s `AGENTS.md` or `CLAUDE.md`.
It assumes the [desktop CLI is installed](add-to-your-app.md#1-install-the-desktop-tools).
Replace `--target all` with a [client name](connect-your-agent.md#choose-a-client)
if you want to limit configuration changes.

```markdown
## Set up FixThis

When asked to add FixThis, work from the Android project root.

1. Identify the application module and its debug application ID. Check
   `fixthis --version`. Use `--package <applicationId>` if detection
   is ambiguous.
2. Preview changes with `fixthis install-agent --project-dir . --target all --dry-run`.
   The all target includes user-wide Codex settings.
3. Run `fixthis install-agent --project-dir . --target all --verify --json`.
   Use `--skip-gradle-plugin` if the plugin is already applied.
4. Check `readiness.state` and follow `actions[]` in order. For a blocking
   user action, report the exact step. Restart Claude Code, Codex, or Cursor if
   requested. Leave `agent_after_restart` actions for the new process.
5. Call `fixthis_open_feedback_console` only when `readyForMcpTooling` is true.
   For a separate device check, run `fixthis doctor --project-dir . --json`.

If metadata is missing, check that the Gradle plugin is applied and run
`./gradlew fixthisSetup` or the variant task, such as
`./gradlew :app:fixthisSetupStagingDebug`. Repeat the verification command.

Never add FixThis to release builds. Do not commit `.fixthis/`, screenshots
or local diagnostic files.
```

See the [setup report schema](../reference/agent-setup-schema.md) for
field definitions. For chat clients, use [Copy Prompt](connect-your-agent.md#use-the-clipboard).
