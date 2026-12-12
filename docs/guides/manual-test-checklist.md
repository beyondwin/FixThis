# Check a Studio change by hand

Start with the [sample app](../getting-started/try-the-sample.md) and
two sessions in **History**. Use dummy text. Record the device, viewport,
theme and any step where the observed behavior differs from the expectation.

## Drafts and recovery

1. Select a target and switch sessions without typing. Check for the discard
   notice. Reload the first session and confirm it has no recovery prompt.
2. Type a note, reload and accept the browser warning if it appears.
   Cancel recovery, reopen **Review draft**, then choose **Resume draft**.
   Check the original text, pin and frame.
3. Go back from a new empty selection, a written draft and an unchanged saved
   note. Expect a discard notice, a save or discard choice with Cancel, and
   an immediate return to the list, respectively.
4. Disconnect with an unsaved note. Check for one blocking message on the
   canvas and a preserved-draft notice. Reconnect and check that the overlay
   clears, the connection recovers once and the note remains editable.

## Selection and handoff

1. Pin a component and drag a region. Zoom the preview and reopen each pin.
   Check the note numbers and bounds. Add nearby pins until **+N** appears
   and open a hidden note.
2. Leave a third pin empty. **Copy Prompt** should copy two notes, preserve
   the empty pin and leave the written notes as drafts. Verify that denying
   clipboard access opens the manual copy dialog.
3. With a fresh batch, choose **Save to MCP**. Check for two sent notes,
   one shared screen and no leftover empty pin. Check diagnostics separately.
4. Reopen the session from **History**. Confirm the saved frame, numbers,
   comments and any linked verification receipt.

## Layout and input

- Check both sides of 1060 px and 780 px. Open each drawer, press Escape,
  and verify that a partially written note survives.
- Switch between light and dark themes. The captured app image should
  retain its original colors.
- Use the keyboard to open a pin. Type while a preview update arrives.
  Check the cursor position, focus and text composition.
- On Android, navigate all five tabs with a large font. Check that the
  status indicator leaves the underlying app controls usable.

See the [console contract](../reference/feedback-console-contract.md) for the
stored fields and the [connected tests](../contributing/connected-tests.md)
for automated coverage.
