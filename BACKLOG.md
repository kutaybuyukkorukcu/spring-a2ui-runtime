# Backlog

Execution order on the A2UI **v1.0** line: **`3.0.0`** ✅ (wire cutover) → **verification framework** ✅ → **parallel two-hop compose** ✅ → **shipped-example guardrails** ✅ → **Boot 4.2 and Spring AI 2.1** ✅ → **prompt-first generation** ✅ ([ADR 006](docs/adr/006-prompt-first-generation.md)) → **progressive rendering** ✅ ([ADR 007](docs/adr/007-progressive-rendering.md)) → **`4.0.0`** (delivery measurement · LLM output evals · release) → **Later**.

ADRs: [001](docs/adr/001-streaming-surface-generation.md) · [002](docs/adr/002-in-product-surfaces.md) · [003](docs/adr/003-catalog-scoped-fail-fast.md) · [004](docs/adr/004-action-and-function-identity.md) · [005](docs/adr/005-verification-framework.md) · [006](docs/adr/006-prompt-first-generation.md) · [007](docs/adr/007-progressive-rendering.md) · [008](docs/adr/008-agent-starter-facts-hop.md) · [009](docs/adr/009-no-runtime-slot-layer.md)

**Branches:** `main` (v1.0 line) · `2.2.x` / `1.1.x` for older protocol lines.

---

## Product direction

### Vision

Be the **Spring GenUI backend runtime** for teams that need reliable, deterministic UI from **their own component catalog** on the JVM. A2UI is one wire format we validate and stream; builders keep their design system and frontend.

**Promise:** catalog-bounded **process steps** and **host-mounted page regions** in a product the host owns — compose → validate → stream → fail-fast → actions → the host write path ([ADR 002](docs/adr/002-in-product-surfaces.md)). Placement (`surfaceId`, where the renderer mounts) is host-owned; there is no runtime slot API ([ADR 009](docs/adr/009-no-runtime-slot-layer.md)). Positioning home: [`docs/platform.md`](docs/platform.md).

### Primary persona

**Enterprise Spring teams first**, plus **SaaS product builders** on Spring Boot who want GenUI as infrastructure, not a chat shell. They register production catalogs via `A2UiCatalogContribution`, bind their renderer, and own prompts and model choice.

### What we are / are not

