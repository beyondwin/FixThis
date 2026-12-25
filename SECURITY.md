# Security

FixThis is a local-first debug tool for Android Jetpack Compose apps.

## Supported Scope

- Debug builds only.
- Local desktop MCP process.
- Localhost browser feedback console.
- ADB access to the developer's own device or emulator.
- Local feedback session artifacts under `.fixthis/`.
- Redacted, quota-limited runtime diagnostics under
  `.fixthis/runtime-evidence/`.

## Local Debug Guards

- The Android sidekick bridge uses an app-private session token read through `adb run-as`; bridge requests with a missing or mismatched token are rejected.
- The browser console is bound to loopback by default.
- Console `/api/*` requests, except the server version check, require a token generated per console server. The console URL carries it after `#`, so it is never sent in the page request or embedded in the served HTML. Mutating requests must send it in the `X-FixThis-Console-Token` header.
- Mutating console requests with unexpected non-localhost `Origin` headers are rejected.

These guards reduce accidental local cross-origin mutation risk. They are not a replacement for production authentication or remote hosting controls.

## Not Supported

- Production feedback collection.
- Remote console hosting.
- Inspecting other apps.
- Sharing `.fixthis/feedback-sessions/` artifacts without reviewing their screenshots and comments.
- Uploading screenshots, source hints, feedback, or handoff data by default.

## Threat Model

For the full picture — assets, trust boundaries, in-scope and out-of-scope
adversaries, current mitigations, and known open gaps — see
[`docs/reference/threat-model.md`](docs/reference/threat-model.md).

## Reporting

Report security issues privately through GitHub:
[open a vulnerability report](https://github.com/beyondwin/FixThis/security/advisories/new).
Do not open a public issue or publish details before a fix is available.

Include the FixThis version, the steps to reproduce, and the impact. Remove
secrets and private app data from logs and screenshots first.

The [threat model](docs/reference/threat-model.md) is a useful reference when
deciding whether a finding is in scope.
