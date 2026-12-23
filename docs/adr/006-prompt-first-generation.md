# ADR 006: Prompt-first generation

| Status | Accepted |
|--------|----------|
| Date | 2026-12-11 |
| Deciders | spring-a2ui maintainers |
| Supersedes | Forcing notes in [ADR 001](001-streaming-surface-generation.md) (open items and the “forced one-shot tools” sentence), [ADR 003](003-catalog-scoped-fail-fast.md) (forced tool-choice in “Not in this ADR”), and the `ForcedToolChoiceWireTest` mention in [ADR 005](005-verification-framework.md). Those sections stay in place and are marked superseded. [ADR 002](002-in-product-surfaces.md) and [ADR 004](004-action-and-function-identity.md) do not decide tool forcing. |

## Context

Dynamic compose registered `generateA2Ui` and `renderA2Ui` and then set a provider-specific `tool_choice` so the model had to call that tool. OpenAI and Anthropic could name the tool. Native Mistral could only send `any`. Google GenAI, Bedrock Converse, and native Ollama failed the stream before a request, because those clients could not express the force. That split made provider support a matrix of wire quirks instead of one compose path.

Native structured output (a response schema on the chat request) was the other candidate. It is a different contract per provider, with size limits, and it is not this decision.

Catalog `$ref`s for `Weight` and `Child`, and refs nested under `items`, `properties`, and `oneOf`, were resolved through a handwritten allowlist. A miss deleted the `$ref` and left `{}`, so `weight`, `child`, `trigger`, and `content` lost their constraints in the planner tool schema.

## Decision

**Prompt-first.** Dynamic and template generation do not set `tool_choice`. The primary prompt asks for `generateA2Ui`. The planner prompt asks for `renderA2Ui` exactly once. Both tools stay one-shot (`returnDirect`) so a successful call returns to the caller.

**Catalog validation, then one retry.** The planner assembles through the catalog validator. On `A2UI_VALIDATION_FAILED` the planner runs once more with those diagnostics. A second failure fails the stream. There is no second retry and no provider-specific force.

**No native structured output.** Dynamic mode keeps `responseFormat` `NONE`. The `renderA2Ui` tool schema is the structural constraint.

**Explicit providers on v4.0.0 are OpenAI, Anthropic, and Google GenAI.** The host supplies the Spring AI chat model. This runtime does not add a Google, Mistral, Bedrock, or Ollama dependency. `A2UiProviderType` and `A2UiProviderResolver` recognize OpenAI, Anthropic, and Google GenAI chat-model properties. Other chat-model properties stay `UNKNOWN` and use the generic options customizer. Vertex Gemini chat and native Azure OpenAI chat are already absent on Spring AI 2.1.

**Catalog `$ref`s resolve from vendored `$defs`.** `A2UiCatalogRefSchemas` loads `common_types.json` and the basic catalog `$defs` and walks `items`, `properties`, `oneOf`, and the other schema nodes. A known ref that expands to a schema with no constraint throws. Callers do not delete a `$ref` and leave `{}`. `anyFunction` and `anyComponent` stay bounded objects because they point at the catalog document, not at a self-contained def. The guardrail tests are `A2UiCatalogRefSchemasTest.everyVendoredDefInlinesToAConstrainedSchema` and `A2UiToolSchemaGeneratorTest.nestedCatalogRefsDoNotCollapseToEmptyObjects`.

## Consequences

- A host on OpenAI, Anthropic, or Google GenAI can run dynamic compose without a named `tool_choice` on the request.
- A model that answers in prose and never calls the tool fails fast with the existing missing-surface error. The prompt is what asks for the tool.
- Mistral, Bedrock, and Ollama are not a supported matrix on this line.
- Component props `weight`, `child`, `trigger`, and `content` keep a real schema in `renderA2Ui` (number, or a component id string) after nested refs are inlined.

## Not in this ADR

- Facts hop. Companion module `a2ui-agent-starter` ([ADR 008](008-agent-starter-facts-hop.md), [BACKLOG](../../BACKLOG.md)). Core stays a UI runtime.
- Progressive rendering. Decided in [ADR 007](007-progressive-rendering.md).
- Native structured output.

## References

- [Dynamic generative UI](../guides/dynamic-generative-ui.md)
- [Multi-provider Spring AI](../guides/multi-provider-spring-ai.md)
