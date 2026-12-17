import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { consecutiveSuccesses, summarizeWorkflow, workflowRules } from "./required-checks-observation.mjs";

const success = (createdAt = "2026-05-17T00:00:00Z") => ({
  status: "completed",
  conclusion: "success",
  createdAt,
  url: "https://example.test/success",
});
const failure = () => ({
  status: "completed",
  conclusion: "failure",
  createdAt: "2026-05-16T00:00:00Z",
  url: "https://example.test/failure",
});
const pending = () => ({
  status: "in_progress",
  conclusion: null,
  createdAt: "2026-05-18T00:00:00Z",
  url: "https://example.test/pending",
});

test("consecutiveSuccesses ignores pending latest runs and stops at failure", () => {
  assert.equal(consecutiveSuccesses([pending(), success(), success(), failure(), success()]), 2);
});

test("connected tests require fourteen consecutive green completed runs", () => {
  const runs = Array.from({ length: 14 }, (_, index) => success(`2027-01-${String(17 - index).padStart(2, "0")}T00:00:00Z`));
  const summary = summarizeWorkflow(
    ".github/workflows/connected-tests.yml",
    runs,
    { requiredSuccesses: 14 },
  );
  assert.equal(summary.ready, true);
  assert.equal(summary.consecutiveGreenCompletedRunsFromLatest, 14);
});

test("compatibility is not ready before its required window", () => {
  const summary = summarizeWorkflow(
    ".github/workflows/nightly-compat.yml",
    [failure(), success()],
    { requiredSuccesses: 1 },
  );
  assert.equal(summary.ready, false);
});

test("runs from before a workflow was on and honest do not count", () => {
  const lastUncounted = {
    ".github/workflows/ci.yml": "2026-09-12T00:00:00Z",
    ".github/workflows/codeql.yml": "2026-09-12T00:00:00Z",
    ".github/workflows/connected-tests.yml": "2026-12-17T13:00:00Z",
    ".github/workflows/nightly-compat.yml": "2026-12-17T13:00:00Z",
  };
  assert.deepEqual(Object.keys(lastUncounted), Object.keys(workflowRules));
  for (const workflow of Object.keys(workflowRules)) {
    const { countFrom, requiredSuccesses } = workflowRules[workflow];
    const hidden = Array.from({ length: 20 }, () => success(lastUncounted[workflow]));
    const summary = summarizeWorkflow(workflow, hidden);
    assert.equal(summary.ready, false, workflow);
    assert.equal(summary.consecutiveGreenCompletedRunsFromLatest, 0);
    assert.equal(summary.firstGreenInSample, null);

    const honest = Array.from({ length: requiredSuccesses }, () => success(countFrom));
    assert.equal(summarizeWorkflow(workflow, [...honest, ...hidden]).ready, true, workflow);
  }
});

test("observed workflows report failed builds and tests as failures", () => {
  for (const workflow of Object.keys(workflowRules)) {
    assert.doesNotMatch(readFileSync(workflow, "utf8"), /continue-on-error:\s*true/, workflow);
  }
});

test("required-check observation snapshot records refresh command and policy link", () => {
  const snapshot = readFileSync("docs/contributing/required-checks-observation.md", "utf8");

  assert.match(snapshot, /npm run checks:observation -- --json/);
  assert.match(snapshot, /docs\/contributing\/required-checks\.md/);
});

test("required-checks tracker separates observation readiness from enforcement", () => {
  const tracker = readFileSync("docs/contributing/required-checks.md", "utf8");

  assert.match(tracker, /Observation evidence/);
  assert.match(tracker, /Ready to require/);
  assert.match(tracker, /Enforcement status/);
  assert.match(tracker, /admin action pending/i);
  assert.match(tracker, /workflow-level observation/i);
});
