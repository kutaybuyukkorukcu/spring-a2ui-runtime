# Dynamic Generative UI (Phase 2)

spring-a2ui supports two surface generation modes so product builders can choose catalog compose vs registered-spec fill without inventing their own compose → validate → stream path. Both emit **A2UI v1.0 wire envelopes** (`"version":"1.0"`) over the same SSE endpoint (`POST /a2ui/surface/stream`). See [Migrating to v1.0](migrating-to-v1.0.md). The v0.9.1 cutover remains [Migrating to v0.9.1](migrating-to-v0.9.1.md) for the `2.x` line. **When to use which:** [ADR 002](../adr/002-in-product-surfaces.md).

## Template vs dynamic

| Mode | Property | Behavior |
|------|----------|----------|
| **Template** | `a2ui.web.runtime.generation-mode=template` | LLM selects a **host-registered** template (`selectTemplate`) and fills slots (`renderTemplate`). Fixed adjacency lists — register templates via the [Template SPI](authoring-templates.md). The library ships none. |
| **Dynamic** (library default) | `a2ui.web.runtime.generation-mode=dynamic` | LLM composes a surface from the **active** catalog via two-hop tools — no page templates. Default active catalog is the vendored **basic** v1.0 catalog; hosts can register additional catalogs via `A2UiCatalogContribution` (see [registering catalogs](registering-catalogs.md)). |

The showcase streams **dynamic** for the composed slot (`mig-311`). The next step (approval) and other known trees use host `assemble` (no model). Template mode remains available as a frozen capability; do not demo both modes as two prints of the same form.

