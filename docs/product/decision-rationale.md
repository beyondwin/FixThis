# Why FixThis works this way

## Keep annotation on the desktop

Selecting a button on the device could trigger the very action a reviewer
wants to discuss. Studio separates navigation from annotation. **Select**
sends taps to the app. **Annotate** freezes the preview so the reviewer
can mark several targets on one screen.

The app displays **FixThis console waiting** or **FixThis console connected**.
The desktop server owns the editor, history and agent queue. See the
[overlay decision](../architecture/adr/0005-overlay-mode-state-machine.md)
and [module boundaries](../architecture/overview.md#who-owns-what).

## Use Compose semantics

Labels, roles and bounds let a reviewer start without adding tags. A
`testTag` such as `comp:PriceCard:compact` can help distinguish similar
elements. Inside an AndroidView or WebView, a screenshot may be the only
reliable evidence. The agent gets a warning when ownership is uncertain.

## Show several source candidates

The selected label might come from a shared button, a string resource or
the screen that calls the button. FixThis ranks up to three candidates and
includes the evidence behind them. Check the margin between close matches
and the suggested edit location before changing a shared component.
[How source matching works](../reference/source-matching.md).

## Limit access to the debug app

The sidekick runs inside a debuggable host and reads that app’s Compose
tree without an AccessibilityService. ADB connects the desktop tools to
the app. The console listens on loopback. Screenshots and logs can contain
sensitive data, so the reviewer controls what to share.
[Privacy and storage](../reference/privacy.md).

## Support both clipboard and queue workflows

Markdown works in a chat. A local MCP queue adds stable IDs, claim status,
questions and verification results. Both use the same server-side prompt
renderer. [How the prompt is assembled](../design/handoff-prompt-rationale.md).
