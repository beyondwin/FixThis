import { createHash } from "node:crypto";
import { cpSync, createWriteStream, existsSync, mkdirSync, mkdtempSync, readFileSync, renameSync, rmSync, writeFileSync } from "node:fs";
import { get } from "node:https";
import { tmpdir } from "node:os";
import path from "node:path";
import { spawnSync } from "node:child_process";
import { pipeline } from "node:stream/promises";
import { fileURLToPath } from "node:url";

const DOWNLOAD_IDLE_TIMEOUT_MILLIS = 30_000;
const packageRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const vendorDir = path.join(packageRoot, "vendor");
const currentFile = path.join(vendorDir, "current");

function download(url, target, redirects = 0) {
  return new Promise((resolve, reject) => {
    const request = get(url, (response) => {
      if ([301, 302, 303, 307, 308].includes(response.statusCode ?? 0)) {
        response.resume();
        if (!response.headers.location || redirects >= 5) {
          reject(new Error(`download redirect failed for ${url}`));
          return;
        }
        resolve(download(new URL(response.headers.location, url).toString(), target, redirects + 1));
        return;
      }
      if (response.statusCode !== 200) {
        response.resume();
        reject(new Error(`download failed with HTTP ${response.statusCode}: ${url}`));
        return;
      }
      pipeline(response, createWriteStream(target, { mode: 0o600 })).then(resolve, reject);
    });
    request.setTimeout(DOWNLOAD_IDLE_TIMEOUT_MILLIS, () => {
      request.destroy(new Error(`download timed out: ${url}`));
    });
    request.on("error", reject);
  });
}

function runTar(args) {
  const result = spawnSync("tar", args, { encoding: "utf8" });
  if (result.status !== 0) {
    throw new Error(result.stderr || result.stdout || `tar exited with ${result.status}`);
  }
}

function sha256File(file) {
  const hash = createHash("sha256");
  hash.update(readFileSync(file));
  return hash.digest("hex");
}

function expectedSha256(text) {
  const value = text.trim().split(/\s+/)[0];
  if (!/^[a-f0-9]{64}$/i.test(value)) {
    throw new Error("release checksum file is malformed");
  }
  return value.toLowerCase();
}

function verifyArchiveChecksum(archive, checksumText) {
  const expected = expectedSha256(checksumText);
  const actual = sha256File(archive);
  if (actual !== expected) {
    throw new Error(`release archive checksum mismatch: expected ${expected}, got ${actual}`);
  }
}

function isComplete(releaseRoot) {
  return ["fixthis", "fixthis-mcp"].every((command) => existsSync(path.join(releaseRoot, command, "bin", command)));
}

// Two commands can install at the same time, for example the CLI and an MCP
// client. Renaming within vendor/ never exposes a half-written copy.
function publish(extracted, destination) {
  mkdirSync(vendorDir, { recursive: true });
  const staging = mkdtempSync(path.join(vendorDir, ".staging-"));
  try {
    const staged = path.join(staging, "release");
    cpSync(extracted, staged, { recursive: true });
    try {
      renameSync(staged, destination);
    } catch {
      // Another process may have just installed it; otherwise replace a broken copy.
      if (!isComplete(destination)) {
        rmSync(destination, { recursive: true, force: true });
        renameSync(staged, destination);
      }
    }
    markCurrent(staging, path.basename(destination));
  } finally {
    rmSync(staging, { recursive: true, force: true });
  }
}

function markCurrent(staging, packageName) {
  const pending = path.join(staging, "current");
  writeFileSync(pending, `${packageName}\n`);
  renameSync(pending, currentFile);
}

/** The installed release directory, or null when nothing usable is installed. */
export function installedReleaseRoot() {
  if (!existsSync(currentFile)) return null;
  const releaseRoot = path.join(vendorDir, readFileSync(currentFile, "utf8").trim());
  return isComplete(releaseRoot) ? releaseRoot : null;
}

/** Downloads the CLI and MCP server of this package's version, verifies the checksum and installs them in vendor/. */
export async function installRelease({ log }) {
  const manifest = JSON.parse(readFileSync(path.join(packageRoot, "package.json"), "utf8"));
  const releaseVersion = `v${manifest.version}`;
  const packageName = `fixthis-cli-mcp-${releaseVersion}`;
  const destination = path.join(vendorDir, packageName);

  if (installedReleaseRoot() === destination) {
    log(`[fixthis] ${packageName} already installed`);
    return;
  }

  const workDir = mkdtempSync(path.join(tmpdir(), "fixthis-npm-"));
  const archive = process.env.FIXTHIS_RELEASE_ARCHIVE || path.join(workDir, `${packageName}.tar.gz`);
  const extractDir = path.join(workDir, "extract");
  mkdirSync(extractDir);

  try {
    if (!process.env.FIXTHIS_RELEASE_ARCHIVE) {
      const url = `https://github.com/beyondwin/FixThis/releases/download/${releaseVersion}/${packageName}.tar.gz`;
      log(`[fixthis] downloading ${url}`);
      await download(url, archive);
      const checksumPath = `${archive}.sha256`;
      await download(`${url}.sha256`, checksumPath);
      verifyArchiveChecksum(archive, readFileSync(checksumPath, "utf8"));
    } else if (process.env.FIXTHIS_RELEASE_ARCHIVE_SHA256) {
      verifyArchiveChecksum(archive, process.env.FIXTHIS_RELEASE_ARCHIVE_SHA256);
    } else if (existsSync(`${archive}.sha256`)) {
      verifyArchiveChecksum(archive, readFileSync(`${archive}.sha256`, "utf8"));
    } else {
      throw new Error("FIXTHIS_RELEASE_ARCHIVE requires FIXTHIS_RELEASE_ARCHIVE_SHA256 or a sibling .sha256 file");
    }

    runTar(["-xzf", archive, "-C", extractDir]);
    const extracted = path.join(extractDir, packageName);
    for (const command of ["fixthis", "fixthis-mcp"]) {
      if (!existsSync(path.join(extracted, command, "bin", command))) {
        throw new Error(`release archive is missing ${command}/bin/${command}`);
      }
    }

    publish(extracted, destination);
    log(`[fixthis] installed ${packageName}`);
  } finally {
    rmSync(workDir, { recursive: true, force: true });
  }
}
