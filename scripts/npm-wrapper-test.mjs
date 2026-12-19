import assert from "node:assert/strict";
import { execFile, spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import {
  chmodSync,
  copyFileSync,
  cpSync,
  existsSync,
  mkdirSync,
  mkdtempSync,
  readdirSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { promisify } from "node:util";
import test from "node:test";

const repoRoot = fileURLToPath(new URL("..", import.meta.url));
const packageRoot = join(repoRoot, "npm/fixthis");
const fixthisVersion = readFileSync(join(repoRoot, "gradle.properties"), "utf8")
  .split("\n")
  .find((line) => line.startsWith("FIXTHIS_VERSION="))
  ?.split("=")[1]
  ?.trim();

function writeExecutable(path, body) {
  writeFileSync(path, body);
  chmodSync(path, 0o755);
}

test("npm wrapper package exposes FixThis metadata for public install and MCP registry verification", () => {
  const manifest = JSON.parse(readFileSync(join(packageRoot, "package.json"), "utf8"));

  assert.equal(manifest.name, "@beyondwin/fixthis");
  assert.equal(manifest.version, fixthisVersion);
  assert.equal(manifest.private, undefined);
  assert.equal(manifest.mcpName, "io.github.beyondwin/fixthis");
  assert.deepEqual(manifest.bin, {
    fixthis: "bin/fixthis.js",
    "fixthis-mcp": "bin/fixthis-mcp.js",
  });
});

test("npm wrapper delegates fixthis and fixthis-mcp bins to the vendored release package", () => {
  const root = mkdtempSync(join(tmpdir(), "fixthis-npm-wrapper-"));
  try {
    const fakePackage = join(root, "package");
    mkdirSync(join(fakePackage, "bin"), { recursive: true });
    mkdirSync(join(fakePackage, "scripts"), { recursive: true });
    mkdirSync(join(fakePackage, "vendor/fixthis-cli-mcp-v0.2.0/fixthis/bin"), { recursive: true });
    mkdirSync(join(fakePackage, "vendor/fixthis-cli-mcp-v0.2.0/fixthis-mcp/bin"), { recursive: true });
    writeFileSync(
      join(fakePackage, "package.json"),
      JSON.stringify({ name: "fixthis", version: "0.2.0", type: "module" }),
    );
    copyFileSync(join(packageRoot, "bin/fixthis.js"), join(fakePackage, "bin/fixthis.js"));
    copyFileSync(join(packageRoot, "bin/fixthis-mcp.js"), join(fakePackage, "bin/fixthis-mcp.js"));
    copyFileSync(
      join(packageRoot, "scripts/run-vendored-command.js"),
      join(fakePackage, "scripts/run-vendored-command.js"),
    );
    copyFileSync(join(packageRoot, "scripts/install-release.js"), join(fakePackage, "scripts/install-release.js"));
    writeFileSync(join(fakePackage, "vendor/current"), "fixthis-cli-mcp-v0.2.0\n");
    writeExecutable(
      join(fakePackage, "vendor/fixthis-cli-mcp-v0.2.0/fixthis/bin/fixthis"),
      "#!/usr/bin/env bash\nprintf 'fixthis:%s\\n' \"$*\" > \"$FIXTHIS_TEST_ARGS_FILE\"\n",
    );
    writeExecutable(
      join(fakePackage, "vendor/fixthis-cli-mcp-v0.2.0/fixthis-mcp/bin/fixthis-mcp"),
      "#!/usr/bin/env bash\nprintf 'fixthis-mcp:%s\\n' \"$*\" > \"$FIXTHIS_TEST_ARGS_FILE\"\n",
    );

    const argsFile = join(root, "args.txt");
    const cli = spawnSync("node", [join(fakePackage, "bin/fixthis.js"), "doctor", "--json"], {
      env: { ...process.env, FIXTHIS_TEST_ARGS_FILE: argsFile },
      encoding: "utf8",
    });
    assert.equal(cli.status, 0, cli.stderr || cli.stdout);
    assert.equal(readFileSync(argsFile, "utf8"), "fixthis:doctor --json\n");

    const mcp = spawnSync("node", [join(fakePackage, "bin/fixthis-mcp.js"), "--stdio"], {
      env: { ...process.env, FIXTHIS_TEST_ARGS_FILE: argsFile },
      encoding: "utf8",
    });
    assert.equal(mcp.status, 0, mcp.stderr || mcp.stdout);
    assert.equal(readFileSync(argsFile, "utf8"), "fixthis-mcp:--stdio\n");
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("npm postinstall can install a local GitHub release archive into vendor", () => {
  const root = mkdtempSync(join(tmpdir(), "fixthis-npm-postinstall-"));
  try {
    const fakePackage = join(root, "package");
    const packageArchiveRoot = join(root, "fixthis-cli-mcp-v0.2.0");
    mkdirSync(join(fakePackage, "scripts"), { recursive: true });
    mkdirSync(join(packageArchiveRoot, "fixthis/bin"), { recursive: true });
    mkdirSync(join(packageArchiveRoot, "fixthis-mcp/bin"), { recursive: true });
    writeFileSync(
      join(fakePackage, "package.json"),
      JSON.stringify({ name: "fixthis", version: "0.2.0", type: "module" }),
    );
    copyFileSync(join(packageRoot, "scripts/postinstall.js"), join(fakePackage, "scripts/postinstall.js"));
    copyFileSync(join(packageRoot, "scripts/install-release.js"), join(fakePackage, "scripts/install-release.js"));
    writeExecutable(join(packageArchiveRoot, "fixthis/bin/fixthis"), "#!/usr/bin/env bash\n");
    writeExecutable(join(packageArchiveRoot, "fixthis-mcp/bin/fixthis-mcp"), "#!/usr/bin/env bash\n");

    const archive = join(root, "fixthis-cli-mcp-v0.2.0.tar.gz");
    const tar = spawnSync("tar", ["-czf", archive, "-C", root, "fixthis-cli-mcp-v0.2.0"], {
      encoding: "utf8",
    });
    assert.equal(tar.status, 0, tar.stderr || tar.stdout);

    const checksum = spawnSync("shasum", ["-a", "256", archive], { encoding: "utf8" });
    assert.equal(checksum.status, 0, checksum.stderr || checksum.stdout);
    writeFileSync(`${archive}.sha256`, checksum.stdout);

    const install = spawnSync("node", [join(fakePackage, "scripts/postinstall.js")], {
      cwd: fakePackage,
      env: { ...process.env, FIXTHIS_RELEASE_ARCHIVE: archive },
      encoding: "utf8",
    });
    assert.equal(install.status, 0, install.stderr || install.stdout);
    assert.equal(existsSync(join(fakePackage, "vendor/fixthis-cli-mcp-v0.2.0/fixthis/bin/fixthis")), true);
    assert.equal(readFileSync(join(fakePackage, "vendor/current"), "utf8"), "fixthis-cli-mcp-v0.2.0\n");
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("npm postinstall rejects a local release archive with a wrong checksum", () => {
  const root = mkdtempSync(join(tmpdir(), "fixthis-npm-postinstall-bad-checksum-"));
  try {
    const fakePackage = join(root, "package");
    const packageArchiveRoot = join(root, "fixthis-cli-mcp-v0.2.0");
    mkdirSync(join(fakePackage, "scripts"), { recursive: true });
    mkdirSync(join(packageArchiveRoot, "fixthis/bin"), { recursive: true });
    mkdirSync(join(packageArchiveRoot, "fixthis-mcp/bin"), { recursive: true });
    writeFileSync(
      join(fakePackage, "package.json"),
      JSON.stringify({ name: "fixthis", version: "0.2.0", type: "module" }),
    );
    copyFileSync(join(packageRoot, "scripts/postinstall.js"), join(fakePackage, "scripts/postinstall.js"));
    copyFileSync(join(packageRoot, "scripts/install-release.js"), join(fakePackage, "scripts/install-release.js"));
    writeExecutable(join(packageArchiveRoot, "fixthis/bin/fixthis"), "#!/usr/bin/env bash\n");
    writeExecutable(join(packageArchiveRoot, "fixthis-mcp/bin/fixthis-mcp"), "#!/usr/bin/env bash\n");

    const archive = join(root, "fixthis-cli-mcp-v0.2.0.tar.gz");
    const tar = spawnSync("tar", ["-czf", archive, "-C", root, "fixthis-cli-mcp-v0.2.0"], {
      encoding: "utf8",
    });
    assert.equal(tar.status, 0, tar.stderr || tar.stdout);

    const install = spawnSync("node", [join(fakePackage, "scripts/postinstall.js")], {
      cwd: fakePackage,
      env: {
        ...process.env,
        FIXTHIS_RELEASE_ARCHIVE: archive,
        FIXTHIS_RELEASE_ARCHIVE_SHA256: "0".repeat(64),
      },
      encoding: "utf8",
    });
    assert.notEqual(install.status, 0);
    assert.match(install.stderr, /checksum mismatch/);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

// A copy of the package as npm leaves it when ignore-scripts skips postinstall.
function packageWithoutPostinstall(root) {
  const fakePackage = join(root, "package");
  cpSync(join(packageRoot, "bin"), join(fakePackage, "bin"), { recursive: true });
  cpSync(join(packageRoot, "scripts"), join(fakePackage, "scripts"), { recursive: true });
  writeFileSync(
    join(fakePackage, "package.json"),
    JSON.stringify({ name: "fixthis", version: "0.2.0", type: "module" }),
  );

  const release = join(root, "fixthis-cli-mcp-v0.2.0");
  for (const command of ["fixthis", "fixthis-mcp"]) {
    mkdirSync(join(release, command, "bin"), { recursive: true });
    writeExecutable(join(release, command, "bin", command), `#!/usr/bin/env bash\nprintf '${command}:%s\\n' "$*"\n`);
  }
  const archive = join(root, "fixthis-cli-mcp-v0.2.0.tar.gz");
  const tar = spawnSync("tar", ["-czf", archive, "-C", root, "fixthis-cli-mcp-v0.2.0"], { encoding: "utf8" });
  assert.equal(tar.status, 0, tar.stderr);
  const digest = createHash("sha256").update(readFileSync(archive)).digest("hex");
  const env = { ...process.env, FIXTHIS_RELEASE_ARCHIVE: archive, FIXTHIS_RELEASE_ARCHIVE_SHA256: digest };
  delete env.FIXTHIS_NPM_SKIP_DOWNLOAD;
  return { fakePackage, env };
}

test("npm bins install the release on first run and keep stdout for the command", () => {
  const root = mkdtempSync(join(tmpdir(), "fixthis-npm-first-run-"));
  try {
    const { fakePackage, env } = packageWithoutPostinstall(root);

    const first = spawnSync("node", [join(fakePackage, "bin/fixthis-mcp.js"), "--stdio"], { env, encoding: "utf8" });
    assert.equal(first.status, 0, first.stderr);
    assert.equal(first.stdout, "fixthis-mcp:--stdio\n");
    assert.match(first.stderr, /installed fixthis-cli-mcp-v0\.2\.0/);

    const second = spawnSync("node", [join(fakePackage, "bin/fixthis.js"), "doctor"], { env, encoding: "utf8" });
    assert.equal(second.stdout, "fixthis:doctor\n");
    assert.equal(second.stderr, "");
    assert.deepEqual(readdirSync(join(fakePackage, "vendor")).sort(), ["current", "fixthis-cli-mcp-v0.2.0"]);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("npm bins can install the release at the same time", async () => {
  const root = mkdtempSync(join(tmpdir(), "fixthis-npm-concurrent-"));
  try {
    const { fakePackage, env } = packageWithoutPostinstall(root);
    const runs = await Promise.all(Array.from({ length: 6 }, (_, index) => {
      const command = index % 2 === 0 ? "fixthis" : "fixthis-mcp";
      return promisify(execFile)("node", [join(fakePackage, `bin/${command}.js`), "run"], { env })
        .then(({ stdout }) => assert.equal(stdout, `${command}:run\n`));
    }));
    assert.equal(runs.length, 6);
    assert.deepEqual(readdirSync(join(fakePackage, "vendor")).sort(), ["current", "fixthis-cli-mcp-v0.2.0"]);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test("npm bins refuse a release with a wrong checksum or a disabled download", () => {
  const root = mkdtempSync(join(tmpdir(), "fixthis-npm-refused-"));
  try {
    const { fakePackage, env } = packageWithoutPostinstall(root);
    const run = (overrides) => spawnSync("node", [join(fakePackage, "bin/fixthis.js"), "doctor"], {
      env: { ...env, ...overrides },
      encoding: "utf8",
    });

    const mismatch = run({ FIXTHIS_RELEASE_ARCHIVE_SHA256: "0".repeat(64) });
    assert.equal(mismatch.status, 1);
    assert.match(mismatch.stderr, /checksum mismatch/);

    const skipped = run({ FIXTHIS_NPM_SKIP_DOWNLOAD: "1" });
    assert.equal(skipped.status, 1);
    assert.match(skipped.stderr, /FIXTHIS_NPM_SKIP_DOWNLOAD=1/);
    assert.equal(existsSync(join(fakePackage, "vendor")), false);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
