# Phase plans

This folder holds **in-flight** execution plans, one file per phase. Shipped work lives in ADRs and guides. Delete a plan after that phase is on `main` (fold the durable decision into an ADR or guide first). See `.cursor/rules/docs-plans.mdc`.

**Boot 4.2 / Spring AI 2.1**, **prompt-first generation** ([ADR 006](../adr/006-prompt-first-generation.md)), and **progressive rendering** ([ADR 007](../adr/007-progressive-rendering.md)) are on `main`. **Thin slot layer** is in flight on `cursor/thin-slot-layer-969b` ([plan](thin-slot-layer.md), [ADR 009](../adr/009-slot-compose-constraints.md)). **Verification framework** and **parallel two-hop generation** folded into [ADR 005](../adr/005-verification-framework.md) and [ADR 001](../adr/001-streaming-surface-generation.md) for library **`3.1.0`**. Matrix in [multi-provider Spring AI](../guides/multi-provider-spring-ai.md).
