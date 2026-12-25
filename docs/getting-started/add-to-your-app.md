# Add FixThis to your app

Use this guide from your Android project root. To explore the UI first,
[run the sample](try-the-sample.md).

## Requirements

Choose a Jetpack Compose application module with a debuggable variant,
`minSdk` 23 or higher and `compileSdk` 34 or higher. Check the
[compatibility matrix](../reference/compatibility.md) before changing your build. Use JDK 21 and put `adb` on your `PATH`.

## 1. Install the desktop tools

Choose one installation method.

```bash
# Homebrew on macOS
brew install beyondwin/tools/fixthis

# npm
npm install -g @beyondwin/fixthis

# GitHub release on macOS or Linux
curl -fsSL https://raw.githubusercontent.com/beyondwin/FixThis/main/scripts/install-fixthis.sh \
  | bash -s -- --version v1.7.3
```

Check `fixthis --version`. To upgrade a Homebrew install, run
`brew update && brew upgrade beyondwin/tools/fixthis`. If Homebrew refuses
to load the tap, review the [formula](https://github.com/beyondwin/homebrew-tools/blob/main/Formula/fixthis.rb)
or use the npm package.

## 2. Configure your debug build

### With an MCP client

```bash
fixthis install-agent --project-dir . --target all --dry-run
fixthis install-agent --project-dir . --target all --verify --json
```

The first command previews the changes. The second applies the Gradle plugin,
writes client configuration and creates `.fixthis/project.json` and
`.fixthis/agent-setup.*`. It then checks the device and app.
Use `--package <applicationId>` if multiple modules or variants match.

`--target all` includes **user-wide** Codex settings. Choose a
[single client](connect-your-agent.md#choose-a-client) to limit the writes.
If the plugin is already applied, add `--skip-gradle-plugin`.

Read `readiness.state` and follow `actions[]` in order. Restart the client
if requested. The current client may call `fixthis_open_feedback_console`
when `readyForMcpTooling` is true. See the
[setup report fields](../reference/agent-setup-schema.md) or use the
[copyable setup instructions](agent-install-snippet.md).

### Manually, including clipboard-only use

Apply the published plugin to the app module’s `build.gradle.kts`.

```kotlin
plugins {
    id("io.github.beyondwin.fixthis.compose") version "1.7.3"
}
```

The plugin generates a source index and adds the sidekick to debug variants.
Leave release dependencies unchanged. You can use **Copy Prompt** without
writing any MCP configuration.

## 3. Launch and check the app

Unlock the device and run the following, replacing the package with your
debug application's ID.

```bash
fixthis run --package com.example.app.debug
```

If your project uses a different install task, pass it explicitly, for
example `--install-task :mobile:installStagingDebug`. When Studio shows
**Live preview**, [write a test note](../guides/feedback-console-tour.md).

If `fixthis doctor --project-dir . --json` reports `NEEDS_INSTALL`, check
the plugin and generated metadata. Run `./gradlew fixthisSetup` or the
variant task, such as `./gradlew :app:fixthisSetupStagingDebug`. Rerun
the install verification if you configured MCP. For other states, see
[troubleshooting](../guides/troubleshooting.md).
