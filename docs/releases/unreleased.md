# Unreleased changes

This page tracks work after v1.6.0. It is not a tagged release.

See [FixThis v1.6.0](v1.6.0.md) for the latest release and the
[changelog](../../CHANGELOG.md#unreleased) for subsequent changes.

For v0.6 and later features, keep release claims tied to fresh
[verification evidence](../contributing/release-readiness.md).

## Changes

- **MCP tool descriptions.** Descriptions now state what each tool returns
  and saves, its defaults and its limits. `fixthis_get_current_screen` says
  that `includeScreenshot`, `includeSemantics` and `maxNodes` have no effect.
  Tool names, arguments and behavior are unchanged.
- **Plugin skills.** Skill descriptions say when to use each workflow. The
  install skill previews changes and waits for `readyForMcpTooling`. The
  evidence skill collects with `fixthis_collect_runtime_evidence` first.
- **Resolving feedback.** Agents resolve an item only when the user asks.
  The Copy Prompt footer now reads `on_user_request:` instead of `on_complete:`.
- **Navigation and resolve arguments.** `action`, `direction` and `status`
  list their accepted values in the tool schema.
- **Cursor restart.** `install-agent --json` now reports `restartRequired`
  when only Cursor config is written, and setup messages name Cursor.
