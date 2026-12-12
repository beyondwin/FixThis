# Connect your agent

**Copy Prompt** works with any chat that accepts Markdown. **Save to MCP**
lets an agent read the saved screen, claim a note and record the outcome
in Studio. Both paths save written notes locally.

## Use the clipboard

Choose **Annotate**, select a component or drag a region, and write your
request. Choose **Copy Prompt**, review the text and paste it into your chat.
If your browser blocks clipboard access, copy the text from the dialog.
This path requires no client configuration.

## Choose a client

For your own project, [install the desktop tools](add-to-your-app.md)
and run the following in the Android project root.

```bash
fixthis install-agent --project-dir . --target all --verify --json
```

Replace `all` to limit which files the CLI updates.

| Target | Configuration |
| --- | --- |
| `claude` | Claude Code in `.claude/settings.json` |
| `codex` | Codex in `~/.codex/config.toml`, shared across projects |
| `cursor` | Cursor in `.cursor/mcp.json` |
| `local` | Claude Code and Cursor in this project |
| `all` | All three clients in an Android project |

Add `--dry-run` to preview changes. If your build already uses the plugin,
pass `--skip-gradle-plugin`. Follow the report’s `actions[]` and restart
the client if requested. See [setup recovery](add-to-your-app.md#3-launch-and-check-the-app).

### Using the bundled sample

In a FixThis checkout, run one of these instead.

```bash
./scripts/bootstrap-mcp.sh --sample --target claude
./scripts/bootstrap-mcp.sh --sample --target codex
```

The script builds the local tools and registers the sample package. Restart
the selected client. See [MCP setup](../../MCP.md) for other targets.

## Send a note

1. With the debug app open, ask the configured client to call
   `fixthis_open_feedback_console`. After `install-agent`, wait for
   `readyForMcpTooling=true` before making this call.
2. In Studio, freeze the preview with **Annotate** and write a note.
3. Choose **Save to MCP**. Check for **Sent**. The queue lives under
   `.fixthis/feedback-sessions/` in the project the server opened.
4. Give the agent a specific request.

> Read the latest FixThis batch. Claim the note about the count on Home,
> check the selected label against the source, make the edit and run the
> relevant tests. Resolve that note if the tests pass.

Open the session in **History** to see the agent’s progress, questions
and any linked verification result. See [Working with agents](../guides/agents.md)
for the queue protocol and [Privacy](../reference/privacy.md) for the
files each action saves.
