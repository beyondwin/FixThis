# Kotlin consumer fixture

A minimal app that consumes FixThis the way a user's project does: it
applies the published Gradle plugin and compiles Kotlin code against the
published sidekick. The scheduled
[compatibility workflow](../../.github/workflows/nightly-compat.yml) builds it
with the oldest supported AGP and with older Kotlin versions than the one this
repository builds with. That proves the published artifacts stay readable by
those compilers.

Publish the artifacts to a scratch Maven repository first, then build the
fixture against it:

```bash
repo="$PWD/build/compat-m2"
./gradlew :fixthis-compose-core:publishToMavenLocal \
  :fixthis-compose-sidekick:publishToMavenLocal \
  :fixthis-gradle-plugin:publishToMavenLocal \
  -PFIXTHIS_VERSION=0.0.0-compat -Dmaven.repo.local="$repo" --no-daemon
./gradlew -p fixtures/kotlin-consumer -PfixthisRepo="$repo" \
  -PfixthisVersion=0.0.0-compat -PkotlinVersion=2.2.0 :app:assembleDebug --no-daemon
```

`agpVersion` defaults to 9.0.0, the project minimum. AGP 9.0.0 itself
depends on Kotlin Gradle Plugin 2.2.10, so a 2.2.0 request compiles with
2.2.10.
