# A tour of FixThis Studio

Studio follows the system theme. **History** holds sessions and device
controls, the center shows the Android screen, and **Annotations** holds
your notes. The header follows **Connect → Preview → Annotate → Handoff**.

![Studio in light mode with a pin on the Home screen and the corresponding comment open](../assets/fixthis-studio-hero.png)

## Open it

From a configured MCP client, call `fixthis_open_feedback_console`.
From a terminal, run `fixthis console --package <applicationId>`. If you
still need to install the app, start with the [sample walkthrough](../getting-started/try-the-sample.md).

Studio opens on `127.0.0.1`. Keep the URL private. It grants access to the
local console.

## Connect a device

1. Check that `adb devices` shows the device as `device` and unlock it.
2. Select it below **History**. Choose **Start** if prompted.
3. Wait for **Live preview**. On the device, **FixThis console connected**
   indicates recent contact with the browser.

If the app is in the background, bring it forward with **Open app**.
Use **Reconnect** after losing the bridge or **Retry capture** if only the
image is missing. **Forget device** clears the selection in FixThis.
Your notes stay in the session.

## Select mode

Click the live preview to navigate the app. A saved screen or stale frame
cannot send taps. If the screen is locked, off or in picture-in-picture,
follow the message on the canvas to restore interaction.

The bridge sends fresh frames as the app changes. If the event stream drops,
Studio uses **Settings → Preview interval**. Choose Manual, 1s (the default),
2s or 5s.

## Annotate mode

Choose **Annotate** or press **A** outside a text field. Studio freezes the
frame and shows **Frozen for annotation**. You can now select a target
without activating the control in the app.

- **Click a component** to anchor a note to a Compose node. Check its label,
  bounds and occurrence if the same control appears more than once.
- **Drag a rectangle** for a gap, chart or native AndroidView. A region
  records the selected pixels and screen context. It cannot identify the
  source of the pixels on its own.

Type the change in **Comment**. Add another note on the same frame to
share one screenshot. A numbered pin opens its note. If the pins overlap,
choose **+N** to see the rest. Zooming leaves the original bounds intact.

If you rotate the device or navigate away before saving, compare the frozen
frame with the current screen. Recapture to update it, keep the old frame
only if it still illustrates the request, or cancel to keep editing.

## Hand off

Check the ready count next to the handoff buttons. Only notes with text
are included.

| Action | Written notes | Empty pins |
| --- | --- | --- |
| **Copy Prompt** | Saves drafts and copies Markdown. Paste it into your chat. | Stay in this browser |
| **Save to MCP** | Sends a local batch that an agent can claim. | Cleared when the batch succeeds |

If clipboard access fails, copy the text from the dialog. A manual copy
leaves the handoff timestamp unchanged. If sending fails after the notes
were saved, retry the handoff with those notes.

New sessions default to **Auto** under **Settings → Runtime diagnostics policy**.
**Save to MCP** then collects a limited set of Android logs, memory and frame
data. **Manual** lets you capture diagnostics from a saved note. **Off**
disables collection in Studio. **Copy Prompt** never starts collection.
A partial diagnostics result can accompany a successful handoff.

## Revisit a note

![History showing two saved draft notes on one screenshot, with pin 1 selected](../assets/fixthis-studio-history.png)

Open the session in **History** and select the note. **Saved screen** shows
the original frame. Review the target details, source suggestions, agent
questions and any linked verification result. Copied notes can still read
**Draft**. The open count includes work in progress.

Under **Source location**, choose the shared component definition to inspect
all uses, or a call site to inspect one screen. Check the suggested file
and line, then click **Open in Android Studio**. When only one location has
high confidence and no other location is listed, it is preselected.

FixThis checks common Android Studio installations under `/Applications`,
`/opt/android-studio` and `C:\Program Files\Android`. For a different
installation, set `FIXTHIS_STUDIO_EXECUTABLE` to the absolute path of the
Android Studio launcher before starting the desktop server. If it cannot
open the file, the suggested location stays visible for manual navigation.

When both saved images match in size and verification recognizes the screen
and target, drag across the image or use the slider's arrow keys. **Before**
is on the left and **After** on the right. Each outline follows its own
frame. Use the links to open the full images separately.

After a reload, choose **Resume draft** if available. **Recapture** maps the
pins onto a new frame. **Cancel** keeps the draft for later, and **Review draft** reopens the dialog.

## Smaller screens and keyboard controls

At 1060 CSS pixels or less, open **History** to switch sessions or devices.
At 780 or less, **Annotations** opens a second drawer. Press **Escape** or
click the backdrop to close a drawer. Only one drawer opens at a time.

Use **Tab** to reach a pin and **Enter** or **Space** to open it. Outside
an input, use **Ctrl+Z** or **⌘Z** to undo a draft change and add **Shift**
to redo it. Drawing a new region requires a pointer.

[Connect your agent](../getting-started/connect-your-agent.md) ·
[Troubleshooting](troubleshooting.md) · [Console contract](../reference/feedback-console-contract.md)
