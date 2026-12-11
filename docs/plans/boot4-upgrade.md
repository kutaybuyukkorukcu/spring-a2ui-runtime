# Boot 4.2 and Spring AI 2.1 upgrade

> **Forcing steps in this plan are superseded by [ADR 006](../adr/006-prompt-first-generation.md) (2026-12-11).** Dynamic compose does not set `tool_choice`. Do not retarget `A2UiForcedToolChoiceFactory`; that class is removed. Explicit providers are OpenAI, Anthropic, and Google GenAI. The Boot 4 / Spring AI 2.1 bump itself is a separate change.

Status: implemented on `cursor/boot4-upgrade-pr1-b5a0` (PR 1). Merged `origin/main` after #76 and #77; spike sections below remain historical context from the plan doc landing on `main`.

Branch for this plan: the docs PR that adds this file. Implementation branches start only after the owner answers the decisions below.

Scratch branch `cursor/boot4-spike-scratch-568e` is local. Do not push it and do not open a PR from it.

Checked 2026-12-06 against Spring Boot **4.2.0** (GA 2026-11-20) and Spring AI **2.1.0** (GA 2026-11-20). Spring AI 2.1.0 is the latest stable 2.x and is built on Boot 4.2. Boot 4.0.10 and 4.1.3 are older lines. They do not carry the 2.1 tool-argument streaming contract, so they are not the target.

## In

