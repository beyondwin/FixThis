# Architecture Overview

The debug app supplies Compose semantics and screenshots. The desktop
server turns a selection and a comment into a saved annotation. Studio
can copy that annotation as Markdown or send it to an MCP queue.

[Product decisions](../product/decision-rationale.md) ·
[Project map](../guides/project-map.md) · [Console tour](../guides/feedback-console-tour.md)

## Words we use

| Term | Meaning |
| --- | --- |
| Sidekick | Debug runtime that runs inside the Compose app |
| Bridge | Local socket between the desktop tools and the app |
| Console / Studio | Local browser UI at `127.0.0.1` |
| Annotation | One comment plus a selected UI target |
| Handoff | The Markdown/JSON packet an agent reads |
| Copy Prompt | Persist written drafts and copy compact Markdown |
| Save to MCP | Send written notes to a local agent queue |
| Source index | Generated map from composables to files |
| Source candidates | Ranked files to check against the captured UI |
| Target evidence | What was selected: bounds, labels, occurrence |
| Runtime evidence | Optional logcat / memory / frame snapshot |
| Session | One console working set under `.fixthis/` |

On disk and in MCP JSON, annotations are still stored as `items`. That name
is a compatibility contract. See
[ADR-0003](adr/0003-feedback-item-to-annotation-naming.md).

The in-app overlay module is gone. Selection and comments live in the desktop
console. The Android app only shows connection status.

## Who owns what

| Piece | Owner | Must not |
| --- | --- | --- |
| Connection status pill | Android sidekick | Host HTTP, MCP, or the console |
| Selection, comments, handoff | Desktop console | Live inside the Android app |
| HTTP, MCP, `.fixthis/` | `:fixthis-mcp` | Import Android UI |
| Scoring, matching, redaction | `:fixthis-compose-core` | Know MCP, CLI, or `.fixthis/` paths |
| ADB and CLI commands | `:fixthis-cli` | Own browser DOM |
| Debug wiring and source index | Gradle plugin | Talk to a running device |

## Scope

- Jetpack Compose debug builds only.
- Sidekick auto-installs through AndroidX Startup.
- In-process Compose semantics. No AccessibilityService.
- Local ADB + app-local socket bridge.
- The Android indicator reflects the browser heartbeat.
- Source candidates are best-effort from a Gradle source index.
- Screenshots are not auto-redacted. Review before sharing.

## Module Map

```text
:app                         sample/ validation app
:fixthis-compose-core        pure Kotlin domain
:fixthis-compose-sidekick    debug runtime inside the target app
fixthis-gradle-plugin/       debug wiring and source-index generation
:fixthis-cli                 desktop CLI and ADB bridge client
:fixthis-mcp                 MCP server, session store, local console
```

### `:fixthis-compose-core`

Pure Kotlin. No MCP, CLI, Android UI, or `.fixthis/` layout.

- Source matching, target evidence, and target reliability.
- Shared contract models for nodes, bounds, and source candidates.
- Screen fingerprints.
- `DetailMode`. It only changes Markdown density. MCP renders the Markdown.
- Redaction policy for editable / password semantics text.

The annotation, snapshot, and session domain models, their use cases,
`NodeSelector`, and the core Markdown and JSON formatters are deprecated.
FixThis does not use them. The next major version removes them.

### `:fixthis-compose-sidekick`

Runs inside the target debug app.

- `FixThis.install(application)` starts only in debuggable apps.
- AndroidX Startup entry: `FixThisInitializer`.
- Semantics inspection, screenshot cache, `BridgeServer` on a localabstract
  socket (`status`, `inspectCurrentScreen`, `captureScreenSnapshot`,
  `readSourceIndex`, `verifyUiChange`, `readScreenshot`, `performNavigation`).
- The status indicator reads `FixThis console connected` after a recent
  authorized browser heartbeat and `FixThis console waiting` otherwise.
- Lifecycle callbacks track the resumed activity even if the bridge starts
  later. Destroying a previous activity preserves the current reference.
- Availability fields drive the console blocked overlay: screen off, locked,
  backgrounded, PiP.

See [ADR 2026-05-14](adr/2026-05-14-bridge-server-concurrency.md) for the
lifecycle mutex.

### `fixthis-gradle-plugin`

Plugin id: `io.github.beyondwin.fixthis.compose`. Debug variants only.

Generates:

```text
build/generated/fixthis/<variant>/assets/fixthis/fixthis-source-index.json
build/generated/fixthis/<variant>/assets/fixthis/fixthis-build-info.json
```

