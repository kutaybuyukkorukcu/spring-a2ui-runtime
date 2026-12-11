# Backlog

Execution order on the A2UI **v1.0** line: **`3.0.0`** ✅ (wire cutover) → **verification framework** ✅ → **parallel two-hop compose** ✅ → **shipped-example guardrails** ✅ → **Boot 4 / Spring AI 2.1** (PR 1 of [boot4-upgrade plan](docs/plans/boot4-upgrade.md)) → **`4.0.0` release** → **Later** (Google GenAI named forcing → facts hop → progressive rendering; residual).

ADRs: [001](docs/adr/001-streaming-surface-generation.md) · [002](docs/adr/002-in-product-surfaces.md) · [003](docs/adr/003-catalog-scoped-fail-fast.md) · [004](docs/adr/004-action-and-function-identity.md) · [005](docs/adr/005-verification-framework.md)

**Branches:** `main` (v1.0 line) · `2.2.x` / `1.1.x` for older protocol lines.

---

## Product direction

### Vision

Be the **Spring GenUI backend runtime** for teams that need reliable, deterministic UI from **their own component catalog** on the JVM. A2UI is one wire format we validate and stream; builders keep their design system and frontend.

**Promise:** catalog-bounded **process steps** and page **slots** in a product the host owns — compose → validate → stream → fail-fast → actions → the host write path ([ADR 002](docs/adr/002-in-product-surfaces.md)). Positioning home: [`docs/platform.md`](docs/platform.md).

### Primary persona

**Enterprise Spring teams first**, plus **SaaS product builders** on Spring Boot who want GenUI as infrastructure, not a chat shell. They register production catalogs via `A2UiCatalogContribution`, bind their renderer, and own prompts and model choice.

### What we are / are not

| We are | We are not |
|--------|------------|
| Spring-native **GenUI runtime** (compose, validate, stream, actions) | The A2UI grammar owner ([a2ui.org](https://a2ui.org/)) |
| Catalog-bounded surface producer with fail-fast SSE | A foreign agent↔app protocol as core identity |
| Backend for in-product surfaces (steps and slots) | A hosted platform, datastore, or memory service |
| Optional interop bridges later (demand-gated) | A React/chat product shell |

### Generation (shipped)

- **Dynamic (default):** two-hop tools (`generateA2Ui` → forced `renderA2Ui`), catalog vocabulary only — no page templates. Parallel planner overlap and live lifecycle events ship in **`3.1.0`** ([ADR 001](docs/adr/001-streaming-surface-generation.md)).
- **Template (frozen):** host-registered specs; prefer host **`assemble`** when the tree is already known.
- **Host catalog SPI:** vendored basic v1.0 catalog + `A2UiCatalogContribution`.

### Transport (decided)

Stream-only `POST /a2ui/surface/stream`, `POST /a2ui/actions`, catalog routes. Fail-fast `event: error`. Native SSE is product identity.

### Dynamic tool forcing (shipped / paused)

On Spring AI **2.1.0** / Boot **4.2.0** ( **`4.0.0-SNAPSHOT`** on `main`):

| Provider | Status |
|----------|--------|
| OpenAI (+ OpenAI-compatible, e.g. Groq) | ✅ named `tool_choice` |
| Anthropic | ✅ named `tool_choice` |
| Native Mistral | ✅ `any` |
| Vertex Gemini chat, native Azure OpenAI chat | ❌ module removed — use OpenAI-compatible client |
| Google GenAI, Bedrock Converse, native Ollama | ⏸ `TOOL_CHOICE_UNAVAILABLE` (named GenAI forcing is PR 2) |

Matrix: [multi-provider Spring AI](docs/guides/multi-provider-spring-ai.md).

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

Sample apps: [`apps/be-transform-showcase`](apps/be-transform-showcase), [`apps/fe-a2ui-demo`](apps/fe-a2ui-demo) (`@a2ui/react` 0.16.1). Not in `mvn verify`.

---

## Later — residual

**Sequencing (locked):** host compose tools (facts hop) → Spring AI 2.x / Boot 4 → progressive rendering. Facts hop vs upgrade order: **TBD by owner**.

### Host compose tools (facts hop)

**After** parallel two-hop (shipped in **`3.1.0`**). World facts stay **host tools or request `context`**, not runtime internet. Host tools may run on a **facts hop before the planner**; planner stays one-shot forced `renderA2Ui`.

### Spring AI 2.x / Boot 4 upgrade

Unlocks provider forcing as far as Spring AI 2.1 supports (Google GenAI named; Bedrock still has no tool choice) and tool-argument deltas for progressive rendering. [ADR 003](docs/adr/003-catalog-scoped-fail-fast.md): do not bump BOM first without scheduling this. Execution plan, from the 2026-12-06 spike against Boot **4.2.0** and Spring AI **2.1.0**: [Boot 4 / Spring AI 2.1](docs/plans/boot4-upgrade.md).

### Progressive rendering

Blocked on Boot 4 tool-argument streaming. Per-component catalog validation before emit; revisit fail-fast and the single validation retry mid-stream ([ADR 001](docs/adr/001-streaming-surface-generation.md), [ADR 003](docs/adr/003-catalog-scoped-fail-fast.md)).

### HTTP data-model sync

With `createSurface.sendDataModel: true`, v1.0 expects `a2uiRendererDataModel` in transport metadata on renderer→agent messages. `POST /a2ui/actions` has no metadata carrier yet ([ADR 004](docs/adr/004-action-and-function-identity.md), [rest-api](docs/rest-api.md)).

### Other explore / non-goals

- **Native structured output** — evaluate Spring AI `outputSchema` / OpenAI `text.format` json_schema as an alternative to forced tool choice; check catalog schema size vs strict-mode limits per provider.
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

Merge gate and layers: [ADR 005](docs/adr/005-verification-framework.md). Manual showcase drives (no provider key): `.cursor/skills/verify-spring-a2ui/`.