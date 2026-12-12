import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import test from "node:test";

const repoRoot = fileURLToPath(new URL("..", import.meta.url));

function read(path) {
  return readFileSync(join(repoRoot, path), "utf8");
}

function androidVersion(name) {
  const match = read("gradle/libs.versions.toml").match(new RegExp(`^${name}\\s*=\\s*"([^"]+)"`, "m"));
  assert.ok(match, `${name} is missing from gradle/libs.versions.toml`);
  return match[1];
}

test("Android SDK levels are centralized in the version catalog", () => {
  assert.equal(androidVersion("androidCompileSdk"), "34");
  assert.equal(androidVersion("androidTargetSdk"), "34");
  assert.equal(androidVersion("androidMinSdk"), "23");

  const sidekickBuild = read("fixthis-compose-sidekick/build.gradle.kts");
  const sampleBuild = read("sample/build.gradle.kts");

  assert.match(sidekickBuild, /compileSdk\s*=\s*libs\.versions\.androidCompileSdk\s*\.get\(\)\s*\.toInt\(\)/);
  assert.match(sampleBuild, /compileSdk\s*=\s*libs\.versions\.androidCompileSdk\s*\.get\(\)\s*\.toInt\(\)/);
  assert.match(sampleBuild, /targetSdk\s*=\s*libs\.versions\.androidTargetSdk\s*\.get\(\)\s*\.toInt\(\)/);

  assert.doesNotMatch(sidekickBuild, /compileSdk\s*=\s*34/);
  assert.doesNotMatch(sampleBuild, /compileSdk\s*=\s*34/);
});

test("Android compatibility docs match the catalog compileSdk floor", () => {
  const requiredCompileSdk = androidVersion("androidCompileSdk");
  const files = {
    "docs/reference/compatibility.md": new RegExp(
      `Android \`compileSdk\`\\s*\\|\\s*\\*\\*${requiredCompileSdk}\\*\\*\\s*\\|\\s*${requiredCompileSdk}`,
    ),
    "docs/getting-started/try-the-sample.md": new RegExp(
      `Android \`targetSdk\` / \`compileSdk\`\\s*\\|\\s*${requiredCompileSdk}`,
    ),
  };

  const mismatches = Object.entries(files)
    .filter(([path, pattern]) => !pattern.test(read(path)))
    .map(([path]) => path);

  assert.deepEqual(
    mismatches,
    [],
    `FixThis sidekick artifacts require compileSdk ${requiredCompileSdk}`,
  );
});

test("Android compatibility docs match the catalog minSdk floor", () => {
  const requiredMinSdk = androidVersion("androidMinSdk");
  const files = {
    "docs/reference/compatibility.md": new RegExp(
      `Android \`minSdk\`\\s*\\|\\s*\\*\\*${requiredMinSdk}\\*\\*\\s*\\|\\s*${requiredMinSdk}`,
    ),
    "docs/getting-started/add-to-your-app.md": new RegExp(`\`minSdk\` ${requiredMinSdk}`),
    "docs/getting-started/try-the-sample.md": new RegExp(
      `Android \`minSdk\`\\s*\\|\\s*${requiredMinSdk}`,
    ),
  };

  const mismatches = Object.entries(files)
    .filter(([path, pattern]) => !pattern.test(read(path)))
    .map(([path]) => path);

  assert.deepEqual(
    mismatches,
    [],
    `FixThis sidekick artifacts require minSdk ${requiredMinSdk}`,
  );
});

test("scheduled diagnostics use the same versions as the failed builds", () => {
  const workflow = read(".github/workflows/nightly-compat.yml");
  const versionsFor = (task) => [...workflow.matchAll(/\.\/gradlew (.+) :app:(\w+)/g)]
    .filter((match) => match[2] === task)
    .map((match) => match[1]);
  const builds = versionsFor("assembleDebug");
  assert.ok(builds.length > 0);
  assert.deepEqual(versionsFor("dependencies"), builds);
});

test("only the forward Compose build raises compileSdk for its AndroidX dependencies", () => {
  const workflow = read(".github/workflows/nightly-compat.yml");
  const settings = read("settings.gradle.kts");
  const [otherJobs, compose] = workflow.split("  compose-forward-smoke:");
  assert.doesNotMatch(otherJobs, /overrideAndroidCompileSdk/);
  assert.match(compose, /-PoverrideAndroidCompileSdk=35 :app:assembleDebug/);
  assert.match(settings, /gradleProperty\("overrideAndroidCompileSdk"\).*version\("androidCompileSdk", it\)/);
  assert.equal(androidVersion("androidCompileSdk"), "34");
});

test("Compose compatibility checks use the BOM for UI tests and label the newer probe accurately", () => {
  const catalog = read("gradle/libs.versions.toml");
  const workflow = read(".github/workflows/nightly-compat.yml");
  const docs = read("docs/reference/compatibility.md");
  const pinned = androidVersion("composeBom");
  const probe = workflow.match(/-PoverrideComposeBomVersion=([\d.]+)/)?.[1];
  assert.ok(probe && probe > pinned, "the forward probe must use a newer YYYY.MM.xx BOM");
  assert.match(workflow, /Compose BOM forward smoke/);
  assert.ok(docs.includes(`**${pinned}**`) && docs.includes(probe));
  assert.doesNotMatch(workflow + read("settings.gradle.kts"), /overrideComposeUiTestVersion/);
  assert.doesNotMatch(catalog, /^composeUiTest\s*=/m);
  for (const alias of ["compose-ui-test-junit4", "compose-ui-test-manifest"]) {
    const entry = catalog.split("\n").find((line) => line.startsWith(alias + " ="));
    assert.ok(entry, alias);
    assert.doesNotMatch(entry, /version/, alias);
  }
});

test("Central Portal bundle rejects sidekick artifacts with a drifted minCompileSdk", () => {
  const script = read("scripts/create-central-portal-bundle.sh");

  assert.match(script, /fixthis-compose-sidekick-\$version\.aar/);
  assert.match(script, /repo_dir_parent/);
  assert.match(script, /bundle_path_parent/);
  assert.match(script, /androidCompileSdk/);
  assert.match(script, /expected_compile_sdk/);
  assert.match(script, /minCompileSdk=\$expected_compile_sdk/);
  assert.doesNotMatch(script, /minCompileSdk=34/);
});
