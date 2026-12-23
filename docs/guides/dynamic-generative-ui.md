# Dynamic Generative UI (Phase 2)

spring-a2ui supports two surface generation modes so product builders can choose catalog compose vs registered-spec fill without inventing their own compose → validate → stream path. Both emit **A2UI v1.0 wire envelopes** (`"version":"1.0"`) over the same SSE endpoint (`POST /a2ui/surface/stream`). See [Migrating to v1.0](migrating-to-v1.0.md). The v0.9.1 cutover remains [Migrating to v0.9.1](migrating-to-v0.9.1.md) for the `2.x` line. **When to use which:** [ADR 002](../adr/002-in-product-surfaces.md).

## Template vs dynamic

| Mode | Property | Behavior |
|------|----------|----------|
| **Template** | `a2ui.web.runtime.generation-mode=template` | LLM selects a **host-registered** template (`selectTemplate`) and fills slots (`renderTemplate`). Fixed adjacency lists — register templates via the [Template SPI](authoring-templates.md). The library ships none. |
| **Dynamic** (library default) | `a2ui.web.runtime.generation-mode=dynamic` | LLM composes a surface from the **active** catalog via two-hop tools — no page templates. Default active catalog is the vendored **basic** v1.0 catalog; hosts can register additional catalogs via `A2UiCatalogContribution` (see [registering catalogs](registering-catalogs.md)). |

The showcase streams **dynamic** for one composed record in a host page region. The next step (approval) and other known trees use host `assemble` (no model). Template mode remains available as a frozen capability; do not demo both modes as two prints of the same form.

**Catalog note:** A2UI production apps typically define catalogs that match their design system ([a2ui.org](https://a2ui.org/guides/defining-your-own-catalog/)). spring-a2ui owns validate/generate against registered schemas; hosts author schemas + FE renderers and register them with `A2UiCatalogContribution`. See [registering catalogs](registering-catalogs.md) and [catalog ownership](../platform.md#catalog-ownership-a2ui-aligned).

## A2UI v1.0 contract

Dynamic mode always produces the same envelope sequence as template mode:

1. `createSurface` — surface id + catalogId (runtime)
2. `updateComponents` — flat adjacency-list components (`"component":"Text"` + sibling props); root id must be `"root"`
3. `updateDataModel` (optional) — `path` + JSON `value`

The runtime sets `catalogId` from request negotiation (`metadata.a2uiRendererCapabilities["1.0"].supportedCatalogIds`, or the deprecated top-level `a2uiClientCapabilities.supportedCatalogIds`). Planner tool args may include a `surfaceId` hint. The negotiated client surface id wins.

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
        Adapter->>Planner: renderA2Ui (prompt)
        Adapter->>Primary: generateA2Ui (prompt)
    end
    Primary->>Tools: generateA2Ui joins the planner
    Planner->>Tools: renderA2Ui(components, data)
    Tools->>Assembly: normalize + validate
    Assembly-->>Tools: validate full document; may emit `updateDataModel` on delta path
    Tools-->>Primary: success
    Compose-->>Client: SSE envelopes (and any post-join `updateDataModel`)
```

The planner `ChatClient` is cloned and submitted when `generate` starts, on `A2UiComposeExecutor` (`a2ui.web.runtime.compose-parallelism`, default 8). `generateA2Ui` joins that hop. A full pool runs that request's planner on the calling thread. A direct `generateA2Ui` with no hop still runs the planner inline. The planner hop reads `renderA2Ui` arguments from `stream().chatResponse()` when the model supports streaming; otherwise it falls back to `call()` ([ADR 007](../adr/007-progressive-rendering.md)).

**When surface envelopes leave the server**

| Path | When envelopes write | Typical providers |
|------|----------------------|-------------------|
| **Delta** | `createSurface` before the first accepted component, then one `updateComponents` per catalog-valid component as the argument JSON closes, then optional `updateDataModel` after `assemble` succeeds | OpenAI and Anthropic partial tool-argument chunks |
| **Whole-surface** | One `createSurface`, one `updateComponents` with every component, optional `updateDataModel`, after the planner stream completes and `assemble` accepts the document | Google GenAI, a single complete tool-call part, `call()` fallback, keyless `stream()` |

Progressive state (argument cursor, emitted component ids, commit flag) lives on the per-request `DynamicRenderSession`, not on the compose pool. When lifecycle events are on, tool progress is written as hops run; on the delta path, accepted surface envelopes may arrive before `toolProgress` marks `renderA2Ui` finished. A planner that was cancelled, or that finishes after the primary hop failed, is not the response. A client disconnect cancels the planner.

- **Primary agent** calls `generateA2Ui()` when a visual UI helps.
- **Planner** must call `renderA2Ui` exactly once with flat planner-friendly component objects. The call starts with the request. It does not wait for hop 1 output.
- Both tools are **one-shot** (`returnDirect`): the prompt asks for the call, and a successful tool result returns to the caller. The runtime does not set `tool_choice`.
- A catalog validation failure retries the planner once with those diagnostics. A second failure fails the stream. Explicit chat providers are OpenAI, Anthropic, and Google GenAI. Matrix: [multi-provider Spring AI](multi-provider-spring-ai.md). Decision: [ADR 006](../adr/006-prompt-first-generation.md).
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
output. Unicode property escapes such as `\p{XID_Start}` are rewritten in that
tool schema because OpenAI rejects them; catalog validation still applies the
UAX #31 identifier pattern after the model returns. Few-shot shapes are host-owned via `examplesText()` on
`A2UiCatalogContribution` (the vendored basic catalog ships none). Hosts may
also add domain prose via `A2UiGenerationContextContributor` beans — not by
extending core catalog types with selection metadata. The runtime does not dump
full catalog JSON into the prompt.

## Validation retry

If catalog validation fails **before** the first surface envelope (`createSurface`) is sent:

1. The runtime keeps the diagnostics from the validation failure.
2. The planner runs once more. That user prompt includes one object per diagnostic, with `code` `VALIDATION_FAILED`, `surfaceId`, `path`, and `message`.
3. A second validation failure throws `SurfaceExecutionException` with `A2UI_VALIDATION_FAILED`. The stream emits SSE `event: error`. There is no fallback surface.

After the first surface envelope is committed, there is **no** second planner call. A later validation failure ends the stream with the existing error code; envelopes already sent stay on the wire ([ADR 007](../adr/007-progressive-rendering.md)).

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
# Dynamic surface demo (default). Needs a provider key.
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
- [Agent starter](agent-starter.md) — optional host-tool facts hop before this compose path
- [REST API](../rest-api.md) — stream endpoint and configuration
