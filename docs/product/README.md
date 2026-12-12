# What FixThis does

A reviewer wants to move the **Assign** button on the second card in a
list. Every card uses the same composable and the same text. A file search
can find the button, but it cannot tell the developer which instance the
reviewer meant.

In FixThis Studio, the reviewer freezes the running app, selects that
button and writes a note. The agent receives the request with screen
coordinates, nearby labels and any matching source locations. The saved
screen keeps the selection visible even after the app changes.

## From a screen to a change

1. Run a Compose debug build. A small indicator shows the connection to
   the desktop console.
2. Navigate in **Select** mode, then choose **Annotate**. Click a component
   or draw a rectangle over the area you want to discuss.
3. Write one or more notes on the frozen screen. Copy a Markdown prompt
   into a chat or save the notes to the local MCP queue.
4. An agent using MCP can claim a note, change the code, check the result
   and record an outcome. Reopen the note in **History** to compare it with
   the original screen.

[Try this with the sample](../getting-started/try-the-sample.md) or
[open the Point design prototype](https://fixthis-demo.vercel.app/).

## How much can a match tell you?

A Compose node can provide a label, role, bounds and optional `testTag`.
The Gradle plugin builds an index of likely source locations. A match can
point to shared code, so check the surrounding call site before changing
every instance. A hand-drawn region is useful for spacing or graphics even
when there is no matching node.

## Scope

FixThis works with Jetpack Compose debug builds over local ADB. The
desktop server stores notes, screenshots and optional diagnostics in
`.fixthis/`. Check the screenshot before sharing it with another service.

The sidekick inspects only the host app. It cannot map Android Views,
WebView content or other UI frameworks to their source. It provides no
release runtime or hosted review service. Your chosen agent makes the edits.

[Design decisions](decision-rationale.md) · [Roadmap](roadmap.md) ·
[Source matching](../reference/source-matching.md) · [Privacy](../reference/privacy.md)
