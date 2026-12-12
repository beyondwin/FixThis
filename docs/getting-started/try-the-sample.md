# Try the Android sample

Use the bundled app to send your first note. The sample runs on a device or
emulator and Studio opens in a desktop browser. For a quick look without an
Android SDK, open the [Point design prototype](https://fixthis-demo.vercel.app/).

## Prerequisites

| Requirement | Version |
| --- | --- |
| JDK | 21 |
| Android `targetSdk` / `compileSdk` | 34 |
| Android `minSdk` | 23 (Android 6.0) |

Install Android SDK Platform 34 and put Android SDK Platform-Tools on
`PATH`. Unlock one device or emulator and confirm that `adb devices` lists
it as `device`. **Copy Prompt** works without an MCP client.

See the [compatibility matrix](../reference/compatibility.md) for the Gradle,
Kotlin and Compose versions used by this checkout.

## Run the sample

```bash
git clone https://github.com/beyondwin/FixThis.git
cd FixThis
./gradlew :fixthis-cli:installDist :fixthis-mcp:installDist
fixthis-cli/build/install/fixthis/bin/fixthis run --package io.github.beyondwin.fixthis.sample
```

If you already have the repository, start with the Gradle command at its root.
`fixthis run` runs `:app:installDebug`, launches the sample and opens Studio at
`http://127.0.0.1:<port>`. The sample lives in `sample/` and its Gradle path
is `:app`.

## Try a label and a gap

1. Wait for **Live preview** on the Home screen. Choose **Annotate**.
2. Click **Open feedback** above the number 28. In the editor, type
   “Rename this label to Open issues.”
3. Drag across the space between the chart and the row of counts. Type
   “Add a little more space above these counts.”
4. Choose **Copy Prompt**. Paste into a text editor and compare the two
   notes. Both refer to the same screen. The first can include a Compose
   target and source candidates. The second records a rectangle.
5. Open **History** and select the session to revisit the saved screen.
   To try the agent queue, [connect your client](connect-your-agent.md)
   and use **Save to MCP**.

## Explore the five tabs

Use the bottom tabs on the device or click them in **Select** mode.
At large font sizes, scroll the tab row sideways.

| Tab | What to try |
| --- | --- |
| Home | Select a count, then draw a region over the chart. |
| Queue | Scroll the list and select **Assign** on two different cards. Compare the instance hints. |
| Project | Open the actions menu or the confirmation dialog and capture the new window. |
| Review | Change severity and inspect the masked token field. Use dummy text only. |
| Diagnostics | Select the native AndroidView region and check the warning about source confidence. |

This is a test app with sample data. **Refresh**, **Open queue**, the Queue
filters and **Assign** make useful selection targets. They do not fetch data,
navigate or update real issues. Use the **Queue** tab to change screens.

If Studio cannot connect, run the following from the same checkout and
[look up the reported state](../guides/troubleshooting.md#first-run-readiness-states).

```bash
fixthis-cli/build/install/fixthis/bin/fixthis doctor --package io.github.beyondwin.fixthis.sample --json
```
