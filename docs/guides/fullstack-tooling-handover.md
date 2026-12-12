# Maintainer guide

Start with the [sample](../getting-started/try-the-sample.md). Before changing
the console, open a saved note and follow it from the [browser state](../architecture/console-state-sync-design.md)
to the [session store](../architecture/overview.md#local-files).

## What to open

| Question | Open |
| --- | --- |
| What is the product? | [README](../../README.md), [product](../product/README.md) |
| Where does code live? | [Project map](project-map.md), [architecture](../architecture/overview.md) |
| Why a trade-off exists | [Decisions](../product/decision-rationale.md), [ADRs](../architecture/adr/README.md) |
| CLI / MCP / JSON contracts | [Reference](../index.md#reference-contracts) |
| How to verify | [CONTRIBUTING](../../CONTRIBUTING.md) |
| How to ship | [Release readiness](../contributing/release-readiness.md) |

## Module and storage boundaries

- `:fixthis-compose-core` stays free of MCP, CLI, Android UI, browser DTOs, and `.fixthis/` paths.
- Persisted JSON field names are compatibility contracts.
- The Android app does not host HTTP or MCP.
- Bridge protocol changes move `BridgeProtocol.VERSION`, console minimum, `BridgeClient.kt`, and `ServerVersionRoutes.kt` together.
- Do not commit `.fixthis/`, screenshots, reports, or fixture workspaces.
- Do not hand-edit generated console assets.

## Check a change

1. Run `npm run agent:route -- --task <id> --json`.
2. Check the relevant contract before editing source files.
3. Run the focused checks, then route the actual diff with
   `npm run agent:route -- --changed --json` and run the recommended gate.
4. For Point changes, use the [manual checklist](manual-test-checklist.md)
   to check draft recovery, pin positions, compact layouts and keyboard input.

Historical planning lives under `docs/specs/` and `docs/plans/`; removed
planning files remain in Git history. Use it only when a maintained page or
source file points there.