**Catalog note:** A2UI production apps typically define catalogs that match their design system ([a2ui.org](https://a2ui.org/guides/defining-your-own-catalog/)). spring-a2ui owns validate/generate against registered schemas; hosts author schemas + FE renderers and register them with `A2UiCatalogContribution`. See [registering catalogs](registering-catalogs.md) and [catalog ownership](../platform.md#catalog-ownership-a2ui-aligned).

## A2UI v1.0 contract

Dynamic mode always produces the same envelope sequence as template mode:

1. `createSurface` — surface id + catalogId (runtime)
2. `updateComponents` — flat adjacency-list components (`"component":"Text"` + sibling props); root id must be `"root"`
3. `updateDataModel` (optional) — `path` + JSON `value`

The runtime sets `catalogId` from request negotiation (`a2uiClientCapabilities.supportedCatalogIds`). Planner tool args may include a `surfaceId` hint. The negotiated client surface id wins.

Dynamic values are native JSON or `{"@path":"/..."}` — not BoundValue wrappers.

## Two-hop tool flow

Dynamic generation uses a primary agent plus an inner planner (two-hop tools):

```mermaid
sequenceDiagram
    participant Client
    participant Compose as SpringAiSurfaceRuntime
    participant Adapter as DynamicGenerationAdapter
    participant Primary as Primary ChatClient
    participant Tools as A2UiDynamicTools
    participant Planner as Planner ChatClient
    participant Assembly as A2UiDynamicAssemblyService

    Client->>Compose: POST /a2ui/surface/stream
    Compose->>Adapter: generate
    par overlapped hops
        Adapter->>Planner: forced renderA2Ui
        Adapter->>Primary: forced generateA2Ui
    end
    Primary->>Tools: generateA2Ui joins the planner
    Planner->>Tools: renderA2Ui(components, data)
    Tools->>Assembly: normalize + validate
    Assembly-->>Tools: `createSurface` + `updateComponents` + `updateDataModel` (catalog + root id "root")
    Tools-->>Primary: success
    Compose-->>Client: SSE envelopes
```

The planner `ChatClient` is cloned and submitted when `generate` starts, on `A2UiComposeExecutor` (`a2ui.web.runtime.compose-parallelism`, default 8). `generateA2Ui` joins that hop. A full pool runs that request's planner on the calling thread. A direct `generateA2Ui` with no hop still runs the planner inline. Surface envelopes are returned only after the join. When lifecycle events are on, tool progress is written to the stream as each tool starts and finishes, and the surface envelopes follow that progress. A planner that was cancelled, or that finishes after the primary hop failed, is not the response. A client disconnect cancels the planner.

- **Primary agent** calls `generateA2Ui()` when a visual UI helps.
- **Planner** must call `renderA2Ui` exactly once with flat planner-friendly component objects. The call starts with the request. It does not wait for hop 1 output.
- Both tools are **one-shot** (`returnDirect`): Spring AI executes the forced tool and returns to the caller. It does not send the success string back under the same forced tool choice, which would make the model call the same tool again.
- The force is provider-specific and fail-closed. OpenAI (and OpenAI-compatible servers) and Anthropic send a named `tool_choice`. Native Mistral sends `any`. Vertex, Google GenAI, Bedrock Converse, native Azure OpenAI, and native Ollama fail the stream with `TOOL_CHOICE_UNAVAILABLE` on Spring AI 1.1.8. Matrix: [multi-provider Spring AI](multi-provider-spring-ai.md).
- **`A2UiDynamicComponentNormalizer`** coerces a few legacy planner shapes, then produces flat v1.0 `ComponentDefinition`s for assembly (thin sanitize only).
- **`responseFormat=NONE`** in dynamic mode. Tool calling is incompatible with global `JSON_OBJECT`.
- Response format modes are `NONE` and `JSON_OBJECT` only. There is no `JSON_SCHEMA` mode. Dynamic compose constrains planner output with the `renderA2Ui` tool schema.

Session state travels via Spring AI **`ToolContext`** (never `ThreadLocal`).

## Planner system prompt assembly

Dynamic mode builds the planner system prompt in two layers:

| Layer | Contents |
| ----- | -------- |
| **Static prefix** | Hard requirements, compact component digest (`required:` / `allowed:` per type), catalog rules text, optional host examples |
| **Dynamic suffix** | User content and context hints for this request |

The `renderA2Ui` tool schema remains the structural constraint on planner
output. Few-shot shapes are host-owned via `examplesText()` on
`A2UiCatalogContribution` (the vendored basic catalog ships none). Hosts may
also add domain prose via `A2UiGenerationContextContributor` beans — not by
extending core catalog types with selection metadata. The runtime does not dump
full catalog JSON into the prompt.

## Validation retry

If assembled messages fail `A2UiMessageValidator`, or adjacency checks in the
dynamic normalizer (unknown child ids, cycles, duplicate ids):

1. The runtime keeps the diagnostics from the validation failure.
2. The planner runs once more. That user prompt includes one object per diagnostic, with `code` `VALIDATION_FAILED`, `surfaceId`, `path`, and `message`.
3. A second validation failure throws `SurfaceExecutionException` with `A2UI_VALIDATION_FAILED`. The stream emits SSE `event: error`. There is no fallback surface.

Unrelated errors (e.g. planner never calling `renderA2Ui`, parse/transform failures) are **not** retried.

Micrometer meters (also via Actuator: `GET /actuator/metrics/<name>` when `metrics` is exposed):

| Metric | When |
|--------|------|
| `a2ui.dynamic.hop` | One compose `ChatClient.call`. Tag `hop` is `primary` or `planner`. `primary` excludes time blocked in the planner join. A validation retry records another `planner` sample |
| `a2ui.dynamic.surface.generated` | Successful dynamic assembly |
| `a2ui.dynamic.validation.failed` | First validation failure (before retry) |
| `a2ui.dynamic.validation.retry.success` | Retry produced valid messages |
| `a2ui.dynamic.validation.retry.failed` | Retry still invalid or produced no surface |
| `a2ui.generation.context.chars` | Planner static-prefix character length (digest + rules + examples) |

## Running the showcase

The `be-transform-showcase` app defaults to **dynamic** (one composed record,
then host-assembled approval). `application-template.yml` is a
frozen-capability smoke, not the hero.

```bash
# Dynamic slot demo (default). Needs a provider key.
./mvnw -pl apps/be-transform-showcase spring-boot:run

# Template mode (optional smoke). Needs a provider key.
./mvnw -pl apps/be-transform-showcase spring-boot:run -Dspring-boot.run.arguments="--spring.profiles.active=template"

# Keyless profile. No provider key. One fixed surface on POST /a2ui/surface/stream.
./mvnw -pl apps/be-transform-showcase spring-boot:run -Dspring-boot.run.arguments="--spring.profiles.active=keyless"
```

Profile files:

- `application.yml` — `spring.profiles.default: dynamic`
- `application-template.yml` — `generation-mode: template`
- `application-dynamic.yml` — `generation-mode: dynamic`
- `application-keyless.yml` — dynamic mode, OpenAI auto-configuration off, scripted tool-call answer

## Frontend demo toggle

The `fe-a2ui-demo` app reads `VITE_A2UI_GENERATION_MODE` (default `dynamic`):

```bash
npm run dev

# Template smoke
VITE_A2UI_GENERATION_MODE=template npm run dev
```

Start the backend with the matching profile so generation mode aligns on both sides.

## Error diagnostics

SSE error events include `errorCode` and message. Validation failures use `A2UI_VALIDATION_FAILED`. The runtime does not emit partial or fallback surfaces on error.

Example:

```
event: error
data: {"error":"Dynamic surface failed validation","errorCode":"A2UI_VALIDATION_FAILED"}
```

## Further reading

- [Getting started](getting-started.md) — dependency to first SSE stream
- [REST API](../rest-api.md) — stream endpoint and configuration
