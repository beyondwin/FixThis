# Required Checks Observation Snapshot

Last refreshed: 2026-12-17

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
| `.github/workflows/ci.yml` | 2026-05-26T04:56:09Z | 20 | 7 | no, latest run is from 2026-09-12 | https://github.com/beyondwin/FixThis/actions/runs/34688956668 |
| `.github/workflows/codeql.yml` | 2026-07-14T14:54:14Z | 20 | 7 | no, not observed since it was enabled again | https://github.com/beyondwin/FixThis/actions/runs/39246516583 |
| `.github/workflows/connected-tests.yml` | none | 0 | 14 | no | https://github.com/beyondwin/FixThis/actions/runs/39230143677 |
| `.github/workflows/nightly-compat.yml` | none | 0 | 1 | no | https://github.com/beyondwin/FixThis/actions/runs/39390816629 |

Next action: update `docs/contributing/required-checks.md` only where the
workflow-level observation is enough for the branch-protection decision. For
sub-checks inside `ci.yml`, confirm the exact GitHub status-check names before
marking individual rows ready to require.
