# Phase plans

This folder holds **in-flight** execution plans, one file per phase. Shipped work lives in ADRs and guides. Delete a plan after that phase is on `main` (fold the durable decision into an ADR or guide first). See `.cursor/rules/docs-plans.mdc`.

In flight:

- [Boot 4 upgrade](boot4-upgrade.md) — PR stack on unmerged branch (`cursor/boot4-upgrade-pr1-b5a0`, PR #78).
- [Native structured output](native-structured-output.md) — offline strict-schema spike (`cursor/native-structured-output-schema-5a73`).

**Verification framework** and **parallel two-hop generation** folded into [ADR 005](../adr/005-verification-framework.md) and [ADR 001](../adr/001-streaming-surface-generation.md) for library **`3.1.0`**. **Dynamic compose tool forcing** shipped on **`3.0.0`**; matrix in [multi-provider Spring AI](../guides/multi-provider-spring-ai.md).