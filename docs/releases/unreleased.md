# Unreleased changes

This page tracks changes on `main` since v1.5.0. It is not a tagged release.
See the [changelog](../../CHANGELOG.md#unreleased) for individual changes and
the [v1.5.0 notes](v1.5.0.md) for the published version.

## Highlights

- **Source navigation.** Open a saved source hint in Android Studio.
  Choose between a shared component definition and its call sites.
- **Visual comparison.** Drag across a verification image to compare the
  selected target with its earlier position in the saved screen.
- **Studio handoff.** Review shows the selected notes and screens before
  copying or sending. Retries preserve note order. Draft conflicts keep
  local edits until you choose how to proceed. Auto skips diagnostics
  across screens and sends the selected feedback together.
- **Verification.** Repeated controls and unverifiable area assertions
  require manual review. Candidate matching reuses nearby evidence.
- **Debug builds.** Reinstalling refreshes source hints. Generation rejects
  indexes above 4 MiB and doctor reports index availability. Turning off
  screenshots prevents image capture while keeping semantics redacted.
- **Connected checks.** The Android proof restores existing display
  overrides and verifies log redaction on devices without `log -b`.
  The CLI and MCP bridge honor `ANDROID_SERIAL` when several devices are connected.
  Runtime evidence collection reduces repeated ADB queries on wireless devices
  while retaining its 2,500 ms deadline.

- **Point in Studio.** The device preview sits between History and
  Annotations. Each numbered pin opens its note. When several pins overlap,
  the selected pin stays visible and the rest open as a group. Narrow
  windows use drawers. See the [console tour](../guides/feedback-console-tour.md).
- **Android sample.** Home, Queue, Project, Review and Diagnostics now use
  the Point design. Host apps show a connection indicator. The sidekick
  also handles the first activity resuming before the bridge starts.
- **Verification receipts.** Agents can use `fixthis_verify_feedback` to
  check a claimed note against a new debug build. If the source is newer
  than the installed app, the check fails with `SOURCE_INSTALL_STALE`.
  A resolution can link the latest compatible pass or warning. Studio
  displays the result in History and on the saved note.
- **Diagnostics.** Text inside a timestamped Android log message can no
  longer be mistaken for an ADB option error during log collection.
- **Maintainer tools.** The read-only task router lists focused checks
  for the changed files. Release recovery checks the exact Gradle Plugin
  Portal version page before attempting publication again.

## Compatibility Notes

- External apps can use the [published Gradle plugin](../getting-started/add-to-your-app.md)
  and the debug sidekick from Maven Central. Use the source checkout to
  try the new console and sample together.
- The default build uses `compileSdk` 34, `minSdk` 23 and Compose BOM
  `2025.01.01`. The sample targets API 34. The BOM controls Compose UI
  test dependencies. See the [compatibility matrix](../reference/compatibility.md).
- The [bridge protocol](../reference/bridge-protocol.md) stays at `1.3`.
  Runtime diagnostics run on the desktop over ADB. Verification receipts
  add optional fields to the MCP session. Older sessions open without
  receipts, and `fixthis_verify_ui_change` keeps its existing behavior.

## Validation Surface

Before tagging the next release, run the current contributor checklist in
[`CONTRIBUTING.md`](../../CONTRIBUTING.md). The top-level local mirror is:

```bash
npm run ci:local
```

For named local evidence reports, use:

```bash
npm run evidence:fast -- --dry-run
npm run evidence:test
npm run release:drift
npm run release:gate:test
node scripts/check-release-readiness.mjs
```

Features that require connected Android proof must pass both focused and
aggregate strict validation before release notes claim them as delivered:

```bash
npm run runtime-evidence:smoke:test
npm run runtime-evidence:smoke -- --strict
npm run verification-receipt:smoke:test
npm run verification-receipt:smoke -- --strict
npm run android:proof -- --strict
npm run external-fixture:matrix -- --strict
npm run release:check
```

The focused strict run must call `fixthis_collect_runtime_evidence` and verify
artifact containment/redaction, item linkage, Auto Save-to-MCP, and restart
replay. Deferred output or generic direct logcat capture is not connected
product-path proof.

For v0.6-style claims and later feature claims, keep release notes narrowed to
evidence that has a fresh passing command result. If required product-path
evidence is missing, remove or narrow the corresponding claim before tagging.

Connected Android evidence remains local-only and is recorded through
`npm run android:proof -- --strict` plus the release-gate report. If Android SDK
or an unlocked emulator is unavailable, attach the non-strict release-gate report
and record the connected evidence as deferred with the proof report reason.
The strict release gate also verifies public tags and registries, so it becomes
a required green post-release check only after every intended channel is live.
