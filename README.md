# FixThis for Jetpack Compose

[![CI](https://github.com/beyondwin/FixThis/actions/workflows/ci.yml/badge.svg)](https://github.com/beyondwin/FixThis/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

FixThis Studio shows your running Android app in a local browser. Select a
component in the preview and describe the change. Your coding agent gets
the selected bounds, UI labels, screenshot context and likely source files.

FixThis connects to **Jetpack Compose debug builds** over ADB.

[Point design prototype](https://fixthis-demo.vercel.app/) ·
[Visual test report](https://fixthis-demo.vercel.app/report) ·
[Try the sample](#quick-start-sample-app-to-agent-handoff) ·
[Add to your app](docs/getting-started/add-to-your-app.md) ·
[Documentation](docs/index.md)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/fixthis-studio-dark.png">
  <img src="docs/assets/fixthis-studio-hero.png" alt="FixThis Studio with a pin on Open feedback in the Android sample and a note asking to rename it to Open issues.">
</picture>

The screenshots show Point on `main`. The prototype uses sample data.
Run the local console to connect a device and save feedback.
See [FixThis v1.6.0](docs/releases/v1.6.0.md) for source navigation and visual comparison.

## Quick Start: Sample App to Agent Handoff

Use JDK 21, Android SDK 34 and an unlocked emulator or device listed by
`adb devices`. You can try the entire copy workflow without configuring an agent.

```bash
git clone https://github.com/beyondwin/FixThis.git
cd FixThis
./gradlew :fixthis-cli:installDist :fixthis-mcp:installDist
fixthis-cli/build/install/fixthis/bin/fixthis run --package io.github.beyondwin.fixthis.sample
```

The command installs the debug sample, launches it and opens Studio on
`127.0.0.1`.

1. On **Home**, choose **Annotate** in Studio to freeze the preview.
2. Click **Open feedback**. A numbered pin appears next to the selected label.
   You can also drag around a gap or a group of components.
3. Write “Change ‘Open feedback’ to ‘Open issues’ to clarify what the count means.”
4. Choose **Copy Prompt** and paste the Markdown into your chat, or
   **Save to MCP** to send the written notes to a local agent queue.

<p align="center">
  <img width="30%" src="docs/assets/sample-home.png" alt="Home with the open feedback count and a priority issue">
  <img width="30%" src="docs/assets/sample-queue.png" alt="Queue in dark mode with filter chips and repeated feedback cards">
  <img width="30%" src="docs/assets/sample-review.png" alt="Review with a request form, masked token and handoff options">
</p>

The sample has five tabs for testing different kinds of selections. In your
own app, the debug-only sidekick adds a connection indicator. You select
targets and write notes in Studio. [Walk through the console](docs/guides/feedback-console-tour.md).

## Set up your own app with an agent

Install the desktop CLI with `brew install beyondwin/tools/fixthis` on macOS
or `npm install -g @beyondwin/fixthis`. From your Android project, give
Claude Code or Codex this request.

```text
Set up FixThis for this app's debug build.
Run fixthis install-agent --project-dir . --target all --verify --json
Follow actions[] in order. Tell me if I need to unlock a device or restart the client.
Only call fixthis_open_feedback_console when readyForMcpTooling is true.
Do not configure release builds. Do not commit .fixthis/.
```

`--target all` configures Claude Code, Codex and Cursor, including the
user-wide Codex configuration. To limit changes, choose `--target claude`,
`--target codex` or `--target cursor`. Preview writes with `--dry-run`.

Restart Claude Code, Codex, or Cursor if prompted. Run `fixthis doctor --project-dir . --json`
to check the app and device. The [setup guide](docs/getting-started/add-to-your-app.md)
covers missing metadata, build variants and manual installation.

For manual setup, apply the published plugin in the app module.

```kotlin
plugins {
    id("io.github.beyondwin.fixthis.compose") version "1.6.0"
}
```

## What the agent receives

If three cards have an **Assign** button, a request to “move Assign” leaves
the agent guessing. Select the button on the second card and FixThis
records its bounds, nearby labels and position among similar components.
It can suggest up to three source locations. A drawn area carries visual
context and may have no matching composable.

| Action | Result |
| --- | --- |
| **Copy Prompt** | Saves written notes locally and copies Markdown. It leaves the notes in draft and starts no diagnostics. |
| **Save to MCP** | Queues written notes for an [MCP client](docs/getting-started/connect-your-agent.md). New sessions collect a limited set of Android logs, memory and frame data by default. |

To skip automatic collection, open **Settings → Runtime diagnostics policy**
and choose **Manual** or **Off** before saving. Review screenshots before sharing them. They can
contain private text even when the UI metadata is redacted. Do not commit
`.fixthis/`. See [Privacy](docs/reference/privacy.md) and [Security](SECURITY.md).

## More resources

- [Sample walkthrough](docs/getting-started/try-the-sample.md) and [troubleshooting](docs/guides/troubleshooting.md)
- [MCP setup from this checkout](MCP.md) and [agent workflow](docs/guides/agents.md)
- [Project map](docs/guides/project-map.md), [contributing](CONTRIBUTING.md) and [repository instructions](AGENTS.md)
- [Changelog](CHANGELOG.md) and [release notes](docs/releases/README.md)

## License

[MIT](LICENSE). See [NOTICE](NOTICE) for third-party credits.
