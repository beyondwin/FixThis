import { spawn } from "node:child_process";
import { existsSync } from "node:fs";
import path from "node:path";
import { installedReleaseRoot, installRelease } from "./install-release.js";

function executableFor(command, releaseRoot) {
  const executable = process.platform === "win32" ? `${command}.bat` : command;
  return path.join(releaseRoot, command, "bin", executable);
}

// npm skips postinstall when ignore-scripts is set, so the first run downloads
// the release instead. fixthis-mcp speaks JSON-RPC on stdout: log to stderr.
async function ensureInstalled() {
  const installed = installedReleaseRoot();
  if (installed) return installed;
  if (process.env.FIXTHIS_NPM_SKIP_DOWNLOAD === "1") {
    throw new Error("the CLI package is not installed and FIXTHIS_NPM_SKIP_DOWNLOAD=1 blocks the download");
  }
  await installRelease({ log: console.error });
  return installedReleaseRoot();
}

export async function runVendoredCommand(command) {
  let releaseRoot;
  try {
    releaseRoot = await ensureInstalled();
  } catch (error) {
    console.error(`[fixthis] could not install the CLI package: ${error.message}`);
    console.error("[fixthis] Check access to GitHub Releases and that this npm package's folder is writable, then run the command again.");
    process.exit(1);
  }

  const executable = executableFor(command, releaseRoot);
  if (!existsSync(executable)) {
    console.error(`[fixthis] missing executable: ${executable}`);
    process.exit(1);
  }

  const child = spawn(executable, process.argv.slice(2), { stdio: "inherit" });
  child.on("error", (error) => {
    console.error(`[fixthis] failed to launch ${command}: ${error.message}`);
    process.exit(1);
  });
  child.on("exit", (code, signal) => {
    if (signal) {
      process.kill(process.pid, signal);
      return;
    }
    process.exit(code ?? 1);
  });
}
