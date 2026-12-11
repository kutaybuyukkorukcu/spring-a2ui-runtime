# Phase plans

This folder holds **in-flight** execution plans, one file per phase. Shipped work lives in ADRs and guides. Delete a plan after that phase is on `main` (fold the durable decision into an ADR or guide first). See `.cursor/rules/docs-plans.mdc`.

**Boot 4.2 / Spring AI 2.1 upgrade** is in flight: [boot4-upgrade.md](boot4-upgrade.md). **Verification framework** and **parallel two-hop generation** folded into [ADR 005](../adr/005-verification-framework.md) and [ADR 001](../adr/001-streaming-surface-generation.md) for library **`3.1.0`**. **Dynamic compose tool forcing** shipped on **`3.0.0`**; matrix in [multi-provider Spring AI](../guides/multi-provider-spring-ai.md).