| We are | We are not |
|--------|------------|
| Spring-native **GenUI runtime** (compose, validate, stream, actions) | The A2UI grammar owner ([a2ui.org](https://a2ui.org/)) |
| Catalog-bounded surface producer with fail-fast SSE | A foreign agent↔app protocol as core identity |
| Backend for in-product surfaces (steps and page regions) | A hosted platform, datastore, or memory service |
| Optional interop bridges later (demand-gated) | A React/chat product shell |

### Generation (shipped)

- **Dynamic (default):** two-hop tools (`generateA2Ui` → `renderA2Ui`), prompt-first, catalog validation, commit-on-emit retry. No page templates and no `tool_choice`. Parallel planner overlap and live lifecycle events ship in **`3.1.0`** ([ADR 001](docs/adr/001-streaming-surface-generation.md), [ADR 006](docs/adr/006-prompt-first-generation.md)). Progressive per-component SSE on partial tool arguments ships on **`4.0.0-SNAPSHOT`** ([ADR 007](docs/adr/007-progressive-rendering.md), [dynamic generative UI guide](docs/guides/dynamic-generative-ui.md)).
- **Template (frozen):** host-registered specs; prefer host **`assemble`** when the tree is already known.
- **Host catalog SPI:** vendored basic v1.0 catalog + `A2UiCatalogContribution`.

### Transport (decided)

Stream-only `POST /a2ui/surface/stream`, `POST /a2ui/actions`, catalog routes. Fail-fast `event: error`. Native SSE is product identity.

In flight: v1.0 renderer capabilities on the stream request ([plan](docs/plans/stream-v1-renderer-capabilities.md)).

### Prompt-first generation (`4.0.0`)

Explicit chat providers on this line: **OpenAI**, **Anthropic**, and **Google GenAI**. Dynamic compose asks for the tools in the prompt, validates against the catalog, and retries the planner once. There is no per-provider `tool_choice`. Mistral, Bedrock, and Ollama are not explicit support. Decision: [ADR 006](docs/adr/006-prompt-first-generation.md). Matrix: [multi-provider Spring AI](docs/guides/multi-provider-spring-ai.md).

### Shipped on `main` (library lines)

| Milestone | Library | Notes |
|-----------|---------|--------|
| A2UI v1.0 wire + actions/functions | **`3.0.0`** | [ADR 004](docs/adr/004-action-and-function-identity.md), [migrating guide](docs/guides/migrating-to-v1.0.md) |
| Verification framework | **`3.1.0`** | [ADR 005](docs/adr/005-verification-framework.md) — merge gate, layers #59–#68 |
| Parallel two-hop + live SSE progress | **`3.1.0`** | `a2ui.web.runtime.compose-parallelism`, `A2UiComposeExecutor` — #70–#72 |
| Keyless showcase + verification skill | **`3.1.0`** | `.cursor/skills/verify-spring-a2ui/` — #66–#67 |
| Stored model response replay (v1.0) | **`3.1.0`** | PR #32 corpus ported, no re-record — #68 |
| Shipped-example schema guardrails | **`3.1.0`** | PR #74 (after merge) |
| Mixed-flow guide (checkout/payment rule) | **`3.1.0`** | [mixed-flow guide](docs/guides/mixed-flow-in-your-app.md) — PR #76 |
| Boot 4.2 and Spring AI 2.1 | **`4.0.0-SNAPSHOT`** | On `main`. Parent 4.2.0, `spring-ai.version` 2.1.0. |
| Prompt-first generation | **`4.0.0-SNAPSHOT`** | [ADR 006](docs/adr/006-prompt-first-generation.md). No `tool_choice`. OpenAI, Anthropic, Google GenAI. |
| Progressive rendering | **`4.0.0-SNAPSHOT`** | [ADR 007](docs/adr/007-progressive-rendering.md). Planner `stream()` path, per-component emit, commit-on-emit retry. |
| HTTP data-model sync | **`4.0.0-SNAPSHOT`** | Optional `metadata.a2uiRendererDataModel` on `POST /a2ui/actions`. [ADR 004](docs/adr/004-action-and-function-identity.md), [REST API](docs/rest-api.md). |

Sample apps: [`apps/be-transform-showcase`](apps/be-transform-showcase), [`apps/fe-a2ui-demo`](apps/fe-a2ui-demo) (`@a2ui/react` 0.16.1). Not in `mvn verify`.

---

## `4.0.0` milestone

- **Delivery measurement (agent-driven PRs)** — Small per-PR log ([`docs/delivery-log.md`](docs/delivery-log.md) or a table in this section): one-shot land, fix-round count, rough compute cost. Vendor-neutral read on whether [ADR 005](docs/adr/005-verification-framework.md) merge gate and test guardrails cut rework — measures how any phased plan runs, not a budget line.
- **LLM output evals** — Golden prompts with expected UI; run OpenAI, Anthropic, and Google GenAI; grade catalog validity and validation-retry rate. Evidence for whether revisiting [ADR 006](docs/adr/006-prompt-first-generation.md) prompt-first (no per-provider `tool_choice`) pays off — forcing removal is our ADR 006 design choice, not an A2UI spec rule. The CI stored-response corpus is OpenAI-only today ([ADR 005](docs/adr/005-verification-framework.md#verification-gates-merges-evaluation-does-not)). Optional extension: re-run when a provider changes its default model.
  - **Held-out golden cases** — When the `4.0.0` eval is built, keep 3–5 golden cases aside that are never used while tuning prompts or catalog descriptions; check them before each release so the runtime is not overfit to its own eval cases.

---

## Later — residual

**`4.0.0` core is a pure UI runtime (Choice B, 2026-12-11).** Compose stays `generateA2Ui` then one-shot `renderA2Ui`. The runtime does not add a facts hop. World facts stay host tools or request `context`. The analogy is CopilotKit's planner-facing `generate_a2ui`, a UI tool that runs a secondary model for the surface ([A2UI in CopilotKit](https://docs.copilotkit.ai/generative-ui/a2ui), checked 2026-12-11). Named Google GenAI `tool_choice` is closed. [ADR 006](docs/adr/006-prompt-first-generation.md) removed per-provider forcing.

### `a2ui-agent-starter` (post-`4.0.0`)

Turnkey wiring that runs host tools on a hop before the planner lives in a companion module, `a2ui-agent-starter`. It is not part of the `4.0.0` runtime artifacts. The planner in core stays one-shot `renderA2Ui`. Host tools reach the facts hop only when named in `a2ui.agent.tools` (default empty). In flight: [plan](docs/plans/a2ui-agent-starter.md), [ADR 008](docs/adr/008-agent-starter-facts-hop.md), [guide](docs/guides/agent-starter.md).

### Other explore / non-goals

- **Runtime slot layer** (`slotId` / inline `slot` with per-region `allowedComponents` + `data`) — decided not to build ([ADR 009](docs/adr/009-no-runtime-slot-layer.md)); closed unmerged PR #93. Per-region narrowing stays on A2UI catalogs (`createSurface.catalogId`, client `supportedCatalogIds`, `inlineCatalogs`).
- **Provider prompt cache** — only where `ChatOptions` already supports it; no new provider layer.
- **Multi-surface session handoff** — docs patterns only unless demand proves runtime need.
- **Foreign-client bridge / A2A / MCP as identity** — not planned; native SSE stays the pipe.
- **First-party visualization packs / catalog marketplace** — hosts register via SPI + their FE.
- **UCP commerce adapter** — deferred post-**`4.0.0`** (host catalog + actions recipe when demand; not a first-party pack). Issue #29 closed not planned.

---

## Reliability (ongoing)

- Structured redacted logging for validation diagnostics.
- Metrics: dynamic generation, validation retry, hop timers (`a2ui.dynamic.hop`), action routing ([ADR 004](docs/adr/004-action-and-function-identity.md)).

---

## Verification map

Merge gate and layers: [ADR 005](docs/adr/005-verification-framework.md). Manual showcase and Vite demo drives (no provider key): `.cursor/skills/verify-spring-a2ui/`.