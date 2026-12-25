import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import {
  buildProofSteps,
  buildReport,
  classifyAndroidEnvironment,
  failureForCode,
  normalizeStepResult,
  parseAdbDevices,
  parseArgs,
  renderMarkdownReport,
  resolveAndroidPreflight,
  runAndroidProof,
  screenBlocker,
  selectDevice,
} from "./android-proof-runner.mjs";

test("parseArgs supports strict continue report device skip-build and headed", () => {
  assert.deepEqual(parseArgs([
    "--strict",
    "--continue",
    "--report-dir",
    "out/android-proof",
    "--device",
    "emulator-5554",
    "--skip-build",
    "--headed",
  ]), {
    strict: true,
    continueOnFailure: true,
    reportDir: "out/android-proof",
    device: "emulator-5554",
    skipBuild: true,
    headed: true,
  });
});

test("parseArgs rejects unknown and missing-value flags", () => {
  assert.throws(() => parseArgs(["--device"]), /--device requires a value/);
  assert.throws(() => parseArgs(["--report-dir"]), /--report-dir requires a value/);
  assert.throws(() => parseArgs(["--unknown"]), /Unknown argument: --unknown/);
});

test("parseAdbDevices returns serial state and metadata", () => {
  const rows = parseAdbDevices([
    "List of devices attached",
    "emulator-5554\tdevice product:sdk_gphone64 model:Pixel_8 device:emu64a transport_id:1",
    "phone-1\tunauthorized usb:338690048X",
    "192.168.1.5:5555\toffline",
    "",
  ].join("\n"));

  assert.deepEqual(rows, [
    {
      serial: "emulator-5554",
      state: "device",
      metadata: "product:sdk_gphone64 model:Pixel_8 device:emu64a transport_id:1",
    },
    {
      serial: "phone-1",
      state: "unauthorized",
      metadata: "usb:338690048X",
    },
    {
      serial: "192.168.1.5:5555",
      state: "offline",
      metadata: "",
    },
  ]);
});

test("selectDevice uses explicit serial env serial single ready device and detects ambiguity", () => {
  const rows = [
    { serial: "emulator-5554", state: "device", metadata: "" },
    { serial: "phone-1", state: "device", metadata: "" },
    { serial: "phone-2", state: "offline", metadata: "" },
  ];

  assert.deepEqual(selectDevice(rows, { device: "phone-1" }), {
    status: "pass",
    serial: "phone-1",
    failureCode: null,
    reason: null,
  });
  assert.deepEqual(selectDevice(rows, { envSerial: "emulator-5554" }), {
    status: "pass",
    serial: "emulator-5554",
    failureCode: null,
    reason: null,
  });
  assert.deepEqual(selectDevice(rows.slice(0, 1), {}), {
    status: "pass",
    serial: "emulator-5554",
    failureCode: null,
    reason: null,
  });
  assert.deepEqual(selectDevice(rows, {}), {
    status: "fail",
    serial: null,
    failureCode: "multiple_devices",
    reason: "Multiple ready Android devices are connected. Rerun with --device <serial>.",
  });
});

test("selectDevice classifies missing unauthorized offline and unknown explicit serial", () => {
  assert.equal(selectDevice([], {}).failureCode, "device_missing");
  assert.equal(selectDevice([{ serial: "phone-1", state: "unauthorized", metadata: "" }], {}).failureCode, "device_unauthorized");
  assert.equal(selectDevice([{ serial: "phone-1", state: "offline", metadata: "" }], {}).failureCode, "device_offline");
  assert.deepEqual(selectDevice([{ serial: "phone-1", state: "device", metadata: "" }], { device: "missing" }), {
    status: "fail",
    serial: "missing",
    failureCode: "device_missing",
    reason: "Selected Android device missing was not found in adb devices -l.",
  });
});

