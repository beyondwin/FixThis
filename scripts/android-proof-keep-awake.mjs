#!/usr/bin/env node
// Keeps the device screen on while android-proof-runner.mjs blocks in spawnSync.
// The runner drives apps without touch events, so the screen timeout keeps running.
import { spawnSync } from "node:child_process";
import process from "node:process";

// Android's shortest screen timeout is 15 seconds.
const INTERVAL_MS = 10_000;
const [adb, serial] = process.argv.slice(2);
const runner = process.ppid;

function pressShift() {
  // The runner may have been killed before it could stop this process.
  if (process.ppid !== runner) process.exit(0);
  // Shift types nothing. KEYCODE_WAKEUP does not reset the timeout of a lit screen.
  spawnSync(adb, ["-s", serial, "shell", "input", "keyevent", "KEYCODE_SHIFT_LEFT"], { stdio: "ignore", timeout: 5_000 });
}

pressShift();
setInterval(pressShift, INTERVAL_MS);
