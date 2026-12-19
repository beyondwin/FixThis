# Compatibility matrix

Use the pinned toolchain for new projects. The [CI workflow](../../.github/workflows/ci.yml)
builds the sample with these versions when it is run. The
[scheduled workflow](#scheduled-validation) also tries the oldest supported
AGP and Kotlin and a newer Compose BOM. Those builds do not block pull
requests.

## Axes

| Axis                       | Tested (pinned)       | Project minimum       | Source                                 |
| -------------------------- | --------------------- | --------------------- | -------------------------------------- |
| Android Gradle Plugin      | **9.5.3**             | 9.0.0                 | `gradle/libs.versions.toml` → `agp`    |
| Kotlin Gradle Plugin       | **2.4.21**            | 2.2.0                 | `gradle/libs.versions.toml` → `kotlin` |
| Compose BOM                | **2025.01.01**        | 2025.01.01            | `gradle/libs.versions.toml` → `composeBom` |
| Compose UI test artifacts  | Managed by Compose BOM | Same as BOM          | `gradle/libs.versions.toml` → `compose-ui-test-junit4`, `compose-ui-test-manifest` |
| Gradle                     | **9.9.4**             | Whatever AGP needs    | `gradle/wrapper/gradle-wrapper.properties` |
| JDK toolchain              | **21 (Temurin)**      | 21                    | `.github/workflows/ci.yml`             |
| Android `compileSdk`       | **34**                | 34                    | `gradle/libs.versions.toml` → `androidCompileSdk` |
| Android `minSdk`           | **23**                | 23                    | `gradle/libs.versions.toml` → `androidMinSdk` |

## Rationale per axis

- **AGP 9.5.3 / min 9.0.0.** Plugin uses the AGP 9 `AndroidComponentsExtension`.
  AGP 8.x is out of scope.
- **Kotlin 2.4.21 / min 2.2.0.** The repository builds every module with
  Kotlin 2.4.21. Published modules compile for Kotlin language and API 2.2
  and depend on kotlin-stdlib 2.2.21 (`kotlinConsumerApi` and
  `kotlinConsumerStdlib` in the catalog). That keeps the sidekick and core
  readable by Kotlin 2.2 compilers, and the Gradle plugin loadable on
  Gradle 9.0, which embeds Kotlin 2.2. Kotlin 2.5 deprecates language
  version 2.2, so moving to it will likely make 2.3 the minimum. CodeQL's
  Kotlin extractor also supports only versions below 2.4.30 for now.
  2.1.x is outside the Compose-compiler / AGP window.
- **Gradle 9.9.4.** Gradle's own API is compiled with Kotlin 2.4, which a
  compiler older than 2.3 cannot read, so this repository's own build needs
  Kotlin 2.3 or newer. Apps are not
  affected: they consume the published artifacts.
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
runs the schedule while the workflow is enabled. As of 2026-12-19
it is disabled.

| Check | Version | What it builds |
| --- | --- | --- |
| AGP minimum | 9.0.0 | The sample, with `overrideAgpVersion` |
| Kotlin minimum | 2.2.0 | The [Kotlin consumer fixture](../../fixtures/kotlin-consumer/README.md) against freshly published artifacts |
| Kotlin 2.3 | 2.3.20 | The Kotlin consumer fixture, the same way |
| Newer Compose BOM | 2026.01.00 with compile SDK 35 | The sample, with `overrideComposeBomVersion` and `overrideAndroidCompileSdk` |

The Kotlin checks build a separate app because overriding the Kotlin version
of this repository's own build would also have to compile the Gradle plugin
against Gradle's API, which Kotlin 2.2 cannot read. The fixture uses
AGP 9.0.0, which itself depends on Kotlin Gradle Plugin 2.2.10, so the 2.2.0
check compiles with 2.2.10.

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
