# Phase plans

This folder holds **in-flight** execution plans, one file per phase. Shipped work lives in ADRs and guides. Delete a plan after that phase is on `main` (fold the durable decision into an ADR or guide first). See `.cursor/rules/docs-plans.mdc`.

**Boot 4.2 / Spring AI 2.1**, **prompt-first generation** ([ADR 006](../adr/006-prompt-first-generation.md)), and **progressive rendering** ([ADR 007](../adr/007-progressive-rendering.md)) are on `main`. **Verification framework** and **parallel two-hop generation** folded into [ADR 005](../adr/005-verification-framework.md) and [ADR 001](../adr/001-streaming-surface-generation.md) for library **`3.1.0`**. Matrix in [multi-provider Spring AI](../guides/multi-provider-spring-ai.md).

**In flight:** [`a2ui-agent-starter`](a2ui-agent-starter.md) — companion facts hop ([ADR 008](../adr/008-agent-starter-facts-hop.md)).