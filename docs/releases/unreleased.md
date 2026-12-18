# Unreleased changes

This page tracks work after v1.6.0. It is not a tagged release.

See [FixThis v1.6.0](v1.6.0.md) for the latest release and the
[changelog](../../CHANGELOG.md#unreleased) for subsequent changes.

Keep release claims tied to fresh
[verification evidence](../contributing/release-readiness.md).

The next release is planned as **v1.7.0**, a minor release. The
`on_user_request:` footer change is agent-facing text. The
[versioning policy](../../CHANGELOG.md#versioning-policy) reserves major
versions for the Gradle plugin API, the persisted MCP JSON schema and the
CLI flags.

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
- **Toolchain.** Gradle 9.9.4, AGP 9.5.3 and Kotlin 2.4.21, which clears
  GHSA-r937-wjx7-w2jp. Published artifacts still target Kotlin 2.2, so the
  minimums for apps do not change.
