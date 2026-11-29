# Phase plans

This folder holds **in-flight** execution plans, one file per phase. Shipped work lives in ADRs and guides. Delete a plan after that phase is on `main` (fold the durable decision into an ADR or guide first). See `.cursor/rules/docs-plans.mdc`.

- [Verification framework](verification-framework.md) — accepted, not started. Design is [ADR 005](../adr/005-verification-framework.md)
- [Dynamic compose tool forcing](dynamic-compose-tool-forcing.md) — OpenAI, Anthropic, and Mistral shipped on `main`; Gemini, Bedrock, Azure, and Ollama paused for Boot 4
- [A2UI v1.0 actions / functions](a2ui-v1-actions-functions.md) — shipped on `main` (`3.0.0` line). Identity is [ADR 004](../adr/004-action-and-function-identity.md); fold or delete this plan when the maintainer records the outcome
