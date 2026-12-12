# Feedback Console Tour

Walkthrough of FixThis Studio: connect a device, annotate, hand off.

The console is loopback-only. See [Privacy](../reference/privacy.md) and
[Security](../../SECURITY.md).

## Open it

From a configured agent:

```
fixthis_open_feedback_console
```

Or:

```bash
fixthis console --package <applicationId>
```

It opens at `http://127.0.0.1:<port>`.

Studio follows the system light or dark theme. History and device controls
sit on the left, the preview in the center, and Annotations on the right.
The header tracks **Connect → Preview → Annotate → Handoff** and shows how
many annotations are ready for **Copy Prompt** or **Save to MCP**.

On smaller screens, use **History** to reach the device picker, session
actions, and settings. **Annotations** opens the editor on phone-sized
screens. Press Escape or click the shaded background to close a drawer.
The current session and text stay in place.

## Connect a device

1. `adb devices` shows the target as `device`.
2. Pick it in the Android device selector below History.
3. Click **Start**. FixThis launches the debug app and attaches the bridge.

If it fails, the recovery card offers **Choose device**, **Open app**,
**Reconnect**, or **Try again**. Drafts and the last preview stay visible.
After reinstalling an app, Android can start its bridge before opening a
screen. Choose **Open app** to bring the debug app to the foreground.
If the screenshot is missing, use **Retry capture**. **Forget device**
clears only the FixThis selection.

If the device is blocked (screen off, locked, backgrounded, PiP, no Compose
UI), the canvas shows a per-cause overlay and input waits until the cause
clears.

## Select mode

Default after connect. Click **Live preview** content to navigate the debug
app. The bridge pushes new frames. If the event stream goes offline,
**Settings → Preview interval** controls fallback updates. Select Manual,
1s (default), 2s, or 5s. A saved or stale frame cannot send a tap.

## Annotate mode

Click **Annotate**. The preview freezes. The frame badge names the state:
`Live preview`, `Frozen for annotation`, `Saved screen`, `Stale frame`,
`No screenshot`, or `Interaction blocked`.

If the app rotates, changes window mode, or leaves the screen before save,
FixThis asks to re-capture, force-save, or cancel.

## Select a target

**Click** pins the closest Compose node. Inspector shows composable name,
labels, bounds, `instance i/N`, and top-3 source candidates.

**Drag** draws a visual area for empty space, gaps, or AndroidView pixels.
Area selections keep activity / screen metadata, not source candidates.

## Write a comment

A numbered marker appears, the detail editor opens, and a pending row is
added. Type the change. Multiple annotations on one freeze share one
screenshot. Draft numbers stay in sync until save; persisted numbers stay
stable. Use the numbered buttons beside the screenshot or the list to
reopen a note. A **+N** button opens the remaining targets when they do
not fit. Dragging a new area requires a pointer.

After a reload, choose **Resume draft** when available, recapture, discard,
or cancel. If you cancel, **Review draft** reopens the choices. The
browser keeps drafts local until you choose a save or handoff action.

## Hand off

The readiness summary sits near **Copy Prompt** and **Save to MCP**. It
explains empty, draft-only, ready-to-copy, and ready-to-save. Only written
comments persist. Copy Prompt keeps leftover pins in the browser draft. Save
to MCP removes them after it creates the batch. If clipboard access fails,
select and copy the prompt in the dialog. A manual copy does not update
the handoff timestamp.

New sessions use **Auto** diagnostics on Save to MCP. Switch to Manual or Off
if you do not want that. Copy Prompt never starts collection.

Open the session in **History**, then choose a saved annotation to check
its original screen, agent questions, and any linked verification result.
The open count includes work in progress. Choose **Annotate** to continue.

## Next

- [Connect your agent](../getting-started/connect-your-agent.md)
- [Working with agents](agents.md)
- [Troubleshooting](troubleshooting.md)
- [Console contract](../reference/feedback-console-contract.md)
