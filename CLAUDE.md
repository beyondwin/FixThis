# FixThis — Claude Code Project Memory

Entry point for Claude Code in this repository. Follow [AGENTS.md](AGENTS.md).

## Pointers

- **Build, test, console rebundle, lint commands** → [`CONTRIBUTING.md`](CONTRIBUTING.md)
- **Verification** → follow the routed checks in [`AGENTS.md`](AGENTS.md#verify).
  Before pushing run `npm run prepush`; before a release PR run
  `npm run release:check`, which is the full gate
  ([`CONTRIBUTING.md`](CONTRIBUTING.md#required-local-checks)).
- **Restart loop after Kotlin changes** → run `bash scripts/restart-console.sh`
  (add `--with-app` to also reinstall the sample APK). Kotlin server code is
  pinned in the JAR; the console JS is live-reloaded under
  `--console-assets-dir`. Full flag list in
  [`CONTRIBUTING.md` § Console Inner Loop](CONTRIBUTING.md#console-inner-loop).
- **Bridge protocol changes** must update `BridgeProtocol.VERSION`, the console
  `MinimumSupportedProtocolVersion`, and the mirrored constants in
  `BridgeClient.kt` and `ServerVersionRoutes.kt`. `BridgeProtocolVersionSyncTest`
  (`:fixthis-mcp:test`) enforces equality across all four sites at CI time. Full
  procedure: [`docs/reference/bridge-protocol.md`](docs/reference/bridge-protocol.md).
- **Architecture invariants** (core has no MCP/CLI/Android dep, persisted JSON
  field names are compatibility contracts, sidekick hosts no HTTP/MCP server)
  → [`docs/architecture/overview.md`](docs/architecture/overview.md) and
  [`docs/architecture/adr/`](docs/architecture/adr/).
- **Console UI iteration** — pass `--console-assets-dir` to read HTML/CSS/JS
  from source instead of the packaged JAR; rebundle JS via
  `FIXTHIS_BUNDLE_REPRODUCIBLE=1 node scripts/build-console-assets.mjs` after
  edits (produces minified `app.js` ≤ 195,000 B raw / 59,500 B gzip, an
  `app.js.map` source map for DevTools, and a `console-build-meta.json` sidecar inlined as
  `window.FixThisConsoleConfig.buildMeta` at serve time), then verify with
  `node scripts/build-console-assets.mjs --check`. Details in
  [`docs/reference/feedback-console-contract.md`](docs/reference/feedback-console-contract.md).
- **Connected tests** — require an unlocked interactive emulator or device.
  Locked physical devices can still report `device` in `adb` while failing
  Compose hierarchy discovery. See
  [`docs/guides/troubleshooting.md`](docs/guides/troubleshooting.md).