test("classifyAndroidEnvironment handles sdk missing boot incomplete strict and deferred modes", () => {
  const sdkMissing = classifyAndroidEnvironment({
    strict: false,
    sdk: null,
    adb: null,
    adbDevicesStdout: "",
  });
  assert.equal(sdkMissing.status, "deferred");
  assert.equal(sdkMissing.failureCode, "android_sdk_missing");
  assert.equal(sdkMissing.nextAction, "Install Android SDK platform-tools or fix ANDROID_HOME.");

  const strictMissing = classifyAndroidEnvironment({
    strict: true,
    sdk: null,
    adb: null,
    adbDevicesStdout: "",
  });
  assert.equal(strictMissing.status, "fail");

  const bootIncomplete = classifyAndroidEnvironment({
    strict: true,
    sdk: "/sdk",
    adb: "/sdk/platform-tools/adb",
    adbDevicesStdout: "List of devices attached\nemulator-5554\tdevice\n",
    bootCompletedStdout: "0\n",
  });
  assert.equal(bootIncomplete.status, "fail");
  assert.equal(bootIncomplete.failureCode, "boot_incomplete");
  assert.equal(bootIncomplete.deviceSerial, "emulator-5554");
});

test("classifyAndroidEnvironment passes ready boot-completed device", () => {
  const environment = classifyAndroidEnvironment({
    strict: true,
    sdk: "/sdk",
    adb: "/sdk/platform-tools/adb",
    adbDevicesStdout: "List of devices attached\nemulator-5554\tdevice model:Pixel_8\n",
    bootCompletedStdout: "1\n",
  });

  assert.equal(environment.status, "pass");
  assert.equal(environment.failureCode, null);
  assert.equal(environment.nextAction, null);
  assert.equal(environment.deviceSerial, "emulator-5554");
  assert.equal(environment.bootCompleted, true);
});

test("failureForCode returns stable next actions", () => {
  assert.equal(failureForCode("device_offline").nextAction, "Run `adb kill-server && adb start-server`, confirm `adb devices -l`, then rerun `npm run android:proof -- --strict`.");
  assert.equal(failureForCode("multiple_devices").nextAction, "Rerun with `npm run android:proof -- --strict --device <serial>`.");
  assert.equal(failureForCode("copy_prompt_failed").nextAction, "Inspect the real Copy Prompt smoke report and rerun `npm run real-copy-prompt:smoke -- --strict`.");
  assert.deepEqual(failureForCode("verification_receipt_failed"), {
    failureCode: "verification_receipt_failed",
    reason: "Feedback verification receipt product-path proof failed.",
    nextAction: "Inspect build/reports/fixthis-verification-receipt and rerun `npm run verification-receipt:smoke -- --strict`.",
  });
});

test("buildProofSteps creates ordered smoke commands and forwards flags", () => {
  const steps = buildProofSteps({
    strict: true,
    continueOnFailure: false,
    reportDir: "build/reports/fixthis-android-proof",
    device: "emulator-5554",
    skipBuild: true,
    headed: true,
  }, {
    status: "pass",
    deviceSerial: "emulator-5554",
  });

  assert.deepEqual(steps.map((step) => step.name), [
    "Sample smoke",
    "Real Copy Prompt smoke",
    "Agent loop smoke",
    "Runtime evidence product path",
    "Verification receipt product path",
    "External fixture matrix",
  ]);
  assert.equal(steps[0].command, "scripts/fixthis-smoke.sh --package io.github.beyondwin.fixthis.sample --device emulator-5554 --no-build");
  assert.equal(steps[1].command, "npm run real-copy-prompt:smoke -- --strict --headed");
  assert.equal(steps[2].command, "npm run agent-loop:smoke -- --strict --headed");
  assert.equal(steps[3].command, "npm run runtime-evidence:smoke -- --strict");
  assert.equal(
    steps[3].setupCommand,
    "adb -s emulator-5554 shell wm size 720x1280 && " +
      "adb -s emulator-5554 shell wm density 320",
  );
  assert.equal(
    steps[3].prerequisiteCommand,
    "adb -s emulator-5554 shell am force-stop com.example.jetsnack && " +
      "adb -s emulator-5554 shell am force-stop com.example.reply && " +
      "adb -s emulator-5554 shell am force-stop io.github.beyondwin.fixthis.sample && " +
      "adb -s emulator-5554 shell am start -W -n io.github.beyondwin.fixthis.sample/.MainActivity",
  );
  assert.deepEqual(steps[3].teardownCommands, [
    "adb -s emulator-5554 shell wm size reset",
    "adb -s emulator-5554 shell wm density reset",
  ]);
  assert.equal(steps[3].failureCode, "runtime_evidence_failed");
  assert.equal(steps[3].reportPath, "build/reports/fixthis-runtime-evidence/report.json");
  assert.equal(steps[4].command, "npm run verification-receipt:smoke -- --strict");
  assert.equal(steps[4].failureCode, "verification_receipt_failed");
  assert.equal(steps[4].reportPath, "build/reports/fixthis-verification-receipt/report.json");
  assert.equal(steps[4].required, true);
  assert.equal(steps[5].command, "npm run external-fixture:matrix -- --strict");
});

