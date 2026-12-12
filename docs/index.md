# FixThis Docs

Use FixThis Studio to mark a running Compose screen and give an agent
the context for a change. [Explore the design prototype](https://fixthis-demo.vercel.app/)
or [run the Android sample](getting-started/try-the-sample.md).

## Start Here

| You want to | Open |
| --- | --- |
| Try it without touching your app | [Sample quick start](getting-started/try-the-sample.md) |
| Add it to your Compose debug app | [Add to your app](getting-started/add-to-your-app.md) |
| Connect Claude Code, Codex, Cursor, or a chat agent | [Connect your agent](getting-started/connect-your-agent.md) |
| Use the browser console | [Console tour](guides/feedback-console-tour.md) |
| Fix a setup or device problem | [Troubleshooting](guides/troubleshooting.md) |
| Work inside this repo | [AGENTS.md](../AGENTS.md) and [project map](guides/project-map.md) |
| Ship a release | [Release readiness](contributing/release-readiness.md) |

## How it fits together

The Android sidekick shows connection status. The local desktop server
runs Studio and stores feedback in `.fixthis/`. **Copy Prompt** puts
Markdown on the clipboard. **Save to MCP** queues notes for an agent to
claim and can collect optional diagnostics.

- [Working with agents](guides/agents.md) covers claiming, verifying and resolving a note.
- [Architecture glossary](architecture/overview.md#words-we-use) explains the terms used in the console.
- [Manual test checklist](guides/manual-test-checklist.md) covers drafts, recovery and narrow screens.

## Product

- [Product](product/README.md) — what it is, who it is for, what V1 does not do
- [Decisions](product/decision-rationale.md) — the main trade-offs
- [Roadmap](product/roadmap.md) — shipped work and what is still deferred
- [Handoff prompt](design/handoff-prompt-rationale.md) — why the compact prompt looks like this
- [Point design](design/README.md) — current Studio and Android layouts, prototype and original specifications

## Architecture

- [Overview](architecture/overview.md) — who owns what, glossary, runtime path
- [Project map](guides/project-map.md) — modules, first files, checks
- [Agent code compass](architecture/agent-code-compass.md) — task routes and boundaries
- [ADRs](architecture/adr/README.md) — decisions that still constrain the code
- [Console sync](architecture/console-state-sync-design.md) — live events, polling fallback
- [Source-matching lab](guides/source-matching-fixture-lab.md) — local fixture evidence

## Contribute

- [Contributing](../CONTRIBUTING.md) — local checks before a PR
- [Release process](contributing/release-process.md)
- [Release notes](releases/README.md)
- [Required PR checks](contributing/required-checks.md)
- [Connected tests](contributing/connected-tests.md)

## Reference Contracts

- [CLI](reference/cli.md), [exit codes](reference/cli-exit-codes.md)
- [Agent setup schema](reference/agent-setup-schema.md)
- [MCP tools](reference/mcp-tools.md)
- [Output schema](reference/output-schema.md)
- [Source matching](reference/source-matching.md)
- [Console contract](reference/feedback-console-contract.md)
- [Bridge protocol](reference/bridge-protocol.md)
- [Compatibility](reference/compatibility.md)
- [Privacy](reference/privacy.md), [Security](../SECURITY.md), [Threat model](reference/threat-model.md)

## Historical Planning

The [older specs](specs/README.md) and [implementation plans](plans/README.md)
record earlier decisions. Removed planning files remain in Git history.

Prefer `docs/reference/` and the code when they disagree. Tagged GitHub
Release notes under [docs/releases/](releases/README.md) are frozen copies
of what shipped. Edit [unreleased.md](releases/unreleased.md) for work after
the latest tag.
