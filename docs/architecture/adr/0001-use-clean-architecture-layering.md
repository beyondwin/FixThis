# ADR-0001: Use Clean Architecture Layering

- Status: Accepted
- Date: 2026-05-06
- Amended: 2026-12-18

## In short

Put shared rules in `compose-core`. Keep MCP JSON, Android UI, files, and
the bridge in the outer modules. Translate at the edges.

## Context

FixThis has UI, MCP, CLI, capture, persistence, and Gradle plugin work.
Domain rules must not depend on MCP JSON, Android UI, or `.fixthis/` layout.

## Decision

`compose-core` owns pure rules and the models they need: source matching,
target evidence, target reliability, redaction, and fingerprints. Outer
modules own DTOs, UI state, persistence, bridge, and presentation.

Amendment: the original decision also put repository contracts and use cases
in `compose-core`. MCP never called them. It works on its session DTOs
directly. They are deprecated and the next major version removes them.

## Consequences

- Domain behavior is unit-testable on the JVM.
- MCP JSON can change without changing core rules.
- Rules take core models. Session DTOs do not enter `compose-core`.

## Alternatives Considered

- Keep models in MCP and import them from UI code. Rejected: UI state and
  wire format would stay coupled.
- Move everything into a new shared module. Rejected: `compose-core` is
  already pure Kotlin and already used by the relevant modules.
