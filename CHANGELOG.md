# Changelog

All notable changes to spring-a2ui-runtime are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project aims to follow [Semantic Versioning](https://semver.org/).

Library **`3.0.0`** and newer continue the A2UI **v1.0** line. They break **`2.2.x`**, which speaks A2UI v0.9.1. Stay on **`2.2.x`** for A2UI v0.9.1. See [Migrating to v1.0](docs/guides/migrating-to-v1.0.md). The `1.1.x` line remains A2UI v0.8 Legacy.

## [Unreleased]

## [4.0.0] — unreleased

Major line on **Spring Boot 4.2.0** and **Spring AI 2.1.0** (Java 21). A2UI v1.0 wire, SSE event names, and catalog validation stay as on **3.1.x**. Dynamic compose is prompt-first ([ADR 006](docs/adr/006-prompt-first-generation.md)). Explicit chat providers are OpenAI, Anthropic, and Google GenAI.

### Host migration (breaking)

- **`a2ui-agent-starter` host tools are opt-in.** `a2ui.agent.tools` lists the tool names the facts hop may offer. The default is empty, so a host that adds the module and registers `@Tool` beans no longer exposes those tools until it names them. Unknown names fail startup. This module is still `4.0.0-SNAPSHOT`.
- **`a2ui-agent-starter` facts hop builds its own `ChatClient`.** The hop takes a `ChatModel` and passes only allow-listed tools. One `ChatModel` bean is used as-is. No `ChatModel` bean fails startup. Several beans need `a2ui.agent.chat-model` or a `ChatModel` bean named `a2UiFactsHopChatModel`; otherwise startup fails and lists the candidates. The hop's `ToolCallingManager` resolves only allow-listed callbacks, so tool-resolution fallback cannot run an unlisted tool. Host `ChatClient.Builder` default tools and advisors stay on compose. Host memory or logging advisors apply to the hop only when registered as `a2UiFactsHopAdvisor`. Spring AI confirmation properties and `ToolCallConfirmationPolicy` beans still apply. A host `ToolCallingManager` bean does not apply to the facts hop.
- **Java 21** required (unchanged from 3.1.x).
- **Spring Boot 4.2** and **Spring AI 2.1** on the classpath; replace Boot 3 test starters (`@AutoConfigureMockMvc` → `org.springframework.boot.webmvc.test.autoconfigure.*`, WebTestClient → `webtestclient`, `TestRestTemplate` → `resttestclient`).
- **`ChatOptions.copy()`** removed upstream — policy code uses **`mutate()`**; hosts that wrap options the same way must follow Spring AI 2.1.
- **Vertex AI Gemini chat** and **native Azure OpenAI chat** starters are not published on Spring AI 2.x — remove those dependencies. Google means **Google GenAI**, which the host supplies.
- **Dynamic compose no longer sets `tool_choice`.** Prompts ask for `generateA2Ui` and `renderA2Ui`. Catalog validation retries the planner once. `TOOL_CHOICE_UNAVAILABLE` and `A2UiForcedToolChoiceFactory` are removed. `A2UiProviderType` is OpenAI, Anthropic, Google GenAI, and unknown.
- **Anthropic deterministic policy** no longer sets temperature, topP, or topK (Spring AI 2.1 drops them on the wire).
- **`a2ui-runtime-core`** uses **networknt json-schema-validator 3.x** (`SchemaRegistry` / `Error`). Align with Spring Boot 4 / Spring AI’s transitive validator; do not pin 1.5.x over core.
- **Host JSON is isolated from A2UI wire JSON** — Boot 4’s default Jackson 3 mapper handles host MVC; A2UI SSE and dynamic assemble use internal **`A2UiWireObjectMapper`** (Jackson 2 + `A2UiJacksonModule`). Do not rely on the runtime registering a global Jackson 2 `ObjectMapper` or reordering `HttpMessageConverter`s.
- Hand-built **`OpenAiChatModel`** beans must supply both sync and **async** OpenAI clients (`openAiClient` + `openAiClientAsync`) on Spring AI 2.1.

### Added

- **`a2ui-agent-starter`** — optional companion module. One host-tool facts hop before compose; results land on request `context.instructions`. Core artifacts stay a UI runtime ([ADR 008](docs/adr/008-agent-starter-facts-hop.md), [guide](docs/guides/agent-starter.md)). Host tools reach the model only when named in `a2ui.agent.tools`.
- **Stream SecurityContext propagation** — when Spring Security is on the classpath, `POST /a2ui/surface/stream` copies the request `SecurityContext` onto facts-hop, compose, and planner-pool threads, then restores the worker afterwards. That includes lifecycle compose, which starts after the facts hop returns. Host tools read the signed-in user from `SecurityContextHolder`, not from a model-supplied argument. Spring Security stays optional.
- **v1.0 renderer capabilities on stream.** `POST /a2ui/surface/stream` accepts optional sibling `metadata.a2uiRendererCapabilities` keyed by protocol version (`"1.0"` → `supportedCatalogIds`, optional `inlineCatalogs`). When both that key and top-level `a2uiClientCapabilities` are present, the v1.0 metadata entry wins. Malformed `metadata` or `a2uiRendererCapabilities` is SSE `INVALID_CLIENT_EVENT`.
- **HTTP data-model sync.** `POST /a2ui/actions` accepts optional sibling `metadata`. When `metadata.a2uiRendererDataModel` is present and valid, `A2UiActionHandler.handle(action, requestId, rendererDataModel)` receives it. Requests without metadata are unchanged. Malformed metadata is HTTP 400 `INVALID_CLIENT_EVENT`. The renderer data model is not host authority.
- **`A2UiSseStreamJsonGoldenTest`** and golden `v1-surface-envelopes.sse` — guardrail that surface envelope SSE JSON matches the Jackson 2 `A2UiJacksonModule` path used on the wire after Boot 4’s Jackson 3 defaults.
- **`A2UiHostJacksonIsolationIntegrationTest`** — host Jackson 3 stays default for MVC; `A2UiWireObjectMapper` owns SSE bytes; `done` frame is exactly `event:done` / `data:[DONE]`.
- **`verification/host-validator-resolution`** — Boot 4 host classpath resolves validator **3.x** through Spring AI before `a2ui-runtime-core`.

### Changed

- **Caller-scoped action idempotency.** Event replay keys are `(callerScope, idempotencyKey, confirmationSatisfied)`. Function replay keys are `(callerScope, surfaceId, functionCallId)`. A second authenticated principal that reuses the same key or `functionCallId` runs its own work and does not receive the first caller's stored result, join the first caller's in-flight call, or get HTTP 400 that leaked the key. The same caller retrying still replays. Default scope is `HttpServletRequest.getUserPrincipal().getName()`, or the unauthenticated anonymous scope when there is no principal. Anonymous callers still dedupe among themselves. A principal named `anonymous` does not share that bucket. Hosts override `A2UiCallerScopeResolver` for a JWT claim or tenant id. Cap, TTL, and eviction are unchanged. See [ADR 004](docs/adr/004-action-and-function-identity.md).
- Top-level stream field **`a2uiClientCapabilities`** is deprecated. Current clients keep working; new clients send `metadata.a2uiRendererCapabilities`.
- Reactor **`revision`** is **`4.0.0-SNAPSHOT`**.
- Core catalog validation migrates to **json-schema-validator 3.x** (`A2UiNetworkntSchemas` bridges Jackson 2 trees to tools.jackson for schema evaluation).
- Web starter exposes qualified **`A2UiWireObjectMapper`** for SSE and dynamic assemble; stream returns `Flux<ServerSentEvent<String>>` with JSON string `data` lines.

### Fixed

- **Showcase SSE error assertion.** `RuntimeSurfaceE2ETest.shouldRejectSurfaceStreamWithMissingContent` waits for MockMvc async dispatch and asserts the lifecycle fail-fast sequence `runStarted`, `runError`, `error`, `done`. Reading the body before dispatch could see a partial stream.

### Removed

- `VertexAiGeminiChatOptionsCustomizer` and optional `spring-ai-vertex-ai-gemini` dependency.

## [3.1.0] — unreleased

Minor release on the A2UI **v1.0** line: verification framework on the merge gate, parallel dynamic compose, live SSE lifecycle during hops, and stricter shipped-example guardrails. Wire and public API stay compatible with **`3.0.0`** except for new configuration properties and observability.

### Added

- **Merge gate and verification layers** ([ADR 005](docs/adr/005-verification-framework.md), PRs #59–#68): CI on every pull request with one `mvn verify`; PR template and review-guide headings enforced in CI (#65); integration tests validate every emitted SSE envelope and every `POST /a2ui/actions` success array against the pinned v1.0 `agent_to_renderer.json` schema (#59); docs-accuracy test against loaded types (#60); jqwik property sequences on `A2UiIngressDeduper` and `A2UiPendingRendererCalls` (#62); ADR 004 rule-to-test traceability (#63); ArchUnit rules on library packages (#64); stored model responses replayed through the real v1.0 compose path, ported from PR #32 without re-record (#68).
- **Keyless showcase profile** (`spring.profiles.active=keyless`) and **repo-local verification skill** at `.cursor/skills/verify-spring-a2ui/` — drive HTTP/SSE on port 5001 without a provider key (#66–#67).
- **Parallel two-hop dynamic compose** — planner `renderA2Ui` starts on a bounded executor when the primary hop starts; `generateA2Ui` joins the planner task. Micrometer timer `a2ui.dynamic.hop` with tag `hop` (`primary`, `planner`) per `ChatClient.call` (#70–#72).
- **Configuration** — `a2ui.web.runtime.compose-parallelism` (default `8`, minimum `1`). Fixed pool `a2ui-compose-N`, shut down with dynamic compose beans. Template mode does not create the pool. Documented in [REST API](docs/rest-api.md) and [dynamic generative UI](docs/guides/dynamic-generative-ui.md).
- **Live lifecycle on SSE** — when stream lifecycle events are enabled, `toolProgress` and related collector events are written to the SSE flux as each hop runs; surface envelopes still follow the joined planner result (#72).
- **Shipped-example guardrails** (PR #74) — `A2UiPinnedV1EnvelopeSchema`; build tests fail on RAW v1.0 example drift in showcase few-shots, `META-INF/a2ui/fixtures/*`, golden wire tests, and replay accepts.

### Changed

- **Dynamic compose threading** — overlapping primary and planner hops reduces wall-clock versus serial two-hop calls; when the pool is saturated, `CallerRunsPolicy` runs the planner on the calling thread so output matches the overlapped path (#71).
- **Planner cancellation** — failed primary hop, primary hop that never calls `generateA2Ui`, and client disconnect cancel the planner task; cancelled planner output is never emitted (#71–#72).
- **Showcase and docs examples** — planner-visible few-shots and canonical guides use v1.0 shapes (`@path`, `caption`/`body`, object `action`); legacy shapes remain only in labeled normalizer or replay inputs (#74).

### Fixed

- **Hop timer recording** — a Micrometer failure while timing a hop no longer replaces the underlying compose error (#70).
- **Example drift** — pre-v1.0 `{path}` bindings in showcase catalog few-shots no longer teach shapes the vendored v1.0 basic catalog rejects (#74).

### Packages

Published to Maven Central when the owner tags **`3.1.0`**:

- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-core:3.1.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-starter:3.1.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-web-starter:3.1.0`

## [3.0.0] — 2026-11-29

Breaking release of the A2UI **v1.0** line. Wire, actions, and functions break **`2.2.x`** (A2UI v0.9.1).

### Changed

- **Sample FE** — `apps/fe-a2ui-demo` uses `@a2ui/react` and `@a2ui/web_core` **0.16.1** with the v1.0 basic catalog. Actions, `callAgentFunction`, and `rendererFunctionResponse` are the renderer's outbound envelopes (`"version":"1.0"`). Demo apps are not in the library test suite.
- **`callAgentFunction` routing follows A2UI v1.0 Current** ([ADR 004](docs/adr/004-action-and-function-identity.md), [a2ui-project/a2ui#3735](https://github.com/a2ui-project/a2ui/pull/3735)). `callFunction.catalogId` is required. A call without it is `INVALID_FUNCTION_CALL`, and the runtime no longer guesses the catalog from registered beans or catalog definitions. A `rendererOnly` function that the renderer forwards runs the registered `A2UiAgentFunction`. With no bean, it stays `INVALID_FUNCTION_CALL`. An `A2UiAgentFunction` bean may target a `rendererOnly` catalog entry. Beans for `agentOnly` or `requiresUserActivation` entries still fail startup. `A2UiAgentFunctionRegistry.classify` takes an `A2UiFunctionId`.
- **Nested calls in `callRendererFunction` follow the agent caller boundary** ([ADR 004](docs/adr/004-action-and-function-identity.md), [a2ui-project/a2ui#4336](https://github.com/a2ui-project/a2ui/pull/4336)). Before a frame is sent, the runtime checks every `@call` object in `args` and every `${...}` call in a `formatString` template. A nested `rendererOnly` or `requiresUserActivation` call fails with `INVALID_FUNCTION_CALL`, the same error as a forbidden target. A nested call without `catalogId` runs in the surface default from an earlier `createSurface` in the same response or stream, or in the call's catalog when the call names no surface. `A2UiRendererCallGuard.prepareOne` is removed. Use `prepare` or `batch()`.
- **A2UI v1.0 actions and functions.** Envelope version is `1.0`. The basic catalog id is the v1.0 URL, served at `GET /a2ui/catalogs/basic`. `A2UiUserAction` is `A2UiAction`. `actionNames()` is `eventNames()`. HTTP 200 success is a JSON array of agent→renderer envelopes. `A2UiActionResponse` is removed. Event identity is the event name. Function identity is `(catalogId, @call)`. Host `rendererOrAgent` functions are `A2UiAgentFunction` beans. Basic-catalog functions stay on the frontend. `POST /a2ui/actions` accepts `action`, `callAgentFunction`, `rendererFunctionResponse`, and `error`. `UNKNOWN_ACTION` and `UNKNOWN_FUNCTION` are different codes. Idempotency is process-local (`X-A2UI-Idempotency-Key` for events, `functionCallId` for functions). A confirmed retry is a new call. Routing meters gain `kind`, `outcome`, and `name`. See [Migrating to v1.0](docs/guides/migrating-to-v1.0.md).
- **v1.0 component ids and mixin keys.** Component ids are UAX #31 identifiers. `user_card` is valid. `user-card` fails `INVALID_COMPONENT_ID` at compose and at template assemble. Mixin keys on a component are `@checks`, `@catalogId`, `@accessibility`, and `@metadata`. Bare `checks`, `catalogId`, `accessibility`, and `metadata` fail `UNKNOWN_PROP`. `@metadata.extensions` keys are UAX #31 identifiers. `createSurface.theme` is removed. A payload that still sends `theme` fails parse. `createSurface.catalogId` and a function call's `catalogId` stay bare.
- **Dynamic compose tool forcing is partially done and paused.** One-shot `generateA2Ui` / `renderA2Ui` stay forced and `returnDirect`. The Spring AI BOM is **1.1.8** (GA), still on Spring Boot 3.4.1. OpenAI, including OpenAI-compatible servers, sends a named `tool_choice` (`ToolChoiceBuilder.function`; the old `FUNCTION` helper is gone). Anthropic sends `tool_choice` `{"type":"tool","name":...}`. Native Mistral sends `any` (still no function name). Vertex Gemini, Google GenAI, Bedrock Converse, native Azure OpenAI, and native Ollama fail the stream with `TOOL_CHOICE_UNAVAILABLE`. No Boot 3 Spring AI release exposes tool choice for those clients. Google GenAI forcing and the removal of the Vertex Gemini and native Azure OpenAI chat modules are in Spring AI 2.x, which needs Boot 4 and is not taken. Bedrock and Ollama still have no tool choice there either. The active provider is the configured chat model property, or the only provider `ChatOptions` type on the classpath. Google documents an OpenAI-compatible Gemini base URL (`https://generativelanguage.googleapis.com/v1beta/openai/`) as an interim route; their function-calling sample sends `tool_choice` `auto`. Matrix: [multi-provider Spring AI](docs/guides/multi-provider-spring-ai.md).
- **Planner retry feedback.** The one validation retry sends `VALIDATION_FAILED` objects (`code`, `surfaceId`, `path`, `message`) to the planner. The catalog code stays in `message`. SSE after a second failure stays `A2UI_VALIDATION_FAILED`. Fail-fast and the single retry are unchanged. The runtime passes the negotiated surface id.
- **Identity language** — we are a **runtime**, not a platform. Page placements are **slots**, not islands ([ADR 002](docs/adr/002-in-product-surfaces.md), [CONTEXT.md](CONTEXT.md))
- **Catalog few-shots** — vendored basic catalog ships no `examples.txt`; planner few-shots are host-owned via `A2UiCatalogContribution.examplesText()`. Showcase registers a closed Button + Text sibling graph (complete `components` array) as a host contribution
- **Showcase** — slot workspace lists only composed record `mig-311`; `cfg-204` is no longer selectable; `submit_change` still host-assembles `ops-approval` (no model)
- **Sample FE** — slot workspace only (compose then assemble); pin basic-catalog tokens to the light host chrome and render Text markdown so headings are not raw `##`
- **Docs** — MVP demo plan folded
- **Response format** — `ResponseFormatMode` stays `NONE` and `JSON_OBJECT`. `JSON_SCHEMA` is not a mode and does not bind. Dynamic compose still uses the `renderA2Ui` tool schema.

### Fixed

- **Dynamic compose one-shot tools** — `generateA2Ui` and `renderA2Ui` return directly after one execution so forced OpenAI `tool_choice` cannot loop the same tool until TPM death
- **Dangling child ids** — planner graphs that reference a missing id (e.g. Button `child: "submitText"` with no such component) are `A2UI_VALIDATION_FAILED` and retried once with diagnostics, instead of a non-retried `TRANSFORM_FAILED`

### Removed

- **v0.8 buffer and client-event shims.** `A2UiClientEvent.userAction()`, `SurfaceState.isRenderingBegun()`, `setRenderingBegun(boolean)`, and `setRootComponentId(String)` are gone. Use `action()` and `isCreated()`. This is a source break for any host that still called those methods. The action payload stays on JSON property `action`.

### Migration

See [Migrating to v1.0](docs/guides/migrating-to-v1.0.md). Stay on **`2.2.x`** for A2UI v0.9.1.

### Packages

Published to Maven Central:

- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-core:3.0.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-starter:3.0.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-web-starter:3.0.0`

## [2.2.0] — 2026-08-29

Minor release of the **A2UI v0.9.1** line: architecture revisions, generate / govern / execute, runtime hardening. Wire stays v0.9.1 (source-compatible with `2.1.0`).

### Added

- **Generation context** — compact catalog planner digest, `A2UiGenerationContext` / `A2UiGenerationContextContributor`, optional host `examplesText()` ([dynamic generative UI](docs/guides/dynamic-generative-ui.md))
- **Action allow-list** — handlers declare `actionNames()`; deny-unknown at assemble and `POST /a2ui/actions` when any names are registered ([hosting actions](docs/guides/hosting-actions.md))
- **Application policy** — `A2UiActionPolicy` confirmation hook and `A2UiSurfacePolicy` hidden component types (not `A2UiGenerationPolicy`)

### Fixed

- **Catalog `$ref` inlining** — `#/$defs/DynamicStringList` is no longer matched as `DynamicString` (ChoicePicker `value` accepts string arrays / `{path}`)
- **Stream fail-fast** — OpenAI forced tool choice throws `TOOL_CHOICE_UNAVAILABLE` when OpenAI types are present but construction fails; when OpenAI types are absent, compose continues with empty ChatOptions for other providers; SSE `error` payloads are JSON-safe; dynamic sanitize rejects blank/null planner nodes; template `renderTemplate` must match `selectTemplate`; transform success is counted once per run
- **ChatOptions policy apply** — null policy fields no longer wipe host token/seed limits; `NONE` clears OpenAI response format and Vertex JSON mime; Generic customizer fails when a setter is missing
- **Catalog schema locality** — empty schema is `UNKNOWN_COMPONENT_TYPE`; catalog id is derived from `createSurface` when context omits it; returned schemas and root data-model maps are copies; nested `UpdateDataModel` patches copy immutable maps

### Removed

- **`A2UiGenerationContextKey`** — unused cache key; `A2UiGenerationContext` is static prefix + dynamic suffix only

### Changed

- **Unused 2.x knobs** — `a2ui.web.basePath`, `a2ui.web.stream.timeoutMs`, and advisor `failFast` / `messageValidation` are deprecated (unread; no remapping). Compose adapters, tools, sessions, and the core normalizer are documented as internal
- **Architecture revisions (Waves A–C)** — fail-fast type checks are catalog-scoped; action acks use the shared validator and `forVersionAndCatalog`; one compose module (`SpringAiSurfaceRuntime`) with a single generation-mode adapter (unused-mode tools/prompts are not started); dynamic normalizer, catalog `$ref` inlining, and `A2UiSurfaceBuffer.apply` live in core. Spring AI 2.0 / Boot 4 stays later ([ADR 003](docs/adr/003-catalog-scoped-fail-fast.md))
- **Identity** — in-product surfaces (process steps and page islands); chat is a capability of native SSE, not the promise ([ADR 002](docs/adr/002-in-product-surfaces.md))
- **Path roles** — dynamic compose for unknown structure (engineering gravity); template mode frozen; host `assemble` for known trees
- **Docs** — platform, cookbook, action round-trip, README, BACKLOG product direction aligned to ADR 002
- **Showcase** — payments-api workspace: known record `cfg-204` host-assembled ($0), unknown record `mig-311` dynamically composed from case context; one island; host ledger write gate (`submit_change` / `approve` / `reject` only; no empty-context defaults; decision buttons bind `changeId`)
- **Form capture** — TextField `value` path is required; submit Buttons must declare `action.event.context` maps; showcase handler persists submitted values (including notes/rollback/risk) into the next assembled surface
- **Templates** — library no longer ships bootstrap templates (`text-card`, `hero-cta`, `form-login`, `weather-card`). Register your own via `A2UiTemplateCustomizer`; the registry starts empty

### Packages

Published to Maven Central:

- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-core:2.2.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-starter:2.2.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-web-starter:2.2.0`

## [2.1.0] — 2026-08-09

Minor release: **platform builder batteries** — Template SPI, host A2UI catalog registration SPI, decision/capture docs + HITL showcase, ops and multi-provider guides. Wire stays A2UI **v0.9.1** (source-compatible with `2.0.0`).

### Added

- **Template SPI** — `A2UiTemplateCustomizer`, `A2UiFixedSurfaceSpec`, registry builder so hosts register controlled layouts without forking bootstrap templates ([authoring templates](docs/guides/authoring-templates.md))
- **Host A2UI catalog SPI** — `A2UiCatalogContribution`, `A2UiCatalogRegistry.withContributions`, injectable `A2UiRequestCatalogNegotiator` for validate/generate against host schemas ([registering catalogs](docs/guides/registering-catalogs.md))
- **Docs-as-product** — golden-path cookbook, FE design-system binding, flow-recompose, action round-trip, ops/diagnostics, multi-provider Spring AI
- **Showcase** — ops HITL primary (`approve` / `reject` / `confirm` / `primary_action`) plus context-shaped intake; `ops-approval` template

### Packages

Published to Maven Central:

- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-core:2.1.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-starter:2.1.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-web-starter:2.1.0`

## [2.0.0] — 2026-08-03

Hard cutover to **A2UI v0.9.1 Current**. Breaking release vs `1.1.x` (v0.8 Legacy).

### Changed

- Wire ops: `createSurface` / `updateComponents` / `updateDataModel` / `deleteSurface` (no `beginRendering`)
- Flat components (`"component":"Text"` + sibling props); native JSON or `{"path"}` (no BoundValue / DataEntry)
- Basic catalog (`BASIC_V0_9`); route `GET /a2ui/catalogs/basic-v0.9`
- Client events: JSON property `action` (not `userAction`)
- MIME `application/a2ui+json`; version field `v0.9.1`
- Demo FE on `@a2ui/react/v0_9` (`MessageProcessor` / `A2uiSurface`)
- Library SemVer **`2.0.0`** (breaking)

### Migration

See [docs/guides/migrating-to-v0.9.1.md](docs/guides/migrating-to-v0.9.1.md). Stay on **`1.1.x`** for Legacy v0.8 clients.

### Packages

Published to Maven Central:

- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-core:2.0.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-starter:2.0.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-web-starter:2.0.0`

## [1.1.1] — 2026-07-31

Patch for dynamic-mode reliability on the A2UI **v0.8** GA line.

### Fixed

- Force primary-hop `generateA2Ui` via `MethodToolCallback` + forced tool choice so dynamic mode cannot skip surface generation or call planner-only `renderA2Ui`
- Fail-fast tool errors: `ToolExecutionExceptionProcessor` rethrows `SurfaceExecutionException` instead of swallowing them into model-visible tool results
- Aggregate Spring AI `Advisor` beans via `orderedStream` so ordering stays deterministic under auto-config

### Packages

Published to Maven Central:

- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-core:1.1.1`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-starter:1.1.1`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-web-starter:1.1.1`

## [1.1.0] — TBD

First **A2UI v0.8 GA** of this runtime after the early Central `1.0.0` drop.
Prefer **1.1.1** for new integrations.

**Verified:** `mvn verify -B -ntp` green on release branch; semantic-repair APIs absent from `packages/`.

### Added

- Stream-only surface generation over SSE (`POST /a2ui/surface/stream`)
- Template generation mode (`generation-mode=template`) with registered surface templates
- Dynamic generation mode (`generation-mode=dynamic`) via two-hop tools, thin v0.8 assembly, catalog property validation, and bounded validation retry
- Fail-fast SSE `event: error` (no silent fallback surfaces)
- Catalog serving and action endpoint (`GET /a2ui/catalogs/standard-v0.8`, `POST /a2ui/actions`)
- Micrometer counters for dynamic generation / validation
- Public docs: README, getting started, REST API reference, contributing / security / CoC

### Changed

- Semantic repair of invalid LLM component shapes removed; invalid output fails validation (and may retry once) instead of being patched server-side

### Packages

Published to Maven Central:

- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-core:1.1.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-starter:1.1.0`
- `com.kutaybuyukkorukcu.a2ui.runtime:a2ui-runtime-spring-web-starter:1.1.0`

### Known limitations

- OpenAI-first via Spring AI (other providers later)
- A2UI surface SSE only for this release line
- A2UI v0.9 not supported yet
- Custom consumer template SPI not yet documented as a first-class extension point

## [1.0.0] — 2026-05

Early publish of this repository to Maven Central (pre–Phase 0–2.5 GA).
Kept for history; use **2.0.0** for v0.9.1 (or **1.1.1** for Legacy v0.8).

[3.1.0]: https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/releases/tag/3.1.0
[3.0.0]: https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/releases/tag/3.0.0
[2.2.0]: https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/releases/tag/2.2.0
[2.1.0]: https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/releases/tag/2.1.0
[2.0.0]: https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/releases/tag/2.0.0
[1.1.1]: https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/releases/tag/1.1.1
[1.1.0]: https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/releases/tag/1.1.0
[1.0.0]: https://repo1.maven.org/maven2/com/kutaybuyukkorukcu/a2ui/runtime/
