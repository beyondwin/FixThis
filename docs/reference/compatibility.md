# Compatibility matrix

Use the pinned toolchain for new projects. Pull requests build the sample
with these versions. The [scheduled workflow](#scheduled-validation) also
tries older AGP and Kotlin versions and newer Kotlin and Compose versions.
Those builds do not block pull requests.

## Axes

| Axis                       | Tested (pinned)       | Project minimum       | Source                                 |
| -------------------------- | --------------------- | --------------------- | -------------------------------------- |
| Android Gradle Plugin      | **9.1.1**             | 9.0.0                 | `gradle/libs.versions.toml` → `agp`    |
| Kotlin Gradle Plugin       | **2.2.21**            | 2.2.0                 | `gradle/libs.versions.toml` → `kotlin` |
| Compose BOM                | **2025.01.01**        | 2025.01.01            | `gradle/libs.versions.toml` → `composeBom` |
| Compose UI test artifacts  | Managed by Compose BOM | Same as BOM          | `gradle/libs.versions.toml` → `compose-ui-test-junit4`, `compose-ui-test-manifest` |
| JDK toolchain              | **21 (Temurin)**      | 21                    | `.github/workflows/ci.yml`             |
| Android `compileSdk`       | **34**                | 34                    | `gradle/libs.versions.toml` → `androidCompileSdk` |
| Android `minSdk`           | **23**                | 23                    | `gradle/libs.versions.toml` → `androidMinSdk` |

## Rationale per axis

- **AGP 9.1.1 / min 9.0.0.** Plugin uses the AGP 9 `AndroidComponentsExtension`.
  AGP 8.x is out of scope.
- **Kotlin 2.2.21 / min 2.2.0.** Same version across core, CLI, MCP, sidekick,
  and the Gradle plugin. 2.1.x is outside the Compose-compiler / AGP window.
- **Compose BOM 2025.01.01.** Compose 1.7.x so the sidekick AAR still installs
  into `compileSdk` 34 apps. Newer Compose is the consuming app's resolution.
- **JDK 21.** AGP 9 needs 17+; this repo locks 21.
- **`minSdk` 23.** Newer APIs are runtime-guarded.
- **`compileSdk` 34.** Debug consumers on Android 14 do not have to raise
  compileSdk. Play `targetSdk` rules apply to the app, not this debug library.

## Scheduled validation

The [compatibility workflow](../../.github/workflows/nightly-compat.yml)
runs Tuesdays at 03:00 UTC and on manual dispatch. Each job runs
`:app:assembleDebug`, and a failed assembly fails the workflow. GitHub only
runs the schedule while the workflow is enabled.

| Check | Version | Gradle property |
| --- | --- | --- |
| AGP minimum | 9.0.0 | `overrideAgpVersion` |
| Kotlin minimum | 2.2.0 | `overrideKotlinVersion` |
| Newer Kotlin | 2.3.20 | `overrideKotlinVersion` |
| Newer Compose BOM | 2026.01.00 with compile SDK 35 | `overrideComposeBomVersion`, `overrideAndroidCompileSdk` |

Only the newer Compose job uses `compileSdk` 35. Its AndroidX dependencies
require API 35 to compile. The default build keeps `compileSdk` 34. Both
use `minSdk` 23 and the sample targets API 34.

The BOM controls UI test versions in the sample and sidekick. To compile
the sample and its instrumented test APK locally, run
`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon`.
Running the tests requires a [connected device](../contributing/connected-tests.md).

Before advertising a lower-bound compatibility promotion, run:

```bash
npm run checks:observation -- --require-ready nightly-compat
```

## Related

- [Bridge protocol](bridge-protocol.md) — versioning of the wire protocol
  between sidekick and the MCP server, independent of package / toolchain
  versioning.
- [CHANGELOG.md](../../CHANGELOG.md) — release notes, including
  toolchain-bump entries.
- [Release readiness](../contributing/release-readiness.md) — publishing checklist.
