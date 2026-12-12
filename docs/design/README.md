# Design notes

[Explore the Point prototype](https://fixthis-demo.vercel.app/) or follow
the [console tour](../guides/feedback-console-tour.md) to see the running
app. The prototype uses simulated data and includes a screen switcher for
reviewing the design.

## Point in the product

- The desktop workspace keeps sessions in **History**, the device preview
  in the center and the current note beside it. On narrow screens the side
  panels open as drawers.
- Each numbered pin corresponds to a note. The selected pin stays visible
  when nearby pins collapse into a group.
- The Android sample provides five screens for testing. A host app gets
  the connection indicator only.
- The console follows the system theme independently of the device.
  Captured pixels retain their original colors.

The [original Point specifications](point/README.md) are in Korean. They
record the design baseline and implementation plan. For current behavior,
use the [console contract](../reference/feedback-console-contract.md),
[session updates](../architecture/console-state-sync-design.md) and
[manual checks](../guides/manual-test-checklist.md).

## Related decisions

- [Handoff prompt](handoff-prompt-rationale.md) explains how a selected target appears in Markdown.
- [Product decisions](../product/decision-rationale.md) cover the split between Android and desktop.
- [Architecture](../architecture/overview.md) maps those responsibilities to modules.