test("buildReport derives fail deferred and pass statuses", () => {
  assert.equal(buildReport({
    strict: true,
    environment: { status: "fail", failureCode: "device_missing", nextAction: "Start an emulator." },
    steps: [],
    generatedAt: "2026-06-26T00:00:00.000Z",
  }).status, "fail");

  assert.equal(buildReport({
    strict: false,
    environment: { status: "deferred", failureCode: "device_missing", nextAction: "Start an emulator." },
    steps: [],
    generatedAt: "2026-06-26T00:00:00.000Z",
  }).status, "deferred");

  assert.equal(buildReport({
    strict: true,
    environment: { status: "pass", failureCode: null, nextAction: null },
    steps: [
      { name: "Sample smoke", command: "true", status: "pass", exitCode: 0, durationMs: 1, failureCode: null, reason: null },
      { name: "Agent loop smoke", command: "false", status: "fail", exitCode: 1, durationMs: 1, failureCode: "agent_loop_failed", reason: "failed" },
    ],
    generatedAt: "2026-06-26T00:00:00.000Z",
  }).status, "fail");
});

test("renderMarkdownReport shows environment failures steps and next actions", () => {
  const report = buildReport({
    strict: true,
    environment: {
      status: "fail",
      sdk: "/sdk",
      adb: "/sdk/platform-tools/adb",
      deviceSerial: null,
      bootCompleted: false,
      failureCode: "device_missing",
      nextAction: "Start an emulator.",
    },
    steps: [],
    generatedAt: "2026-06-26T00:00:00.000Z",
  });

  const text = renderMarkdownReport(report);
  assert.match(text, /# FixThis Connected Android Proof/);
  assert.match(text, /- Status: fail/);
  assert.match(text, /- Failure code: device_missing/);
  assert.match(text, /- Next action: Start an emulator\./);
});

test("package exposes android proof commands", () => {
  const pkg = JSON.parse(readFileSync("package.json", "utf8"));
  assert.equal(pkg.scripts["android:proof"], "node scripts/android-proof-runner.mjs");
  assert.equal(pkg.scripts["android:proof:test"], "node --test scripts/android-proof-runner-test.mjs");
});

test("resolveAndroidPreflight records devices and boot state through injected spawn", () => {
  const calls = [];
  const environment = resolveAndroidPreflight({
    strict: true,
    device: "emulator-5554",
  }, {
    resolveAndroidEnvironment: () => ({
      ready: true,
      envPatch: {
        ANDROID_HOME: "/sdk",
        ANDROID_SDK_ROOT: "/sdk",
        PATH: "/sdk/platform-tools:/usr/bin",
      },
      sdk: "/sdk",
      adb: "/sdk/platform-tools/adb",
      device: "emulator-5554",
    }),
    spawnSync: (command, args) => {
      calls.push([command, ...args]);
      if (args.includes("devices")) {
        return {
          status: 0,
          stdout: "List of devices attached\nemulator-5554\tdevice model:Pixel_8\n",
          stderr: "",
        };
      }
      if (args.at(-1) === "size") return { status: 0, stdout: "Physical size: 1080x2400\n" };
      if (args.at(-1) === "density") return { status: 0, stdout: "Physical density: 420\n" };
      return { status: 0, stdout: "1\n", stderr: "" };
    },
  });

  assert.equal(environment.status, "pass");
  assert.equal(environment.sdk, "/sdk");
  assert.equal(environment.adb, "/sdk/platform-tools/adb");
  assert.equal(environment.deviceSerial, "emulator-5554");
  assert.equal(environment.bootCompleted, true);
  assert.deepEqual(calls, [
    ["/sdk/platform-tools/adb", "devices", "-l"],
    ["/sdk/platform-tools/adb", "-s", "emulator-5554", "shell", "getprop", "sys.boot_completed"],
    ["/sdk/platform-tools/adb", "-s", "emulator-5554", "shell", calls[2].at(-1)],
    ["/sdk/platform-tools/adb", "-s", "emulator-5554", "shell", "wm", "size"],
    ["/sdk/platform-tools/adb", "-s", "emulator-5554", "shell", "wm", "density"],
  ]);
});

test("normalizeStepResult maps command failures to stable failure codes", () => {
  assert.deepEqual(normalizeStepResult({
    name: "Agent loop smoke",
    command: "npm run agent-loop:smoke -- --strict",
    failureCode: "agent_loop_failed",
    reportPath: "build/reports/fixthis-agent-loop/report.json",
  }, {
    status: 1,
    stdout: "out",
    stderr: "bad",
    durationMs: 42,
  }), {
    name: "Agent loop smoke",
    command: "npm run agent-loop:smoke -- --strict",
    status: "fail",
    exitCode: 1,
    durationMs: 42,
    failureCode: "agent_loop_failed",
    reason: "bad",
    reportPath: "build/reports/fixthis-agent-loop/report.json",
  });
});

test("runAndroidProof stops on first failed step by default", () => {
  const commands = [];
  const { report } = runAndroidProof({
    strict: true,
    continueOnFailure: false,
    reportDir: "build/reports/fixthis-android-proof-test",
    device: null,
    skipBuild: false,
    headed: false,
  }, {
    resolveAndroidPreflight: () => ({
      status: "pass",
      sdk: "/sdk",
      adb: "/sdk/platform-tools/adb",
      deviceSerial: "emulator-5554",
      bootCompleted: true,
      failureCode: null,
      nextAction: null,
    }),
    runCommand: (command, envPatch) => {
      assert.equal(envPatch.ANDROID_HOME, "/sdk");
      assert.equal(envPatch.ANDROID_SDK_ROOT, "/sdk");
      assert.equal(envPatch.ANDROID_SERIAL, "emulator-5554");
      assert.match(envPatch.PATH, /^\/sdk\/platform-tools:/);
      commands.push(command);
      return { status: command.includes("real-copy-prompt") ? 1 : 0, stdout: "", stderr: "copy failed", durationMs: 5 };
    },
    writeReports: (proofReport) => ({ json: "/tmp/report.json", markdown: "/tmp/report.md", proofReport }),
  });

  assert.deepEqual(commands, [
    "scripts/fixthis-smoke.sh --package io.github.beyondwin.fixthis.sample --device emulator-5554",
    "npm run real-copy-prompt:smoke -- --strict",
  ]);
  assert.equal(report.status, "fail");
  assert.equal(report.steps[1].failureCode, "copy_prompt_failed");
});

test("runAndroidProof continues after failed steps when requested", () => {
  const commands = [];
  const { report } = runAndroidProof({
    strict: true,
    continueOnFailure: true,
    reportDir: "build/reports/fixthis-android-proof-test",
    device: null,
    skipBuild: false,
    headed: false,
  }, {
    resolveAndroidPreflight: () => ({
      status: "pass",
      sdk: "/sdk",
      adb: "/sdk/platform-tools/adb",
      deviceSerial: "emulator-5554",
      bootCompleted: true,
      failureCode: null,
      nextAction: null,
    }),
    runCommand: (command) => {
      commands.push(command);
      return { status: command.includes("agent-loop") ? 1 : 0, stdout: "", stderr: "agent failed", durationMs: 5 };
    },
    writeReports: (proofReport) => ({ json: "/tmp/report.json", markdown: "/tmp/report.md", proofReport }),
  });

  assert.equal(commands.length, 10);
  assert.equal(report.status, "fail");
  assert.equal(report.steps.find((step) => step.name === "Agent loop smoke").failureCode, "agent_loop_failed");
});

test("runAndroidProof blocks downstream rows after display cleanup failure even with continue requested", () => {
  const commands = [];
  const sizeReset = "adb -s emulator-5554 shell wm size reset";
  const densityReset = "adb -s emulator-5554 shell wm density reset";
  const { report } = runAndroidProof({
    strict: true,
    continueOnFailure: true,
    reportDir: "build/reports/fixthis-android-proof-test",
    device: null,
    skipBuild: false,
    headed: false,
  }, {
    resolveAndroidPreflight: () => ({
      status: "pass",
      sdk: "/sdk",
      adb: "/sdk/platform-tools/adb",
      deviceSerial: "emulator-5554",
      bootCompleted: true,
      failureCode: null,
      nextAction: null,
    }),
    runCommand: (command) => {
      commands.push(command);
      return { status: command === sizeReset ? 1 : 0, stdout: "", stderr: "size reset failed", durationMs: 5 };
    },
    writeReports: (proofReport) => ({ json: "/tmp/report.json", markdown: "/tmp/report.md", proofReport }),
  });

  assert.deepEqual(commands.slice(-2), [sizeReset, densityReset]);
  assert.equal(report.steps.at(-1).name, "Runtime evidence product path");
  assert.equal(report.steps.at(-1).status, "fail");
  assert.equal(report.steps.at(-1).unsafeDownstream, true);
  assert.match(report.steps.at(-1).reason, /size reset failed/);
  assert.equal(commands.includes("npm run verification-receipt:smoke -- --strict"), false);
  assert.equal(commands.includes("npm run external-fixture:matrix -- --strict"), false);
});

test("runAndroidProof scopes the runtime display and sample prerequisite to the selected device", () => {
  const commands = [];
  const { report } = runAndroidProof({
    strict: true,
    continueOnFailure: false,
    reportDir: "build/reports/fixthis-android-proof-test",
    device: null,
    skipBuild: false,
    headed: false,
  }, {
    resolveAndroidPreflight: () => ({
      status: "pass",
      sdk: "/sdk",
      adb: "/sdk/platform-tools/adb",
      deviceSerial: "emulator-5554",
      bootCompleted: true,
      failureCode: null,
      nextAction: null,
    }),
    runCommand: (command) => {
      commands.push(command);
      return { status: 0, stdout: "", stderr: "", durationMs: 5 };
    },
    writeReports: (proofReport) => ({ json: "/tmp/report.json", markdown: "/tmp/report.md", proofReport }),
  });

  const agentLoopIndex = commands.indexOf("npm run agent-loop:smoke -- --strict");
  assert.deepEqual(commands.slice(agentLoopIndex, agentLoopIndex + 8), [
    "npm run agent-loop:smoke -- --strict",
    "adb -s emulator-5554 shell wm size 720x1280 && " +
      "adb -s emulator-5554 shell wm density 320",
    "adb -s emulator-5554 shell am force-stop com.example.jetsnack && " +
      "adb -s emulator-5554 shell am force-stop com.example.reply && " +
      "adb -s emulator-5554 shell am force-stop io.github.beyondwin.fixthis.sample && " +
      "adb -s emulator-5554 shell am start -W -n io.github.beyondwin.fixthis.sample/.MainActivity",
    "npm run runtime-evidence:smoke -- --strict",
    "adb -s emulator-5554 shell wm size reset",
    "adb -s emulator-5554 shell wm density reset",
    "npm run verification-receipt:smoke -- --strict",
    "npm run external-fixture:matrix -- --strict",
  ]);
  assert.equal(report.status, "pass");
});

test("runAndroidProof restores display after runtime setup prerequisite and command failures", () => {
  const setupCommand = "adb -s emulator-5554 shell wm size 720x1280 && adb -s emulator-5554 shell wm density 320";
  const prerequisiteCommand = "adb -s emulator-5554 shell am force-stop com.example.jetsnack && " +
    "adb -s emulator-5554 shell am force-stop com.example.reply && " +
    "adb -s emulator-5554 shell am force-stop io.github.beyondwin.fixthis.sample && " +
    "adb -s emulator-5554 shell am start -W -n io.github.beyondwin.fixthis.sample/.MainActivity";
  const runtimeCommand = "npm run runtime-evidence:smoke -- --strict";
  const teardownCommands = [
    "adb -s emulator-5554 shell wm size reset",
    "adb -s emulator-5554 shell wm density reset",
  ];

  for (const failingCommand of [setupCommand, prerequisiteCommand, runtimeCommand]) {
    const commands = [];
    const { report } = runAndroidProof({
      strict: true,
      continueOnFailure: false,
      reportDir: "build/reports/fixthis-android-proof-test",
      device: null,
      skipBuild: false,
      headed: false,
    }, {
      resolveAndroidPreflight: () => ({
        status: "pass",
        sdk: "/sdk",
        adb: "/sdk/platform-tools/adb",
        deviceSerial: "emulator-5554",
        bootCompleted: true,
        failureCode: null,
        nextAction: null,
      }),
      runCommand: (command) => {
        commands.push(command);
        return { status: command === failingCommand ? 1 : 0, stdout: "", stderr: "fixture failed", durationMs: 5 };
      },
      writeReports: (proofReport) => ({ json: "/tmp/report.json", markdown: "/tmp/report.md", proofReport }),
    });

    assert.deepEqual(commands.slice(-2), teardownCommands, failingCommand);
    assert.equal(report.steps.at(-1).name, "Runtime evidence product path");
    assert.equal(report.steps.at(-1).status, "fail");
    assert.equal(commands.includes("npm run verification-receipt:smoke -- --strict"), false);
  }
});

test("runAndroidProof restores display when runtime result normalization throws", () => {
  const commands = [];
  const teardownCommands = [
    "adb -s emulator-5554 shell wm size reset",
    "adb -s emulator-5554 shell wm density reset",
  ];
  const { report } = runAndroidProof({
    strict: true,
    continueOnFailure: false,
    reportDir: "build/reports/fixthis-android-proof-test",
    device: null,
    skipBuild: false,
    headed: false,
  }, {
    resolveAndroidPreflight: () => ({
      status: "pass",
      sdk: "/sdk",
      adb: "/sdk/platform-tools/adb",
      deviceSerial: "emulator-5554",
      bootCompleted: true,
      failureCode: null,
      nextAction: null,
    }),
    runCommand: (command) => {
      commands.push(command);
      if (command === "npm run runtime-evidence:smoke -- --strict") {
        return Object.defineProperty({}, "status", { get: () => { throw new Error("normalize failed"); } });
      }
      return { status: 0, stdout: "", stderr: "", durationMs: 5 };
    },
    writeReports: (proofReport) => ({ json: "/tmp/report.json", markdown: "/tmp/report.md", proofReport }),
  });

  assert.deepEqual(commands.slice(-2), teardownCommands);
  assert.equal(report.steps.at(-1).status, "fail");
  assert.match(report.steps.at(-1).reason, /normalize failed/);
});

test("runAndroidProof attempts both display resets and fails for either teardown failure", () => {
  const teardownCommands = [
    "adb -s emulator-5554 shell wm size reset",
    "adb -s emulator-5554 shell wm density reset",
  ];

  for (const failingCommands of [
    new Set([teardownCommands[0]]),
    new Set([teardownCommands[1]]),
    new Set(teardownCommands),
  ]) {
    const commands = [];
    const { report } = runAndroidProof({
      strict: true,
      continueOnFailure: false,
      reportDir: "build/reports/fixthis-android-proof-test",
      device: null,
      skipBuild: false,
      headed: false,
    }, {
      resolveAndroidPreflight: () => ({
        status: "pass",
        sdk: "/sdk",
        adb: "/sdk/platform-tools/adb",
        deviceSerial: "emulator-5554",
        bootCompleted: true,
        failureCode: null,
        nextAction: null,
      }),
      runCommand: (command) => {
        commands.push(command);
        return {
          status: failingCommands.has(command) ? 1 : 0,
          stdout: "",
          stderr: failingCommands.has(command) ? `${command} failed` : "",
          durationMs: 5,
        };
      },
      writeReports: (proofReport) => ({ json: "/tmp/report.json", markdown: "/tmp/report.md", proofReport }),
    });

    assert.deepEqual(commands.slice(-2), teardownCommands);
    assert.equal(report.steps.at(-1).status, "fail");
    assert.equal(report.steps.at(-1).failureCode, "runtime_evidence_failed");
    for (const failingCommand of failingCommands) {
      assert.match(report.steps.at(-1).reason, new RegExp(`${failingCommand.replaceAll("/", "\\/")} failed`));
    }
    assert.equal(commands.includes("npm run verification-receipt:smoke -- --strict"), false);
  }
});

test("runAndroidProof preserves the runtime failure when teardown also fails", () => {
  const commands = [];
  const runtimeCommand = "npm run runtime-evidence:smoke -- --strict";
  const sizeReset = "adb -s emulator-5554 shell wm size reset";
  const densityReset = "adb -s emulator-5554 shell wm density reset";
  const { report } = runAndroidProof({
    strict: true,
    continueOnFailure: false,
    reportDir: "build/reports/fixthis-android-proof-test",
    device: null,
    skipBuild: false,
    headed: false,
  }, {
    resolveAndroidPreflight: () => ({
      status: "pass",
      sdk: "/sdk",
      adb: "/sdk/platform-tools/adb",
      deviceSerial: "emulator-5554",
      bootCompleted: true,
      failureCode: null,
      nextAction: null,
    }),
    runCommand: (command) => {
      commands.push(command);
      if (command === runtimeCommand) return { status: 1, stdout: "", stderr: "runtime failed", durationMs: 5 };
      if (command === sizeReset) return { status: 1, stdout: "", stderr: "size reset failed", durationMs: 5 };
      if (command === densityReset) return { status: 1, stdout: "", stderr: "density reset failed", durationMs: 5 };
      return { status: 0, stdout: "", stderr: "", durationMs: 5 };
    },
    writeReports: (proofReport) => ({ json: "/tmp/report.json", markdown: "/tmp/report.md", proofReport }),
  });

  assert.deepEqual(commands.slice(-2), [sizeReset, densityReset]);
  assert.equal(report.steps.at(-1).status, "fail");
  assert.match(report.steps.at(-1).reason, /runtime failed/);
  assert.match(report.steps.at(-1).reason, /size reset failed/);
  assert.match(report.steps.at(-1).reason, /density reset failed/);
  assert.equal(commands.includes("npm run verification-receipt:smoke -- --strict"), false);
});

test("runAndroidProof writes deferred environment report without running smokes", () => {
  const commands = [];
  const { report } = runAndroidProof({
    strict: false,
    continueOnFailure: false,
    reportDir: "build/reports/fixthis-android-proof-test",
    device: null,
    skipBuild: false,
    headed: false,
  }, {
    resolveAndroidPreflight: () => ({
      status: "deferred",
      sdk: null,
      adb: null,
      deviceSerial: null,
      bootCompleted: false,
      failureCode: "android_sdk_missing",
      reason: "Android SDK platform-tools could not be resolved.",
      nextAction: "Install Android SDK platform-tools or fix ANDROID_HOME.",
    }),
    runCommand: (command) => {
      commands.push(command);
      return { status: 0, stdout: "", stderr: "", durationMs: 1 };
    },
    writeReports: (proofReport) => ({ json: "/tmp/report.json", markdown: "/tmp/report.md", proofReport }),
  });

  assert.deepEqual(commands, []);
  assert.equal(report.status, "deferred");
  assert.equal(report.failures[0].failureCode, "android_sdk_missing");
});

test("runtime proof preserves device display overrides and refuses unreadable display state", () => {
  const inspect = (size, density) => resolveAndroidPreflight({ strict: true, device: "phone" }, {
    resolveAndroidEnvironment: () => ({ sdk: "/sdk", adb: "/sdk/platform-tools/adb" }),
    spawnSync: (_, args) => {
      const values = {
        "-l": "List of devices attached\nphone\tdevice\n",
        "sys.boot_completed": "1\n",
        size,
        density,
      };
      return { status: 0, stdout: values[args.at(-1)] };
    },
  });
  const teardown = environment => buildProofSteps({}, environment).find(step => step.teardownCommands).teardownCommands;
  const size = "Physical size: 1440x3200\r\nOverride size: 720x1600\r\n";
  const density = "Physical density: 450\nOverride density: 280\n";
  assert.deepEqual(teardown(inspect(size, density)), [
    "adb -s phone shell wm size 720x1600",
    "adb -s phone shell wm density 280",
  ]);
  assert.deepEqual(teardown(inspect("Physical size: 1440x3200\n", density)), [
    "adb -s phone shell wm size reset",
    "adb -s phone shell wm density 280",
  ]);
  assert.equal(inspect("", density).status, "fail");
  assert.equal(inspect(size, "Physical density: 450\nOverride density: unknown").status, "fail");
});

test("a successful wm command must also restore the original display before downstream checks", () => {
  for (const ignored of ["size", "density", null]) {
    const { report } = runAndroidProof({ strict: true, continueOnFailure: true }, {
      resolveAndroidPreflight: () => ({
        status: "pass", deviceSerial: "phone", display: { size: "720x1600", density: "280" },
      }),
      runCommand: command => {
        const states = {
          "adb -s phone shell wm size": "Physical size: 1440x3200\nOverride size: " + (ignored === "size" ? "720x1280" : "720x1600"),
          "adb -s phone shell wm density": "Physical density: 450\nOverride density: " + (ignored === "density" ? "320" : "280"),
        };
        return { status: 0, stdout: states[command] ?? "" };
      },
      writeReports: () => ({}),
    });
    assert.equal(report.status, ignored ? "fail" : "pass");
    if (ignored) {
      assert.equal(report.steps.at(-1).unsafeDownstream, true);
      assert.match(report.steps.at(-1).reason, new RegExp(ignored));
    }
  }
});

test("screenBlocker separates a locked, dark, usable, and unreadable screen", () => {
  assert.equal(screenBlocker("  mWakefulness=Dozing\n    isKeyguardShowing=true\n"), "device_locked");
  assert.equal(screenBlocker("  mWakefulness=Awake\n    mDreamingLockscreen=true\n"), "device_locked");
  assert.equal(screenBlocker("  mWakefulness=Asleep\n    isKeyguardShowing=false\n"), "device_screen_off");
  assert.equal(screenBlocker("  mWakefulness=Awake\n    isKeyguardShowing=false\n"), null);
  assert.equal(screenBlocker(""), null);
});

test("preflight stops before the first step when the device is locked", () => {
  const inspect = strict => resolveAndroidPreflight({ strict, device: "phone" }, {
    resolveAndroidEnvironment: () => ({ sdk: "/sdk", adb: "/sdk/platform-tools/adb" }),
    spawnSync: (_, args) => {
      const last = args.at(-1);
      if (last === "-l") return { status: 0, stdout: "List of devices attached\nphone\tdevice\n" };
      if (last === "sys.boot_completed") return { status: 0, stdout: "1\n" };
      if (last.includes("dumpsys power")) return { status: 0, stdout: "mWakefulness=Dozing\nisKeyguardShowing=true\n" };
      assert.fail(`Unexpected command after the lock check: ${last}`);
    },
  });

  assert.equal(inspect(true).status, "fail");
  assert.equal(inspect(true).failureCode, "device_locked");
  assert.match(inspect(true).nextAction, /Unlock the device/);
  assert.equal(inspect(false).status, "deferred");
});

test("a screen that turns off mid-run is the reported cause and stops later steps", () => {
  const events = [];
  const { report } = runAndroidProof({ strict: true, continueOnFailure: true }, {
    resolveAndroidPreflight: () => ({ status: "pass", adb: "/sdk/platform-tools/adb", deviceSerial: "phone" }),
    startKeepAwake: ({ deviceSerial }) => {
      events.push(`awake ${deviceSerial}`);
      return () => events.push("released");
    },
    readScreenBlocker: () => "device_screen_off",
    runCommand: (command) => ({ status: command.includes("agent-loop") ? 1 : 0, stdout: "", stderr: "no pins" }),
    writeReports: () => ({}),
  });

  const step = report.steps.at(-1);
  assert.equal(step.name, "Agent loop smoke");
  assert.equal(step.failureCode, "device_screen_off");
  assert.match(step.reason, /screen is off.*no pins/);
  assert.match(report.failures[0].nextAction, /Turn the screen on/);
  assert.deepEqual(events, ["awake phone", "released"]);
});

test("a step failure keeps its own cause while the screen is usable", () => {
  const { report } = runAndroidProof({ strict: true }, {
    resolveAndroidPreflight: () => ({ status: "pass", deviceSerial: "phone" }),
    readScreenBlocker: () => null,
    runCommand: () => ({ status: 1, stdout: "", stderr: "install failed" }),
    writeReports: () => ({}),
  });

  assert.equal(report.steps.at(-1).failureCode, "sample_smoke_failed");
  assert.equal(report.steps.at(-1).reason, "install failed");
});