- Parent `spring-boot-starter-parent` **4.2.0**.
- `spring-ai.version` **2.1.0**.
- Java baseline stays **21**. Boot 4.2 requires Java 17 and supports through Java 27 ([system requirements](https://docs.spring.io/spring-boot/system-requirements.html)). CI already uses 21. No JDK bump.
- Compile and test repair so `mvn verify -B -ntp` is green with the same dynamic forcing matrix this runtime has on Spring AI 1.1.8, minus providers whose artifacts no longer exist.
- One follow-up that turns on named Google GenAI tool choice.

## Out

- Facts hop.
- Progressive rendering (partial surfaces on the SSE wire).
- A 3.x maintenance branch cut. That is an owner git operation, not a code change in the upgrade PRs.
- The Maven Central release that publishes `4.0.0`. That cut is its own change after the upgrade is green.
- Other repositories.
- Moving catalog validation onto json-schema-validator 3.x.

## Done

- This spike: BOM bump, `mvn verify`, and the provider reading below.

## Constraints

- A2UI wire envelopes, SSE event names, catalog membership checks, and fail-fast error codes stay as they are. [ADR 001](../adr/001-streaming-surface-generation.md) still emits surface envelopes only after `generate` returns. [ADR 003](../adr/003-catalog-scoped-fail-fast.md) still means this catalog, one validator, one compose module.
- Do not adopt Spring AI's transitive `com.networknt:json-schema-validator:3.0.1`. Pin **1.5.2** in reactor `dependencyManagement` so a Boot host does not override core. Validator 3.0.1 removes `ValidationMessage` and `SchemaValidatorsConfig`. Core calls both.
- `A2UiForcedToolChoiceFactory` stays classpath-conditional reflection. There is still no provider SPI.
- Each implementation PR is green under `mvn verify -B -ntp` before the next starts.
- Lane: implementation is `composer-2.5`. A design question that changes wire, fail-fast, or the public A2UI types returns to the design lane. Do not use a fast model.

## Breakage inventory

Scratch parent: Boot **3.4.1 → 4.2.0**, Spring AI **1.1.8 → 2.1.0**, `<java.version>` left at 21. JDK on the spike was 21.0.13. Maven 3.8.7.

### Run 1 — BOM only

`mvn verify -B -ntp -fae` fails before compilation. Maven cannot assign a version to artifacts the 2.1.0 BOM no longer publishes. Confirmed 404 on Maven Central for both jars.

| Module | Cause |
| --- | --- |
| `a2ui-runtime-spring-starter` | `spring-ai-vertex-ai-gemini` has no version. Optional dependency at `packages/a2ui-runtime-spring-starter/pom.xml`. |
| `a2ui-runtime-spring-web-starter` | Same missing Vertex artifact, plus `spring-ai-azure-openai` (test scope). |

The 2.1.0 BOM still publishes `spring-ai-vertex-ai-embedding` and `spring-ai-azure-store`. It does not publish a Vertex Gemini chat module or a native Azure OpenAI chat module. The [2.1.0 GA post](https://spring.io/blog/2026/11/20/spring-ai-2-1-0-GA-available-now) is the release this spike used. The removal matches what [multi-provider Spring AI](../guides/multi-provider-spring-ai.md) already recorded for 2.0.2, and it is still true on 2.1.0.

### Run 2 — drop the two missing artifacts, then `mvn verify -B -ntp -fae`

Those three dependency entries were removed on the scratch tree only, so the reactor could compile. Java sources were not changed. Reactor result:

| Module | Result |
| --- | --- |
| Reactor POM | SUCCESS |
| `a2ui-runtime-core` | SUCCESS. Tests run: **167**, failures 0, errors 0, skipped 0. |
| `a2ui-runtime-spring-starter` | FAILURE at `compile`. Maven compiler plugin 3.16.0 reported **3** errors and stopped. |
| `a2ui-runtime-spring-web-starter` | SKIPPED. Banned because starter failed. |
| `apps/be-transform-showcase` | SKIPPED. Same reason. |

The three errors Maven printed:

- `OpenAiChatOptionsCustomizer`: package `org.springframework.ai.openai.api` does not exist (`ResponseFormat`).
- Same file: cannot find symbol `ResponseFormat`.
- `VertexAiGeminiChatOptionsCustomizer`: package `org.springframework.ai.vertexai.gemini` does not exist.

Core staying green is the Jackson 2 fact. Boot 4.2 manages Jackson 3 (`tools.jackson`, jackson-bom **3.1.8**) and still manages Jackson 2 (jackson-2-bom **2.21.8**). Core uses `com.fasterxml.jackson.databind` and `A2UiJacksonModule`. Those tests passed on the Boot 4.2 parent, including the pinned v1 envelope schema tests. Core does not have to move to Jackson 3 for this upgrade to compile.

`spring-boot-starter-web` still exists at 4.2.0 (the artifact resolves). This repo does not have to rename it to `spring-boot-starter-webmvc` for compilation. The [Boot 4.0 migration guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide) describes the modular starters. The web slice annotations did move. See the test section below.

### Direct javac, same classpath

The Maven compiler plugin hid cascading errors. `javac --release 21 -Xmaxerrs 500` on the starter main sources reported **23** errors. Later modules were compiled only after a local probe stubbed the four starter classes that do not compile (`OpenAiChatOptionsCustomizer`, `AnthropicChatOptionsCustomizer`, `VertexAiGeminiChatOptionsCustomizer`, and `ChatOptions.copy()` in `GenericChatOptionsCustomizer`) and passed `ChatOptions.mutate()` into `ChatClientRequestSpec.options`. Those stubs were not kept. They exist so the inventory below includes web and showcase, which run 2 never reached.

#### `a2ui-runtime-spring-starter` main

| Call site | 2.1.0 fact |
| --- | --- |
| `OpenAiChatOptions.fromOptions` | Removed. Options are immutable. Use `mutate()`. [Upgrade notes](https://docs.spring.io/spring-ai/reference/upgrade-notes.html) (2.0: `copy()` and `fromOptions` removed). |
| `setModel`, `setTemperature`, `setTopP`, `setSeed`, `setMaxTokens`, `setMaxCompletionTokens` | Removed on `OpenAiChatOptions`. Builder methods remain. `javap` of `spring-ai-openai-2.1.0.jar`. |
| `org.springframework.ai.openai.api.ResponseFormat` | Package `org.springframework.ai.openai.api` is gone. `ResponseFormat` is `OpenAiChatModel.ResponseFormat`. The OpenAI module is the official OpenAI Java SDK (`com.openai:openai-java-core` 4.101.0 on the 2.1.0 POM). |
| `AnthropicChatOptions.fromOptions` and `setModel` / `setTemperature` / `setTopP` / `setMaxTokens` | Same removal. Builder still has `temperature`, `topP`, `topK`, and `model`. `model` takes `com.anthropic.models.messages.Model`, not `String`. |
| Anthropic sampling | Upgrade notes for 2.1.0: temperature, topP, and topK on the request are discarded and a warning is logged. The builder methods are still present. |
| `VertexAiGeminiChatOptions` | Class is gone with the chat artifact. `ConditionalOnClass` in `A2UiRuntimeAutoConfiguration` is a string, so it compiles, and the bean never matches. |
| `ChatOptions.copy()` | Removed. `ChatOptions` has `mutate()` and `builder()` only. `GenericChatOptionsCustomizer` calls `copy()`. |
| `CopyOnlyChatOptions` in the customizer test | Fails because a `ChatOptions` implementation must implement `mutate()`. |

#### `a2ui-runtime-spring-web-starter` main

After the starter stubs, main had two errors, both `ChatClientRequestSpec.options`:

- `DynamicGenerationAdapter` passes `ChatOptions` into `.options(...)`.
- `A2UiDynamicTools` does the same for the planner hop.

On 2.1.0 the method is `<B extends ChatOptions.Builder<?>> ChatClientRequestSpec options(B customizer)` (`ChatClient.java` in the 2.1.0 sources). Pass `options.mutate()`, not the immutable options object.

`toolCallbacks(ToolCallback...)` still compiles and is deprecated for removal. The replacement on the same interface is `tools(...)`. `toolNames` is already gone (`DynamicGenerationAdapterTest` calls it). Spring AI 2.0 removed `toolNames()` with `SpringBeanToolCallbackResolver` ([upgrade notes](https://docs.spring.io/spring-ai/reference/upgrade-notes.html)).

`A2UiForcedToolChoiceFactory` compiles. It looks up `OpenAiApi$ChatCompletionRequest$ToolChoiceBuilder`, `AnthropicApi$ToolChoiceTool`, and the Mistral enum by reflection. The first two classes are absent from the 2.1.0 jars, so the lookup fails at runtime even though compilation succeeds. That is the forcing repair inside the first implementation PR, not a later one. Tests that import those classes do not compile:

- `ForcedToolChoiceWireTest` (`OpenAiApi.builder()`, `AnthropicApi.builder()`, `.openAiApi(...)`, `.anthropicApi(...)`, `.options(ChatOptions)`).
- `A2UiForcedToolChoiceFactoryTest` (`AnthropicApi.ToolChoiceTool`).
- `A2UiAnthropicDynamicStreamIntegrationTest` (`org.springframework.ai.anthropic.api`).

OpenAI and Anthropic chat model builders are now `openAiClient(OpenAIClient)` and `anthropicClient(AnthropicClient)`.

Mistral still has `MistralAiApi` and `MistralAiChatModel.builder().mistralAiApi(...)`.

#### Test slices (web starter and showcase)

Boot 4 moved the slice annotations. Confirmed by the class files in the 4.2.0 jars, not only by the missing old packages.

| Old import | 4.2.0 type | Starter to add |
| --- | --- | --- |
| `org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient` | `org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient` | `spring-boot-starter-webflux-test` (brings `spring-boot-webtestclient`) |
| `org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc` | `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc` | `spring-boot-starter-webmvc-test` |
| `org.springframework.boot.test.web.client.TestRestTemplate` | `org.springframework.boot.resttestclient.TestRestTemplate` | pulled by `spring-boot-starter-webmvc-test` via `spring-boot-resttestclient` |

Affected web tests include the stream, action, catalog, function ingress, lifecycle, template, dynamic, Anthropic dynamic, fail-closed, and stored-response slices. Showcase tests: `KeylessShowcaseProfileTest`, `HealthControllerTest`, `RuntimeSurfaceE2ETest`.

`@MockBean` is not used. `RuntimeSurfaceE2ETest` already uses `@MockitoBean`. No `@MockBean` rename in this repo.

#### Showcase

Main sources compiled, including `ScriptedSurfaceChatModel` (`AssistantMessage.builder().toolCalls`, `ToolCallingManager.executeToolCalls`, `returnDirect`). The keyless model does not depend on the removed provider API packages.

`ShowcaseCatalogContributionExampleTest` does not compile on the showcase classpath. `dependency:tree` resolves `com.networknt:json-schema-validator:3.0.1` through `spring-ai-client-chat`. That jar has `Error` and `ExecutionConfig`. It does not have `ValidationMessage`. Core's own module keeps 1.5.2 because the dependency version is explicit there, which is why the 167 core tests passed. A Boot application loses that pin by mediation. The first implementation PR puts 1.5.2 in reactor `dependencyManagement`.

#### Not reached

No Boot test context started. `A2UiWebAutoConfiguration` injects `com.fasterxml.jackson.databind.ObjectMapper` and exposes a Jackson 2 `Module` bean. Boot 4 auto-configures a Jackson 3 `JsonMapper`. A Jackson 2 `ObjectMapper` bean comes from `spring-boot-jackson2`, which the migration guide marks deprecated. SSE writing goes through the injected `ObjectMapper` in `A2UiSseEventMapper`. The first PR has to prove a `@SpringBootTest` still emits the same event JSON. Prefer an explicit Jackson 2 `ObjectMapper` bean the runtime already knows how to use. Do not switch SSE or catalog JSON to Jackson 3 in this stack.

`internalToolExecutionEnabled` is not called in this repo. Spring AI 2.0 removed it from `ChatOptions`. Nothing to delete.

## Provider forcing on Spring AI 2.1.0

Read from the 2.1.0 sources jars and the current reference docs. "Named" means the runtime can require `generateA2Ui` or `renderA2Ui` by name. "Any" means the provider can only require some tool, which is safe because each hop registers one tool.

| Provider | 1.1.8 today | 2.1.0 | What the first green PR does | Follow-up |
| --- | --- | --- | --- | --- |
| OpenAI, and OpenAI-compatible servers that honor `tool_choice` | Named | Named. `OpenAiChatModel.parseToolChoice` accepts `ChatCompletionToolChoiceOption` or a JSON string `{"type":"function","function":{"name":"..."}}`. `ToolChoiceBuilder` is gone. [OpenAI chat](https://docs.spring.io/spring-ai/reference/api/chat/openai-chat.html) still documents that JSON form. | Retarget the reflection. Matrix unchanged. | None for forcing. |
| Anthropic direct | Named `ToolChoiceTool` | Named, via `com.anthropic.models.messages.ToolChoiceTool`. [Anthropic chat](https://docs.spring.io/spring-ai/reference/api/chat/anthropic-chat.html) shows `ToolChoiceTool.builder().name(...)`. `AnthropicApi` is gone. | Retarget the reflection. Sampling fields are discarded by Spring AI if set. | Owner decision on temperature below. |
| Mistral native | `any` | `any` / `auto` / `none` only. Enum `MistralAiApi.ChatCompletionRequest.ToolChoice` in the 2.1.0 sources. The [Mistral property table](https://docs.spring.io/spring-ai/reference/api/chat/mistralai-chat.html) also describes a named function JSON. That value is not a member of the Java enum this runtime sets. | Keep `ANY` and one tool per hop. | Do not promise a named Mistral force. |
| Google GenAI | Fail-closed | Named, as `ToolChoice` mode `ANY` plus `allowedFunctionNames`. Present since 2.0.1. [Google GenAI chat](https://docs.spring.io/spring-ai/reference/api/chat/google-genai-chat.html). `GoogleGenAiChatModel` copies those names onto `FunctionCallingConfig` only for `ANY` and `VALIDATED`. | Stay fail-closed. | Second PR. |
| Vertex Gemini chat | Fail-closed | Chat artifact removed. Embeddings remain. | Delete the customizer and the classpath entry. Document the gap. | No native force on this line. |
| Bedrock Converse | Fail-closed | Still no tool choice. `BedrockProxyChatModel` builds `ToolConfiguration` from tool definitions only. [Bedrock Converse](https://docs.spring.io/spring-ai/reference/api/chat/bedrock-converse.html) documents tool calling and does not document a tool-choice field. | Stay fail-closed. | None for forcing. Deltas are a later phase. |
| Azure OpenAI native | Fail-closed | Chat artifact removed. | Delete the test dependency. Forcing stays on the OpenAI client when the Azure endpoint honors `tool_choice`. | None. |
| Ollama native | Fail-closed | `OllamaChatOptions` has tool callbacks and no tool choice. [Ollama chat](https://docs.spring.io/spring-ai/reference/api/chat/ollama-chat.html) points at the OpenAI-compatible endpoint for tools. | Stay fail-closed on the native client. | None for forcing. |

## What this unlocks for progressive rendering

Spring AI 2.1 streams tool-argument deltas as a partial `ToolCallPart`. The official contract is [Streaming Tool Call Arguments](https://docs.spring.io/spring-ai/reference/api/tools.html) and the 2.1.0 [upgrade notes](https://docs.spring.io/spring-ai/reference/upgrade-notes.html) ("New: Streaming Contract for Parts").

Providers that emit those deltas: **Anthropic, OpenAI Chat Completions, OpenAI Responses, Bedrock Converse, DeepSeek**.

A partial part is not a tool call. `getToolCalls()` and `hasToolCalls()` skip it. `ToolCallingManager` does not execute it. The complete call arrives later at the same index. `ChatClient` passes the chunks through on `stream().chatResponse()`. `.stream().content()` is unchanged because the delta has no text. `.call()` still returns only the completed exchange.

Checked in the 2.1.0 sources, and not in the delta list:

- Ollama stamps tool calls complete. The class comment says Ollama streams them whole.
- Mistral adds one `ToolCallPart` per tool call and then `stamp()`. It does not call `stampToolCallDelta`.
- Google GenAI stamps streamed parts. It is not in the upgrade-note list of argument-delta models.

This runtime's dynamic path uses `ChatClient.prompt()...call().content()`. It never sees a partial `ToolCallPart`. After the upgrade, the deltas exist for OpenAI, Anthropic, and Bedrock. The runtime still does not read them. Progressive rendering stays a later phase: per-component catalog checks before emit, and a new decision on fail-fast and the single validation retry mid-stream ([ADR 001](../adr/001-streaming-surface-generation.md), [ADR 003](../adr/003-catalog-scoped-fail-fast.md)). That phase gets its own design pass. It is not a commit on the bump PR.

DeepSeek is not a provider this runtime forces. The delta support is noted so the later phase does not treat it as a compose provider.

## Must not change

- SSE event names and the order rule: surface envelopes after `generate` returns. Lifecycle events already stream while hops run. That stays.
- Catalog validation, the pinned v1 envelope schema, and fail-fast error codes (`TOOL_CHOICE_UNAVAILABLE` included).
- Public A2UI message and action types in `a2ui-runtime-core`.
- The 3.1 behavior for a host that stays on Boot 3.4 and Spring AI 1.1.8. They stay on the 3.x line.
- Wire JSON produced by `A2UiJacksonModule`. Do not retarget it at Jackson 3 inside this stack.

## Stacked PRs

Two implementation PRs. Each ends with `mvn verify -B -ntp` green. The second branches from the first.

### PR 1 — Boot 4.2 and Spring AI 2.1, behavior held

Size: **large**. Lane: **composer-2.5**. Risk tier: **2** (dependency line, auto-configuration, provider options in the public customizer types, the multi-provider guide). Not a release cut. Not a concurrency change. Do not touch `A2UiIngressDeduper`, `A2UiPendingRendererCalls`, or compose threading except where a signature change forces a compile fix.

Scope:

1. Parent 4.2.0, Spring AI 2.1.0, Java 21 unchanged.
2. `dependencyManagement` pin `com.networknt:json-schema-validator:1.5.2` so Spring AI's 3.0.1 does not win on a Boot host. Re-run the showcase schema test against that pin.
3. Remove `spring-ai-vertex-ai-gemini` and `spring-ai-azure-openai`. Remove `VertexAiGeminiChatOptionsCustomizer` and its auto-config bean. Update the multi-provider guide: Vertex chat and native Azure OpenAI are absent on this line. OpenAI-compatible Azure and the Google OpenAI-compatible base URL stay as recipes, with the same "the server must honor `tool_choice`" limit.
4. Customizers use `mutate()` / builders. `GenericChatOptionsCustomizer` stops calling `copy()`. `ChatClient` call sites pass `options.mutate()` and `tools(...)`.
5. Retarget forcing reflection: OpenAI named JSON or `ChatCompletionNamedToolChoice`; Anthropic `ToolChoiceTool`; Mistral `ANY`. Empty options are still never returned. Fail-closed stays for Google GenAI, Bedrock, and Ollama until a later PR says otherwise.
6. Test slices move to the Boot 4.2 packages and starters above.
7. Prove one `@SpringBootTest` SSE body still matches the current envelopes (keyless showcase profile is the existing test). Wire an explicit Jackson 2 `ObjectMapper` if the context no longer provides one.
8. Library `revision` stays `3.1.0-SNAPSHOT` until the owner accepts `4.0.0`. Do not publish.

Exit: `mvn verify` green. Forcing matrix matches the table above. No new provider starts succeeding.

### PR 2 — Google GenAI named tool choice

Size: **medium**. Lane: **composer-2.5**. Risk tier: **2**. Depends on PR 1. One provider, one new force path, guide row changes from fail-closed to forced.

Scope:

- `GoogleGenAiChatOptions.ToolChoice` mode `ANY` and `allowedFunctionNames` of `generateA2Ui` or `renderA2Ui`.
- Reflection in `A2UiForcedToolChoiceFactory`, same fail-closed shape when the class is absent.
- A mocked request test that the GenAI client sends `functionCallingConfig` with that mode and name, if the 2.1 client can be pointed at a local server the way OpenAI and Anthropic already are. If it cannot, the PR stops at the options object and says so. Do not call a live Google API.
- Guide row and the BACKLOG table move Google GenAI to named force. Vertex, Bedrock, native Azure, and native Ollama stay fail-closed.

Exit: `mvn verify` green. A Google GenAI classpath no longer produces `TOOL_CHOICE_UNAVAILABLE` for dynamic compose.

### Not in this stack

Progressive rendering. Design lane first (`grok-4.7-high`), because it changes when bytes hit the SSE wire and how fail-fast works mid-stream. Size **large**. Tier at least **2**, and **3** if the design shares mutable surface state across the compose pool. Start only after PR 1 is green. PR 2 is not a prerequisite. The deltas PR 1 sits on are OpenAI, Anthropic, and Bedrock.

Facts hop stays ahead of this stack in the backlog order until the owner says otherwise. This plan does not reorder that.

## Risk tier per step

| Step | Tier | Why |
| --- | --- | --- |
| This plan doc | 0 | Docs only. |
| PR 1 | 2 | Boot and Spring AI majors, auto-config, public customizer types, guide contract. Validator behavior is held by the 1.5.2 pin. |
| PR 2 | 2 | A provider that today fail-closes starts forcing a tool. Guide promise changes. |
| Later progressive rendering | 2, or 3 if compose-pool state is shared | New SSE timing and a fail-fast decision. |
| `4.0.0` publication | 3 | Release cut. One cross-check then, not on this plan. |

## Rough size

| PR | Size | Lane |
| --- | --- | --- |
| PR 1 | Large. Four Maven modules, reflection, test slices, one Jackson bean decision, one dependency pin. | composer-2.5 |
| PR 2 | Medium. One provider and its tests and guide row. | composer-2.5 |
| Progressive rendering | Large. Separate design. | grok-4.7-high, then composer-2.5 |

## How the spike was run

Local worktree only.

1. Parent `4.2.0`, `spring-ai.version` `2.1.0`, Java 21 left alone.
2. `mvn verify -B -ntp -fae` → POM failure (run 1).
3. Removed the Vertex and Azure dependency entries that have no 2.1.0 artifact. `mvn verify -B -ntp -fae` → core 167 tests green, starter compile failure, web and showcase skipped (run 2).
4. `javac -Xmaxerrs 500` for the errors Maven's compiler plugin did not print, then a throwaway stub so web and showcase sources could be compiled. Stubs were reverted.
5. `javap` and the 2.1.0 `-sources` jars for tool choice and `StreamingParts`. Docs fetched the same day from the links above.
