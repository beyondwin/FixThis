# Roadmap

Use the [release notes](../releases/README.md) to check what a published
version contains. The items under consideration have no release date.

## Available in v1.5.0

- Select a Compose component or a visual area in a debug app. Review the
  screenshot and likely source files before sharing feedback.
- Copy a prompt or send a batch to the local MCP queue for an agent to
  read, claim and resolve.
- On **Save to MCP**, collect a limited set of Android diagnostics using
  host ADB. Choose Auto, Manual or Off for each session. **Copy Prompt**
  never starts collection.

## On main, awaiting release

- **Point** updates the desktop workspace, pin placement, compact drawers,
  theme support, sample app and connection indicator.
- **Verification receipts** let an agent check a claimed item against its
  saved screen with `text_present`, `text_absent` or `target_present`.
  The agent can link a compatible result when resolving the note.

See [unreleased changes](../releases/unreleased.md) for details.

## Under consideration

- Improve source suggestions when a shared component takes its styling
  or copy from a caller.
- Give agents more context near AndroidView and WebView boundaries while
  preserving uncertainty about who rendered the pixels.
- Measure use of the [polling fallback](../architecture/console-state-sync-design.md)
  before considering its removal.
- Support more MCP clients in the setup commands.

## Scope

The current focus is local feedback on Compose debug builds. Production
feedback collection, cloud review, other UI frameworks and automatic code
editing inside FixThis are outside that scope.

[Contributing](../../CONTRIBUTING.md) · [Release readiness](../contributing/release-readiness.md)
