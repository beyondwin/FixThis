# Run the FixThis MCP server

Your MCP client starts the desktop server over stdio. The server opens
Studio on `127.0.0.1` and talks to the debug app over ADB.

## Sample

From a FixThis checkout, [run the sample](docs/getting-started/try-the-sample.md)
and register its package with your client.

```bash
./scripts/bootstrap-mcp.sh --sample
```

This builds the CLI and server, then runs `fixthis setup --write`.
Use `--dry-run` to preview configuration changes, or choose a single client
with `--target claude`, `--target codex` or `--target cursor`. The default
`all` includes the user-wide Codex file. See
[client configuration paths](docs/getting-started/connect-your-agent.md#choose-a-client).

## Your app

[Install the CLI](docs/getting-started/add-to-your-app.md) and run the
following from your Android project root.

```bash
fixthis install-agent --project-dir . --target all --verify --json
```

This also configures the debug build. If the plugin is already applied and
you only need client settings, use `fixthis init --dry-run` to preview
changes and `fixthis init` to write them. Specify `--package <applicationId>`
when multiple apps match.

## Check the connection

Follow `actions[]` from the verification report. Restart Claude Code, Codex, or Cursor
when requested. Once `readyForMcpTooling` is true, ask the agent to call
`fixthis_open_feedback_console`. In Studio, save a written annotation with
**Save to MCP**, then ask the agent to list it with `fixthis_list_feedback`.

If the list is empty, check that both processes use the same project root
and session. For device or build problems, run `fixthis doctor --project-dir . --json`.

[CLI reference](docs/reference/cli.md) · [MCP tools](docs/reference/mcp-tools.md) ·
[Queue workflow](docs/guides/agents.md) · [Troubleshooting](docs/guides/troubleshooting.md)
