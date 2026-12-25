# Release Readiness

[FixThis v1.7.2](../releases/v1.7.2.md) fixes runtime diagnostics that failed
now and then, and occasional ADB port errors.
Check each channel with `npm run release:reality`
before announcing a version. A deferred result leaves that channel unverified.

## Current Status

| Surface | Status | User impact |
| --- | --- | --- |
| GitHub Release | Available | Users can install the CLI/MCP package or inspect tagged source. |
| Current `main` | Development | Build the sample and desktop tools together to try unreleased changes. |
| Sample app | Available | Users can verify the workflow before touching their app. |
| Claude Code / Codex MCP bootstrap | Available from source | `./scripts/bootstrap-mcp.sh --sample` configures local MCP for the sample. |
| CLI/MCP GitHub Release package | Available | `scripts/install-fixthis.sh` installs it. |
| Homebrew tap | Available | macOS users can run `brew install beyondwin/tools/fixthis`. |
| External Gradle artifacts | Available | External apps apply `io.github.beyondwin.fixthis.compose` from the Gradle Plugin Portal; the plugin resolves sidekick/core from Maven Central. |
| npm wrapper | Available | Users can run `npm install -g @beyondwin/fixthis`. |
| MCP Registry entry | Available | `io.github.beyondwin/fixthis` points at the public npm wrapper. |

## Supported Install Paths Today

- Clone the repository and run the sample app.
- Use `./scripts/bootstrap-mcp.sh --sample` to register the local MCP server
  with Claude Code or Codex.
- Install the CLI/MCP package with Homebrew on macOS:
  `brew install beyondwin/tools/fixthis`.
- Install the CLI/MCP package with npm:
  `npm install -g @beyondwin/fixthis`.
- Install the CLI/MCP package from GitHub Releases:
  `scripts/install-fixthis.sh --version v1.7.2`.
- Use `fixthis install-agent --project-dir . --target all` in an external
  debug Compose app.
- Use **Copy Prompt** for chat-style agents without MCP.

## Not Published Yet

The following install paths are intentionally not advertised as ready:

- PyPI/Docker package for the CLI/MCP server.

Do not advertise a package-manager path until it has its own clean install
test and rollback plan.

## Evidence For Release Claims

```bash
npm run release:gate -- --strict
```

The gate runs every step of the release evidence profile and maps the results
to claims. The steps and claims are defined in `scripts/evidence-runner.mjs` and
`scripts/release-gate.mjs`. The report in
`build/reports/fixthis-release-gate/` is a local decision record. It does not
tag or publish.

| Result | Meaning |
| --- | --- |
| `pass` | Every required step ran and passed |
| `pass_with_deferred` | A step could not run, for example without a device. Strict mode fails instead |
| `fail` | A step failed or is missing, or a claim has no evidence |

Remove or narrow a release note claim that has no passing evidence. Do not call
deferred or skipped device checks connected proof.

## Required Before Next Source Release

- [ ] `npm run release:check` passes on the release commit, and manually
      started `CI` and `CodeQL` runs are green on the merged `main` commit.
- [ ] `node scripts/check-doc-consistency.mjs` passes.
- [ ] `node scripts/check-release-readiness.mjs` passes.
- [ ] `git diff --check` passes.
- [ ] `CHANGELOG.md` entries are reviewed and moved under the release heading.
- [ ] `docs/releases/vX.Y.Z.md` exists and matches the changelog summary.
- [ ] `docs/releases/unreleased.md` is reset for the next cycle in the
      release-prep commit before tagging.
- [ ] Manual publication workflows resolve an immutable `refs/tags/vX.Y.Z`
      commit before executing repository code with publication credentials.
- [ ] Duplicate publication dispatches for the same channel and version are
      serialized with `cancel-in-progress: false`.
- [ ] Gradle Plugin Portal idempotency checks the exact plugin-version page,
      not the `/m2/` proxy marker.
