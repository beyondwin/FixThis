# Release Process

How to cut a FixThis release.

FixThis releases can ship GitHub release assets, Homebrew formulas, Maven
Central artifacts, Gradle Plugin Portal artifacts, npm wrappers, and MCP
Registry metadata. Publishing still requires explicit maintainer approval
because it uses signing keys and registry tokens.

See [`release-readiness.md`](release-readiness.md) before changing public
install instructions.

## Release Types

| Type | What ships | Status |
| --- | --- | --- |
| GitHub release | Git tag, GitHub Release, release notes, CLI/MCP tarball | Supported today |
| Artifact release | Maven Central and/or Gradle Plugin Portal artifacts | Supported through manual workflows |
| Homebrew release | Tap formula update pointing at the GitHub Release CLI/MCP tarball | Supported today |
| npm wrapper release | Public `@beyondwin/fixthis` npm package that downloads the matching GitHub Release CLI/MCP tarball | Supported through manual workflow |
| MCP Registry release | Registry metadata pointing to the public npm wrapper | Supported through manual workflow after npm publish |

## Versioning

FixThis follows [Semantic Versioning 2.0](https://semver.org/spec/v2.0.0.html).
The full policy is at the top of [`CHANGELOG.md`](../../CHANGELOG.md).

The bridge wire protocol carries its own `BridgeProtocol.VERSION`
independent of the package version — bumped per the checklist in
[`docs/reference/bridge-protocol.md`](../reference/bridge-protocol.md).

## Where the version lives

`gradle.properties` (`FIXTHIS_VERSION=…`) is the editable local source of
truth for the package version. After changing it, run
`npm run release:version:sync` to update npm, MCP registry metadata, and current
install docs. `npm run release:version:check` fails if any generated/default
version site drifts.

The annotated tag and CHANGELOG heading still record the public release. Gradle
artifact workflows receive the same version through `-PFIXTHIS_VERSION`.

| Location | Bumped on | Notes |
|----------|-----------|-------|
| `gradle.properties` (`FIXTHIS_VERSION=…`) | every release | The local artifact version source of truth for root publications such as `:fixthis-compose-sidekick` and `:fixthis-compose-core`. |
| `BridgeProtocol.VERSION` | wire-visible bridge changes only | Independent of package version. |
| `CHANGELOG.md` | every release | Move "Unreleased" entries under a new dated heading. |

## Branch-protection policy

Four GitHub Actions checks cover changes to `main`:
`Gradle verification`, `Console JavaScript`, `Analyze (java-kotlin)`, and
`Analyze (javascript-typescript)`. GitHub does not enforce them yet; see
[`required-checks.md`](required-checks.md).

- **Normal flow:** open a PR, run `npm run prepush` locally
  (`npm run release:check` for a release), and merge through the GitHub UI.
  Pull requests do not start the four checks. Start them by hand with
  `gh workflow run ci.yml --ref <branch>` and
  `gh workflow run codeql.yml --ref <branch>`. Do not push directly to `main`.
- **Release / hotfix surge (rare):** maintainers with admin rights may push
  release-prep commits straight to `main` to keep the tag, GitHub Release,
  and dispatch workflows on the same SHA. Every bypassed push must come
  with the `npm run ci:local` (`--full`) gate green locally and is logged
  in the GitHub audit log as `Bypassed rule violations for refs/heads/main`.
  Document the reason in the release issue or commit body so the bypass
  trail is reviewable after the fact.

When in doubt, route through PR. The cache-safe `--full` gate is the only
local approximation of the protected-branch checks; cache poisoning has
been observed to mask real failures (see `staleMarkerSuffix` on
2026-05-18), so the bypass path is meant for release-coordination,
not for skipping inconvenient feedback.

## Pre-release checklist

Before tagging:

- [ ] Full Gradle matrix passes: `./gradlew spotlessCheck detekt :fixthis-compose-core:apiCheck :fixthis-compose-core:test :fixthis-cli:test :fixthis-mcp:test :fixthis-compose-sidekick:testDebugUnitTest :fixthis-gradle-plugin:test :app:assembleDebug :fixthis-cli:installDist :fixthis-mcp:installDist --no-daemon`
- [ ] Console asset bundle is current: `node scripts/build-console-assets.mjs --check`
- [ ] Console JS syntax check passes: `node --check fixthis-mcp/src/main/resources/console/app.js`
- [ ] Console JS harnesses pass: `npm run console:test:all` (the group-to-file source of truth is `scripts/console-tests.json`)
- [ ] Console browser smoke passes when console layout, connection, or handoff UI changed: `npm run console:smoke`
- [ ] Console responsive stress passes when layout, global status, activity-drift, or agent-state UI changed: `npm run console:responsive:stress`
- [ ] Version synchronization passes: `npm run release:version:check`
- [ ] Android compatibility docs match the version catalog: `npm run release:compat:test`
- [ ] CLI/MCP package script tests pass: `npm run release:package:test`
- [ ] Whitespace clean: `git diff --check`
- [ ] Gradle help has no deprecation warnings when build logic changed: `./gradlew help --warning-mode all --no-daemon`
- [ ] Connected smoke harness on a real device or unlocked emulator: `scripts/fixthis-smoke.sh --package io.github.beyondwin.fixthis.sample`
- [ ] CI green on `main` for the commit you're about to tag. CI and CodeQL run only by hand: `gh workflow run ci.yml --ref main` and `gh workflow run codeql.yml --ref main`, then check both runs
- [ ] `CHANGELOG.md` "Unreleased" section reviewed for accuracy
- [ ] No `TODO` / `FIXME` / `// TEMP` markers in code paths shipped this release (`grep -rn TODO src/main`)
- [ ] [`release-readiness.md`](release-readiness.md) blockers all checked

## Cut a GitHub Release

1. Move CHANGELOG `Unreleased` entries under a new dated heading:

   ```markdown
   ## vX.Y.Z — 2026-MM-DD

   ### Added
   - Release readiness documentation and validation.
   ```

   Leave a fresh empty `## Unreleased` block at the top.

2. Create the matching human release note under `docs/releases/`:

   ```bash
   cp docs/releases/unreleased.md docs/releases/vX.Y.Z.md
   ```

   Edit the copied file so it describes the tagged release, not current `main`.

   Claims without evidence are removed or narrowed before tagging.

3. Run the release-readiness checks:

   ```bash
   node scripts/check-doc-consistency.mjs
   node scripts/check-release-readiness.mjs
   npm run release:version:check
   npm run release:compat:test
   git diff --check
   ```

4. Commit:

   ```bash
   git add CHANGELOG.md docs/releases README.md docs/contributing
   git commit -m "release: X.Y.Z"
   ```

5. After the release PR is merged and a manually started CI run on `main` is green,
   synchronize local `main` with the protected remote branch and tag exactly
   the commit at `origin/main`:

   ```bash
   tag=vX.Y.Z
   git fetch origin main
   git switch main
   git merge --ff-only origin/main
   tag_target="$(git rev-parse origin/main)"
   test "$(git rev-parse HEAD)" = "$tag_target"
   git tag -a "$tag" "$tag_target" -m "FixThis ${tag#v}"
   git push origin "$tag"
   ```

   Push the tag only. The protected `main` update must come from the reviewed
   PR merge, never from the release workstation.

   Check the target before pushing. A repository ruleset blocks moving or
   deleting `v*` tags, so a wrong tag needs a new version.

6. Build and attach the CLI/MCP package. The `Release CLI/MCP Package`
   workflow runs on `v*.*.*` tags and creates draft release assets:

   - `fixthis-cli-mcp-X.Y.Z.tar.gz`
   - `fixthis-cli-mcp-X.Y.Z.tar.gz.sha256`

   The shell installer (`scripts/install-fixthis.sh`) and the npm postinstall
   verify the SHA-256 sidecar before extraction, so both files must be
   attached together. If running locally instead:

   ```bash
   ./scripts/package-cli-release.sh --version vX.Y.Z
   gh release view vX.Y.Z >/dev/null 2>&1 ||
     gh release create vX.Y.Z --draft --verify-tag --title "FixThis vX.Y.Z" --notes ""
   gh release upload vX.Y.Z \
       build/release/fixthis-cli-mcp-vX.Y.Z.tar.gz \
       build/release/fixthis-cli-mcp-vX.Y.Z.tar.gz.sha256 --clobber
   ```

7. Publish the draft GitHub Release with the human release note as the release
   body. Immutable releases are enabled, so the assets and the tag are locked
   once the release is published. Publish only a draft that has both assets:

   ```bash
   tag=vX.Y.Z
   notes=docs/releases/vX.Y.Z.md
   test "$(gh release view "$tag" --json assets --jq '.assets | length')" = 2 &&
     gh release edit "$tag" \
       --title "FixThis $tag" \
       --notes-file "$notes" \
       --draft=false \
       --latest
   ```

## Artifact Release Gate

Before publishing Maven Central or Gradle Plugin Portal artifacts:

1. Verify Maven Central namespace ownership for `io.github.beyondwin`.
2. Verify Gradle Plugin Portal ownership for `io.github.beyondwin.fixthis.compose`.
3. Configure signing and publishing secrets outside the repository.
4. Run local/dry-run packaging validation:

   ```bash
   scripts/create-central-portal-bundle.sh X.Y.Z build/central-repo build/central-bundle.zip
   ./gradlew -p fixthis-gradle-plugin publishToMavenLocal --dry-run --no-daemon
   ./gradlew :fixthis-gradle-plugin:validatePlugins --no-daemon
   ```

5. Publish from explicitly approved manual workflows in this order after the
   tag and GitHub Release assets exist. Maven and Gradle accept a tag-style
   input; npm/MCP requires the version without the `v` prefix:

   ```bash
   tag=vX.Y.Z
   version=X.Y.Z

   gh workflow run publish-maven-central.yml --ref main -f version="$tag"
   gh workflow run publish-gradle-plugin.yml --ref main -f version="$tag"
   gh workflow run publish-npm-mcp.yml --ref main -f version="$version"
   ```

   Wait for each workflow to succeed before starting the dependent next step;
   npm must be public before MCP Registry publication in the combined workflow,
   which retries for about four minutes until npm serves the new version. If it
   still fails there, run it again. A published npm version is skipped.
   Every publication workflow checks out and verifies the immutable release tag
   before running repository code with registry credentials. The npm/MCP job
   uses MCP publisher v1.8.0 with a pinned SHA-256 rather than a mutable latest
   download. Per-channel concurrency groups serialize duplicate dispatches for
   the same immutable version without cancelling a publication in progress.
   The Maven workflow builds a signed Central Portal bundle for
   `:fixthis-compose-core`, `:fixthis-compose-sidekick`,
   `:fixthis-gradle-plugin`, and the Gradle plugin marker publication, uploads
   it to the Publisher API, and waits for the deployment to reach `PUBLISHED`.
   Public verification checks all four Maven coordinates; a partial set fails
   closed rather than attempting to republish an immutable version.
   Gradle Plugin Portal recovery checks the exact
   `plugins.gradle.org/plugin/io.github.beyondwin.fixthis.compose/X.Y.Z` page.
   Do not use the Portal `/m2/` marker as the recovery signal because it can
   proxy a Maven Central marker before the plugin listing is published.
   If the Maven upload succeeds but the wait is interrupted, download the
   `deployment-id-X.Y.Z` workflow artifact and resume without re-uploading:

   ```bash
   gh workflow run publish-maven-central.yml --ref main \
     -f version="$tag" \
     -f deployment_id="<Central deployment UUID>"
   ```
6. Verify from a clean external consumer project that:

   ```kotlin
   plugins {
       id("io.github.beyondwin.fixthis.compose") version "X.Y.Z"
   }

   dependencies {
       debugImplementation("io.github.beyondwin:fixthis-compose-sidekick:X.Y.Z")
   }
   ```

   resolves from public registries.

7. After verification, update README and getting-started docs if the public
   install command changes.

8. Update `beyondwin/homebrew-tools` only after the GitHub tarball and checksum
   sidecar are public. Set `Formula/fixthis.rb` to the matching tag URL and
   tarball SHA-256, leave its `bottle do` block alone, and open a tap pull
   request. Once `brew test-bot` passes, do not merge it by hand. Run the tap's
   `publish.yml` workflow with the pull request number, which uploads the
   bottles and updates the formula on `main`:

   ```bash
   gh workflow run publish.yml -R beyondwin/homebrew-tools -f pull_request=<number>
   ```

   Bottles cover Apple silicon on macOS 26 and later, and x86-64 Linux. There
   Homebrew installs FixThis without checking the Xcode version. Other Macs
   still build from source.

### Publish Prep Validation

These commands are safe because they do not publish remote artifacts:

```bash
./gradlew publishToMavenLocal --dry-run --no-daemon
./gradlew -p fixthis-gradle-plugin publishToMavenLocal --dry-run --no-daemon
./gradlew :fixthis-gradle-plugin:validatePlugins --no-daemon
```

The root command covers `fixthis-compose-core` and the debug
`fixthis-compose-sidekick` AAR. The separate `-p fixthis-gradle-plugin` command
covers the included plugin build without enabling remote publication.

## Post-release

- Verify the GitHub Release appears on the repository Releases page.
- Verify Maven Central / Plugin Portal listings appear and are installable when
  artifact workflows were run.
- Verify Homebrew when the tap was updated:
  `npm run release:homebrew:check && brew upgrade beyondwin/tools/fixthis && brew test beyondwin/tools/fixthis`.
- Verify npm after the publish workflow finishes:
  `npm view @beyondwin/fixthis version dist.tarball`.
- Verify MCP Registry only after npm is public:
  `mcp-publisher validate`, then registry search for
  `io.github.beyondwin/fixthis`.
- Run the aggregate public-surface gate after every intended channel is live:
  `npm run release:reality -- --strict` and
  `npm run release:gate -- --strict`. Before tagging, the gate's
  `Release reality` row is expected to fail for the not-yet-created tag and
  registry versions; every other row must pass.
- Bump README compatibility matrix if needed for the next development cycle.
- File follow-up issues for anything deferred from this release.

## Hotfixes

For urgent fixes against a released version:

1. Branch from the release tag: `git checkout -b hotfix/X.Y.Z+1 vX.Y.Z`
2. Apply the minimal fix.
3. Bump the patch version, update CHANGELOG, tag, push.
4. Cherry-pick the fix back into `main` if `main` has diverged.

## See also

- [`CONTRIBUTING.md`](../../CONTRIBUTING.md) — local PR checks.
- [`release-readiness.md`](release-readiness.md) — current publication and
  registry status.
- [`docs/reference/bridge-protocol.md`](../reference/bridge-protocol.md) —
  bridge-version bump procedure (independent of package version).
- [`CHANGELOG.md`](../../CHANGELOG.md) — versioning policy and history.
