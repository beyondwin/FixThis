# FixThis Project Map

Start with the [architecture overview](../architecture/overview.md) for
the runtime flow or [work routes](#work-routes) for task-specific files and
checks. The [maintainer guide](fullstack-tooling-handover.md)
covers local setup and [reference docs](../index.md#reference-contracts)
describe the CLI, bridge and stored data.

## Source Of Truth

When sources disagree, use this order:

1. Current code and its tests.
2. `docs/reference/*` contracts.
3. [ADRs](../architecture/adr/README.md).
4. Guides, the architecture overview, and product pages.
5. `docs/specs/*`, `docs/plans/*`, and Git history. They explain past work and
   are not contracts. Tagged `docs/releases/vX.Y.Z.md` notes are frozen.

Code that breaks a public contract may be a defect. Decide that before you
change the contract.

## Runtime Flow

```mermaid
flowchart TD
    A["Debug Compose app starts"] --> B["Sidekick installs through AndroidX Startup"]
    B --> C["App-side BridgeServer on localabstract socket"]
    D["Desktop CLI or MCP"] --> E["ADB reads session token and forwards localhost"]
    E --> C
    C --> F["Inspect semantics, screenshot, source index, or navigate"]
    F --> G["Studio displays the preview and numbered pins"]
    G --> H["Copy Prompt saves drafts and copies Markdown"]
    G --> I["Save to MCP sends a local batch"]
    I --> J["Agent reads, claims, edits, verifies and resolves"]
```

The Android app does not host MCP or HTTP. Desktop `fixthis-mcp` owns the
local HTTP console, MCP tools, session store, and `.fixthis/feedback-sessions/`.

## Module Map

| Module | Responsibility | Must not depend on | Start with | Focused checks |
| --- | --- | --- | --- | --- |
| `:app` (`sample/`) | Validation sample | External-app-only shortcuts | `sample/src/main/java/io/github/beyondwin/fixthis/sample/FixThisStudioApp.kt` | `./gradlew :app:assembleDebug` |
| `:fixthis-compose-core` | Pure Kotlin domain: selection, source matching, target evidence, formatter, redaction | Android UI, MCP, CLI, browser DTOs, `.fixthis/` paths | `fixthis-compose-core/src/main/kotlin/io/github/beyondwin/fixthis/compose/core/source/SourceMatcher.kt` | `./gradlew :fixthis-compose-core:test --no-daemon` |
| `:fixthis-compose-sidekick` | Debug runtime: startup, lifecycle, semantics, screenshot, local socket | MCP storage, desktop console, browser DOM | `fixthis-compose-sidekick/src/main/kotlin/io/github/beyondwin/fixthis/compose/sidekick/bridge/BridgeServer.kt` | `./gradlew :fixthis-compose-sidekick:testDebugUnitTest --no-daemon` |
| `fixthis-gradle-plugin` | Debug variant wiring and source-index generation | Device state, MCP queue, browser session | `fixthis-gradle-plugin/src/main/kotlin/io/github/beyondwin/fixthis/gradle/FixThisGradlePlugin.kt` | `./gradlew :fixthis-gradle-plugin:test --no-daemon` |
| `:fixthis-cli` | Desktop commands, ADB bridge client | Browser DOM or MCP internals | `fixthis-cli/src/main/kotlin/io/github/beyondwin/fixthis/cli/Main.kt` | `./gradlew :fixthis-cli:test --no-daemon` |
| `:fixthis-mcp` | MCP stdio server, console, session store, handoff, queue | Android-only APIs | `fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/session/FeedbackSessionService.kt` | `./gradlew :fixthis-mcp:test --no-daemon` |

## Point UI

- Edit the Studio shell in `fixthis-mcp/src/main/resources/console/index.html`.
  The drawer and pin logic lives in `fixthis-mcp/src/main/console/presentation/`
  in `studioPanels.js` and `pinRail.js`. Use the
  [bundle pipeline](../reference/feedback-console-contract.md#bundle-pipeline)
  to rebuild generated assets.
- Start with `FixThisStudioApp.kt` for the five sample tabs and
  `FixThisConnectionStatusHostLayout.kt` for the host app indicator.
  Check the [console tour](feedback-console-tour.md) and
  [manual checklist](manual-test-checklist.md) when changing these screens.

## Work Routes

`npm run agent:route -- --changed --json` lists the routes for your changes,
including uncommitted work. `--help` lists tasks and aliases, and
`--task sample` selects one. Run the returned commands separately.

The [registry](../../scripts/agent-route-registry.mjs) is the source of this
table. After editing it, run `npm run docs:routes`.

<!-- routes:start -->
| Work | Read first | Start in | Boundary | Focused checks |
| --- | --- | --- | --- | --- |
| Source matching and target reliability<br>`--task core-source` | `docs/reference/source-matching.md`, `docs/reference/output-schema.md` | `fixthis-compose-core/src/main/kotlin/io/github/beyondwin/fixthis/compose/core/source/SourceMatcher.kt`, `fixthis-compose-core/src/main/kotlin/io/github/beyondwin/fixthis/compose/core/target/TargetReliabilityCalculator.kt` | Keep scoring pure. Do not move MCP DTOs or `.fixthis/` storage into `compose-core`. | `./gradlew :fixthis-compose-core:apiCheck :fixthis-compose-core:test --no-daemon`, `npm run source-matching:fixtures:test` |
| MCP tools, sessions, persistence, and queue<br>`--task mcp-session` | `docs/reference/output-schema.md`, `docs/reference/mcp-tools.md`, `docs/architecture/adr/0008-session-package-decomposition.md` | `fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/session/FeedbackSessionService.kt`, `fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/session/lifecycle/store/FeedbackSessionStore.kt`, `fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/tools/McpToolRegistry.kt` | Keep persisted JSON names and the ADR-0008 package direction. A new `session` dependency needs a rule and an ADR update. | `./gradlew :fixthis-compose-core:test --tests '*TargetEvidenceModelTest' --tests '*SourceCandidateSerializationTest' --no-daemon`, `./gradlew :fixthis-mcp:test --tests '*FeedbackSessionStoreTest' --tests '*FeedbackSessionService*' --no-daemon`, `./gradlew :fixthis-mcp:test --tests '*architecture*' --no-daemon` |
| Copy Prompt and agent handoff output<br>`--task handoff` | `docs/reference/feedback-console-contract.md`, `docs/design/handoff-prompt-rationale.md`, `docs/reference/output-schema.md` | `fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/session/handoff/CompactHandoffRenderer.kt`, `fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/session/handoff/FeedbackQueueFormatter.kt` | Keep JSON complete and Markdown compact. Copy Prompt and Save to MCP share one format. | `npm run handoff:eval:test`, `./gradlew :fixthis-mcp:test --tests '*Handoff*' --no-daemon` |
| Studio console and state sync<br>`--task console` | `docs/reference/feedback-console-contract.md`, `docs/architecture/console-state-sync-design.md` | `fixthis-mcp/src/main/console/consoleApp.js`, `fixthis-mcp/src/main/console/events.js`, `fixthis-mcp/src/main/console/state.js`, `fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/console/FeedbackConsoleServer.kt` | Keep `/api/events` primary and polling as the fallback. Change browser DTOs together with route tests and the contract. | `npm run console:test:fast`, `node scripts/build-console-assets.mjs --check`, `./gradlew :fixthis-mcp:test --tests '*console*' --no-daemon` |
| CLI setup and external app installation<br>`--task cli-setup` | `docs/reference/cli.md`, `docs/reference/agent-setup-schema.md`, `docs/getting-started/add-to-your-app.md` | `fixthis-cli/src/main/kotlin/io/github/beyondwin/fixthis/cli/commands/SetupCommand.kt`, `fixthis-cli/src/main/kotlin/io/github/beyondwin/fixthis/cli/commands/DoctorCommand.kt` | Keep CLI help, docs, and the install-agent JSON schema aligned. Setup reports must show required user action. | `./gradlew :fixthis-cli:test --no-daemon`, `bash scripts/check-docs-cli-surface.sh`, `npm run docs:agent-bootstrap:test` |
| Runtime evidence and diagnostics policy<br>`--task runtime-evidence` | `docs/reference/mcp-tools.md`, `docs/reference/output-schema.md`, `docs/reference/privacy.md` | `fixthis-cli/src/main/kotlin/io/github/beyondwin/fixthis/cli/runtime/AndroidRuntimeEvidenceCollector.kt`, `fixthis-mcp/src/main/kotlin/io/github/beyondwin/fixthis/mcp/session/runtime/RuntimeEvidenceCaptureCoordinator.kt`, `fixthis-mcp/src/main/console/runtimeEvidence.js` | Keep collection bounded and local. Never report deferred evidence as a pass. | `npm run runtime-evidence:smoke:test`, `npm run runtime-evidence:smoke -- --strict`; on a device, `npm run android:proof -- --strict` |
| Sample app<br>`--task sample` | `docs/getting-started/try-the-sample.md`, `docs/contributing/connected-tests.md` | `sample/src/main/java/io/github/beyondwin/fixthis/sample/FixThisStudioApp.kt`, `sample/src/androidTest/java/io/github/beyondwin/fixthis/sample/SampleAppSmokeTest.kt` | The sample validates FixThis. Do not add shortcuts that external apps cannot use. The focused check only builds the APKs. | `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon` |
| Android bridge and sidekick<br>`--task android-runtime` | `docs/reference/bridge-protocol.md`, `docs/architecture/overview.md`, `docs/guides/troubleshooting.md` | `fixthis-compose-sidekick/src/main/kotlin/io/github/beyondwin/fixthis/compose/sidekick/bridge/BridgeServer.kt`, `fixthis-cli/src/main/kotlin/io/github/beyondwin/fixthis/cli/BridgeClient.kt` | Debug builds only. Change both ends of the bridge together and keep changes additive when possible. | `./gradlew :fixthis-compose-sidekick:testDebugUnitTest :fixthis-cli:test --no-daemon`; on a device, `npm run android:proof -- --strict` |
| Android toolchain<br>`--task android-toolchain` | `docs/reference/compatibility.md` | `gradle/libs.versions.toml`, `settings.gradle.kts`, `.github/workflows/nightly-compat.yml` | Keep the version catalog, compatibility docs, and nightly matrix equal. | `npm run release:compat:test` |
| Gradle plugin and source index<br>`--task gradle-plugin` | `docs/reference/source-matching.md`, `docs/reference/compatibility.md` | `fixthis-gradle-plugin/src/main/kotlin/io/github/beyondwin/fixthis/gradle/FixThisGradlePlugin.kt`, `fixthis-gradle-plugin/src/main/kotlin/io/github/beyondwin/fixthis/gradle/source/KotlinSourceScanner.kt` | Wire debug variants only. Keep generated assets in build output and device state out of the plugin. | `./gradlew :fixthis-gradle-plugin:test --no-daemon`, `npm run source-matching:fixtures:test` |
| Release notes and readiness docs<br>`--task release-docs` | `docs/contributing/release-readiness.md`, `docs/contributing/release-process.md`, `CONTRIBUTING.md` | `scripts/check-release-readiness.mjs`, `scripts/release-drift-guard.mjs` | Tagged release notes are frozen. | `node scripts/check-release-readiness.mjs`, `npm run release:drift` |
| Release readiness and publication<br>`--task release` | `docs/contributing/release-readiness.md`, `docs/contributing/release-process.md`, `CONTRIBUTING.md` | `scripts/check-release-readiness.mjs`, `scripts/release-reality-check.mjs`, `scripts/evidence-runner.mjs`, `scripts/release-gate.mjs` | Separate pass, deferred, and admin action pending. Repository evidence cannot prove branch protection. | `npm run release:reality`, `npm run evidence:release`; on a device, `npm run android:proof -- --strict` |
| Architecture rules and ADRs<br>`--task architecture` | `docs/architecture/overview.md`, `docs/architecture/adr/README.md`, `docs/architecture/adr/0008-session-package-decomposition.md` | `fixthis-mcp/src/test/kotlin/io/github/beyondwin/fixthis/mcp/architecture/ModuleBoundaryTest.kt`, `fixthis-mcp/src/test/kotlin/io/github/beyondwin/fixthis/mcp/architecture/SessionPackageBoundaryTest.kt`, `fixthis-mcp/src/test/kotlin/io/github/beyondwin/fixthis/mcp/architecture/ArchitectureHotspotBudgetTest.kt` | Tighten a rule when a cleanup removes its exception. Write the ADR before allowing a new direction. | `./gradlew :fixthis-mcp:test --tests '*architecture*' --no-daemon`, `git diff --check` |
| Agent guidance, routing, and CI scripts<br>`--task agent-guidance` | `AGENTS.md`, `docs/guides/project-map.md` | `scripts/agent-route-registry.mjs`, `scripts/agent-task-router.mjs`, `scripts/agent-guidance-contract-test.mjs` | Do not modify `~/.codex` or project `.codex`. Keep the plugin and repository skill audiences separate. | `npm run agent:route:test`, `npm run docs:agent-guidance:test`, `npm run plugin:contract:test` |
| Documentation<br>`--task docs` | `docs/index.md`, `docs/guides/project-map.md` | `scripts/check-doc-consistency.mjs`, `scripts/agent-bootstrap-contract-test.mjs`, `scripts/fixthis-plugin-contract-test.mjs` | Reference pages describe current behavior. Finished plans do not stay in the repository. | `node scripts/check-doc-consistency.mjs`, `npm run docs:links:test`, `npm run docs:agent-bootstrap:test`, `npm run plugin:contract:test` |
<!-- routes:end -->

### When a boundary test fails

1. Read the failing assertion and the ADR or guide it cites.
2. Prefer removing the dependency, moving shared helpers down, or splitting the
   file.
3. If a new dependency direction is necessary, update the ADR in the same
   change as the test rule.
4. Do not raise a size budget silently. If a file shrinks, lower its budget in
   the same commit.

## Artifact Boundaries

- Do not commit `.fixthis/`. It holds sessions, screenshots, setup handoffs,
  smoke artifacts, and runtime evidence under
  `.fixthis/runtime-evidence/<session-id>/<capture-id>/`.
- Do not commit Android build outputs, fixture workspaces, or screenshots
  unless a maintained doc asks for a checked-in asset.
- After a code change, run the focused module checks, then the broader
  `CONTRIBUTING.md` or release check.
- After a docs change that mentions CLI commands or flags, run
  `bash scripts/check-docs-cli-surface.sh`.
- Runtime evidence is a host CLI/MCP capability over ADB. It does not add
  app-side Bridge methods or change Bridge protocol `1.3`.

## Next

- [Docs index](../index.md)
- [Architecture overview](../architecture/overview.md)
- [MCP tools](../reference/mcp-tools.md)
- [Output schema](../reference/output-schema.md)
- [Contributing](../../CONTRIBUTING.md)
