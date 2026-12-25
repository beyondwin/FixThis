# Connected (instrumented) tests

The connected workflow schedules `connectedDebugAndroidTest` nightly, not
per PR. GitHub only runs that schedule while the workflow is enabled. As
of 2026-12-19 it is disabled, so run the local gate below for device evidence.

## Local Robolectric regressions

Run host-side Android regressions with:

```bash
./gradlew :fixthis-compose-sidekick:testDebugUnitTest :fixthis-cli:test --no-daemon
```

`OrientationCaptureTest` runs the full snapshot capture on a separate
instrumentation test thread. Activity setup and teardown stay on the main
thread, leaving that looper free to deliver PixelCopy callbacks. It checks
orientation, display metrics, screenshot persistence, and the cached snapshot.
Blocking the Robolectric main thread with `runBlocking` can deadlock those
callbacks; increasing a timeout does not fix the scheduling problem.

`BridgeServerConcurrencyTest` exercises accept, length-prefixed framing,
request dispatch, and cancellation through the real server. Test-only socket
shadows adapt local sockets unsupported by Robolectric to JVM loopback sockets.
The test holds handler cleanup behind an explicit signal and proves that
`stop()` waits for cleanup before returning. This host regression does not
claim to test Android's native AF_UNIX implementation.

The local product-path gate is `npm run android:proof -- --strict`. It needs
an unlocked device or emulator and exercises the bridge, browser, MCP, and
external fixtures. The runner stops before the first step if the screen is off
or locked. While it runs, it presses Shift every 10 seconds to hold off the
screen timeout without changing device settings. If the screen still goes dark
or locks, the failed step reports `device_screen_off` or `device_locked` and
the remaining steps do not run. It is separate from `connectedDebugAndroidTest` and from
the two focused Robolectric regressions above.

The proof reads the selected device's display size and density before
running. The runtime evidence step temporarily uses 720 × 1280 at 320 dpi
and restores each prior override individually, including on step failure.
The runner reads both values back and stops if either differs.
If either original value is unreadable, preflight stops before changing
the display.

Install the current debug sample before running the runtime evidence step
on its own. The full proof installs it for you. A debug-only receiver
protected by `android.permission.DUMP` logs a fixed synthetic header from
the sample process. The test checks that specific header in the redacted
app log. It does not require `log -b` support on the device.

## Why nightly-only?

1. **Cost** — emulator boot plus the instrumented suite is 15–30 minutes.
2. **Flake risk** — emulator boots, ADB, lockscreens, and animation timing
   fail for reasons unrelated to the change.

Workflow: `.github/workflows/connected-tests.yml` at 04:00 UTC and on
`workflow_dispatch`. Not on `pull_request`. A failed test fails the run.

Promotion to a required PR check needs **14 consecutive green nightly runs**
plus flake triage below.

```bash
npm run checks:observation -- --require-ready connected-tests
```

Do not add PR branch protection until that passes and the latest flakes are
triaged. Runs before 2026-12-18 do not count: the workflow then reported
success even when tests failed.

## Flake triage process

1. **First failure** — note it. Do not act yet.
2. **Second failure within a week** — treat as flaky. Open an issue, add a
   row to **Disabled tests**, disable with `@Ignore("flaky — see #<issue>")`.
3. **Investigate within one sprint.**
4. **Re-enable** after the flake is fixed. Remove `@Ignore` and the table row.

## Disabled tests

| Test | Disabled since | Owner | Re-enable when |
| ---- | -------------- | ----- | -------------- |

_(Empty — no tests are currently disabled for flake.)_
