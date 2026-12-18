# Required PR checks — readiness tracker

This document records live branch-protection contexts and observation windows
for non-required workflows listed in the "Required PR checks" table in
[`CONTRIBUTING.md`](../../CONTRIBUTING.md).

This tracker separates three states:

- **Observation evidence:** `npm run checks:observation -- --json` has enough
  consecutive green workflow runs.
- **Ready to require:** the observed evidence is enough for a maintainer to add
  the check to branch protection.
- **Enforcement status:** the GitHub repository setting has actually been
  changed. `admin action pending` means repo evidence is ready but the setting
  has not been recorded here as flipped.

`CI` and `CodeQL` are `workflow_dispatch` only: pull requests and pushes do
not start them, so observation counts grow only from runs started by hand.

The observation script currently reports workflow-level observation. Rows for
individual commands inside `.github/workflows/ci.yml` must not be promoted
solely from aggregate workflow-level observation unless the maintainer also
confirms the exact GitHub status-check names to require.

| Check | Workflow or status source | Observation evidence | Ready to require? | Enforcement status |
|---|---|---|---|---|
| `Gradle verification` | `.github/workflows/ci.yml` (`gradle-verification`) | manual run only | after 7 consecutive green runs | admin action pending |
| `Console JavaScript` | `.github/workflows/ci.yml` (`console-js`) | manual run only | after 7 consecutive green runs | admin action pending |
| `Analyze (java-kotlin)` | `.github/workflows/codeql.yml` | manual run only | after 7 consecutive green runs | admin action pending |
| `Analyze (javascript-typescript)` | `.github/workflows/codeql.yml` | manual run only | after 7 consecutive green runs | admin action pending |
| Nightly connected tests | `.github/workflows/connected-tests.yml` | 0/14, counted from 2026-12-18 | no - scheduled device workflow still requires separate maintainer discussion before branch protection | informational only |
| Compatibility matrix scheduled | `.github/workflows/nightly-compat.yml` | 0/1, counted from 2026-12-18 | no - scheduled compatibility workflow still requires separate maintainer discussion before branch protection | informational only |

## How to Update This Table

Run:

```bash
npm run checks:observation -- --json
npm run checks:observation -- --require-ready connected-tests,nightly-compat
```

Copy the JSON output into
[`required-checks-observation.md`](required-checks-observation.md). Then update
this tracker as follows:

1. Put the workflow streak in **Observation evidence**.
2. Set **Ready to require?** to `yes` only when workflow-level evidence is
   sufficient for the exact branch-protection check being proposed.
3. Leave **Enforcement status** as `admin action pending` until a maintainer
   changes GitHub branch protection and records the flip here.

## Notes

- Observation comes from `scripts/required-checks-observation.mjs` on `main`.
- PR-time window: 7 consecutive green runs. Scheduled workflows have longer
  windows and are not auto-promoted to branch protection.
- Checks to require: `Gradle verification`, `Console JavaScript`,
  `Analyze (java-kotlin)`, `Analyze (javascript-typescript)`. GitHub enforced
  no status checks on `main` when last verified on 2026-12-17.
- `CI` and `CodeQL` were disabled until 2026-12-17. `CI` had last run on
  2026-09-12. Count the seven runs from the day they were enabled again.
- Connected and compatibility runs up to 2026-12-17 reported success even when
  the tests or builds failed. The observation script ignores them, and CI and
  CodeQL runs from before 2026-12-17.
- Detekt 1.23.8 still hits a Gradle 10 deprecation in
  `ReportingExtension.file(String)` and a Gradle 11 deprecation in
  `Configuration.setVisible(boolean)` when it is applied. Both come from the
  Detekt plugin; move to Detekt 2 before Gradle 10.
- `npm run detekt:baseline:check` ratchets baselines. Lower the budget when
  a count drops. Raising a budget needs a review explanation.