- [ ] Release and publish workflows pin every action to a commit SHA. Dependabot
      sends no alerts for SHA-pinned actions, so check their releases by hand.
- [ ] MCP publisher version and SHA-256 are pinned in
      `.github/workflows/publish-npm-mcp.yml`.
- [ ] Connected smoke is run on a real device or unlocked emulator, or the
      release notes explicitly say it was not run.
- [ ] `npm run release:gate -- --strict` passes except for `Release reality`,
      which fails until the tag and registry versions exist. The release notes
      name any other claim that has no evidence.
- [ ] `npm run first-run:smoke` passes from a clean checkout.
- [ ] CLI/MCP package workflow has produced the release tarball, or the release
      notes explicitly say no desktop package is attached.
- [ ] Release tarball checksum sidecar exists and both shell/npm installers
      verify SHA-256 before extraction.
- [ ] GitHub Release is public, not a prerelease, and its downloaded CLI/MCP
      archive matches the downloaded SHA-256 sidecar.
- [ ] `npm run checks:observation -- --json` output captured for the release
      issue, and any non-ready scheduled gate is explicitly accepted.
- [ ] Release/minify consumer fixture passed, or the release issue records why
      Android SDK fixture execution was deferred:

  ```bash
  ./gradlew :fixthis-gradle-plugin:functionalTest --tests "*ReleaseConsumerFixtureTest" --no-daemon
  ```
- [ ] Security, privacy, compatibility, and troubleshooting docs still match
      the release claims.

## Public Coordinates

| Surface | Coordinate / id | Registry |
| --- | --- | --- |
| Gradle plugin | `io.github.beyondwin.fixthis.compose` | Gradle Plugin Portal |
| Compose sidekick | `io.github.beyondwin:fixthis-compose-sidekick` | Maven Central |
| Compose core | `io.github.beyondwin:fixthis-compose-core` | Maven Central, only if needed by consumers |
| CLI/MCP package | `fixthis-cli-mcp-vX.Y.Z.tar.gz` | GitHub Releases |
| Homebrew formula | `beyondwin/tools/fixthis` | Homebrew tap |
| npm wrapper | `@beyondwin/fixthis` | npm |
| MCP server | `io.github.beyondwin/fixthis` | MCP Registry metadata |

## Required Maintainer Secrets

These are the required GitHub Actions secret names used by the live publication
workflows. They are not committed. Rename one only together with every workflow
reference that consumes it.

| Secret | Purpose |
| --- | --- |
| `MAVEN_CENTRAL_USERNAME` | Maven Central publishing identity or token user. |
| `MAVEN_CENTRAL_PASSWORD` | Maven Central publishing password or token secret. |
| `SIGNING_KEY` | ASCII-armored signing key for Maven artifacts. |
| `SIGNING_PASSWORD` | Password for the signing key. |
| `GRADLE_PUBLISH_KEY` | Gradle Plugin Portal publish key. |
| `GRADLE_PUBLISH_SECRET` | Gradle Plugin Portal publish secret. |

`@beyondwin/fixthis` needs no secret. npm trusts `publish-npm-mcp.yml` through
trusted publishing (OIDC), so the workflow keeps `id-token: write`.

## Evidence Links

- [Release process](release-process.md)
- [Changelog](../../CHANGELOG.md)
- [Unreleased release notes](../releases/unreleased.md)
- [Security model](../../SECURITY.md)
- [Privacy](../reference/privacy.md)
- [Threat model](../reference/threat-model.md)
- [Compatibility](../reference/compatibility.md)
- [CLI reference](../reference/cli.md)
- [MCP tools](../reference/mcp-tools.md)

## Release Claim Rules

- Use **GitHub release** for tags, release notes, and CLI/MCP tarballs.
- Use **artifact release** for Maven Central and Gradle Plugin Portal
  publications.
- Use **registry release** only for MCP Registry, Homebrew, npm, PyPI, Docker,
  or similar discovery channels after their install tests exist.
- Do not advertise a newly added registry until a clean consumer install has
  verified it.