```kotlin
fixthis {
    enabled.set(true)
    runtimeVersion.set("1.7.3")
    addDebugRuntime.set(true)
    generateSourceIndex.set(true)
    generateProjectMetadata.set(true)
    includeScreenshots.set(true)
    redactEditableText.set(true)
}
```

With `includeScreenshots.set(false)` the plugin packages a debug-only
opt-out marker even if both generation options are disabled. The sidekick
also honors older build metadata with screenshots disabled.
`redactEditableText` is metadata only. Runtime redaction stays enabled.

### `:fixthis-cli`

`status`, `run`, `doctor`, `init`, `install-agent`, `setup`, `mcp`,
`console`, `clean`, `version`.

Package resolution: `--package`, then `.fixthis/project.json`, then a unique
Gradle `applicationId`. Fail if none or more than one.

### `:fixthis-mcp`

MCP stdio server plus `127.0.0.1` HTTP console.

- Session façade: `FeedbackSessionService`.
- Persisted JSON field names (`items`, `screens`, `itemId`, `screenId`,
  `targetEvidence`, `targetReliability`) are compatibility contracts.
- Event log + snapshot under `.fixthis/feedback-sessions/<id>/`.
  `index.json` is a derived cache.
- `/api/events` SSE is primary. Polling is fallback.

MCP tools cover device inspection, console/session access, feedback
read/claim/verify/resolve, and bounded runtime evidence collection. The
[MCP tool reference](../reference/mcp-tools.md#tools) owns the tool list and
argument contracts, including optional verification receipts.

Resources: `fixthis://session/current`, `fixthis://screen/current`,
`fixthis://screenshot/latest/full.png`, `fixthis://screenshot/latest/crop.png`,
`fixthis://source-index`.

`BridgeProtocol.VERSION` is `1.3`.

### `:app` (`sample/`)

Gradle path `:app`, sources under `sample/`. Package
`io.github.beyondwin.fixthis.sample`. The five tabs are Home, Queue, Project,
Review and Diagnostics. The [sample walkthrough](../getting-started/try-the-sample.md)
distinguishes interactive controls from static selection targets.

## Runtime Flow

```mermaid
flowchart TD
    A["Debug Compose app starts"] --> B["AndroidX Startup runs FixThisInitializer"]
    B --> C["FixThis.install registers ActivityLifecycleCallbacks"]
    C --> D["BridgeServer starts"]
    D --> E["Session token written to files/fixthis/session.json"]
    F["CLI or MCP request"] --> G["BridgeClient reads token with adb run-as"]
    G --> H["adb forward to localabstract:fixthis_<package>"]
    H --> I["BridgeServer validates token and method"]
    I --> J["Inspect / screenshot / navigate / source index"]
```

## Console Flow

```mermaid
flowchart TD
    A["fixthis_open_feedback_console or fixthis console"] --> B["MCP starts local HTTP console"]
    B --> C["Connection card reaches Ready"]
    C --> D["Live preview"]
    D --> E["Annotate freezes preview"]
    E --> F["Select node or area, write comments"]
    F --> G["Copy Prompt saves drafts and copies Markdown"]
    G --> H["Reviewer pastes the prompt into chat"]
    F --> I["Save to MCP queues a batch"]
    I --> J["Agent reads, claims, edits, verifies and resolves"]
```

Preview frames live under `.fixthis/preview-cache/`. Saved evidence lives
under `.fixthis/feedback-sessions/<session-id>/`. Optional diagnostics
are collected by the desktop CLI over ADB.

## Local Files

App-private:

```text
files/fixthis/session.json
cache/fixthis/<yyyy-MM-dd>/<annotation-id>-full.png
cache/fixthis/<yyyy-MM-dd>/<annotation-id>-crop.png
```

Project-local:

```text
.fixthis/project.json
.fixthis/feedback-sessions/<session-id>/
.fixthis/preview-cache/<session-id>/<preview-id>/
.fixthis/runtime-evidence/<session-id>/<capture-id>/
```

`.gitignore` ignores the whole `.fixthis` directory.

## Dev Commands

```bash
./gradlew :app:assembleDebug
./gradlew :fixthis-cli:installDist :fixthis-mcp:installDist
fixthis-cli/build/install/fixthis/bin/fixthis run --package io.github.beyondwin.fixthis.sample
```

Android instrumentation needs an unlocked interactive emulator or device. A
physical device can report `device` in ADB while a lockscreen still blocks
Compose discovery. See
[Troubleshooting](../guides/troubleshooting.md#connected-test-says-no-compose-hierarchies-found).

## Read Next

1. [Project map](../guides/project-map.md) — modules, task routes, boundaries, checks
2. [ADRs](adr/README.md) — decisions that still constrain the code
3. [MCP tools](../reference/mcp-tools.md)
4. [README](../../README.md)
