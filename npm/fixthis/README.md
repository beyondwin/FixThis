# FixThis for Jetpack Compose

Select a component in a local preview of your Android debug app, write a
note and share the screenshot context and likely source files with an agent.

This package downloads the matching CLI and MCP server from
[GitHub Releases](https://github.com/beyondwin/FixThis/releases) and checks
its SHA-256 checksum. If npm is set to `ignore-scripts`, the download happens
the first time you run a command instead of during installation.
Run the following from your Android project to preview the setup.

```bash
npx --package @beyondwin/fixthis fixthis install-agent --project-dir . --target all --dry-run
```

To apply the changes and check the device, replace `--dry-run` with
`--verify --json`. The `all` target includes project settings for Claude
Code and Cursor and user-wide settings for Codex. If the debug plugin is
already in place, add `--skip-gradle-plugin`.

[Installation guide](https://github.com/beyondwin/FixThis/blob/main/docs/getting-started/add-to-your-app.md) ·
[Client configuration](https://github.com/beyondwin/FixThis/blob/main/docs/getting-started/connect-your-agent.md)

MCP Registry name: `io.github.beyondwin/fixthis`
