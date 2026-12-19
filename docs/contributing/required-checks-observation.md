# Required Checks Observation Snapshot

Last refreshed: 2026-12-19

Refresh command:

```bash
npm run checks:observation -- --json
```

This snapshot is a maintainer aid. GitHub Actions and
`docs/contributing/required-checks.md` remain the source of truth for branch
protection. The script observes workflow-level success streaks; it does not
prove that every individual job or sub-check inside a workflow has a separate
branch-protection status name.

| Workflow | First green in sample | Consecutive green | Required | Ready | Latest run |
| --- | --- | ---: | ---: | --- | --- |
| `.github/workflows/ci.yml` | 2026-12-18T12:48:45Z | 2 | 7 | no | https://github.com/beyondwin/FixThis/actions/runs/50340524560 |
| `.github/workflows/codeql.yml` | 2026-12-17T18:19:22Z | 3 | 7 | no | https://github.com/beyondwin/FixThis/actions/runs/50340529800 |
| `.github/workflows/connected-tests.yml` | none | 0 | 14 | no | https://github.com/beyondwin/FixThis/actions/runs/39230143677 |
| `.github/workflows/nightly-compat.yml` | none | 0 | 1 | no | https://github.com/beyondwin/FixThis/actions/runs/39390816629 |

Next action: update `docs/contributing/required-checks.md` only where the
workflow-level observation is enough for the branch-protection decision. For
sub-checks inside `ci.yml`, confirm the exact GitHub status-check names before
marking individual rows ready to require.
