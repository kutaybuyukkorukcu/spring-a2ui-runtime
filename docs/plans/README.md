# Phase plans

This folder holds **in-flight** execution plans, one file per phase. Shipped work lives in ADRs and guides. Delete a plan after that phase is on `main` (fold the durable decision into an ADR or guide first). See `.cursor/rules/docs-plans.mdc`.

- [Verification framework](verification-framework.md). Steps 1–8 and 10–12 are done. Step 9 is skipped (owner, 2026-12-05). Design is [ADR 005](../adr/005-verification-framework.md). The plan folds into the ADR once that stack is on `main`.
- [Parallel two-hop generation](parallel-two-hop.md). In flight on the verification-framework head. [ADR 001](../adr/001-streaming-surface-generation.md) stays as it is.
- [Dynamic compose tool forcing](dynamic-compose-tool-forcing.md) — OpenAI, Anthropic, and Mistral shipped on `main`; Gemini, Bedrock, Azure, and Ollama paused for Boot 4
