# ADR 007: Progressive surface rendering

| Status | Accepted |
|--------|----------|
| Date | 2026-12-11 |
| Owner decision | 2026-12-16 Kutay: commit-on-emit. After the first surface envelope, later validation failures end the stream with the existing error code; envelopes already sent stay; no `deleteSurface`; no second planner call. |
| Deciders | spring-a2ui maintainers |
| Complements | [ADR 001](001-streaming-surface-generation.md) (stream-only SSE, fail-fast) · [ADR 003](003-catalog-scoped-fail-fast.md) (this catalog, one validator) · [ADR 006](006-prompt-first-generation.md) (prompt-first, one validation retry) |

The code on `main` (`4.0.0-SNAPSHOT`) is moving to **Confirmation before implementation** in this ADR: progressive envelopes ship on the planner stream path while validation stays catalog-scoped and fail-fast.

## Context

Dynamic compose runs two one-shot tools, `generateA2Ui` then `renderA2Ui`. The planner hop calls `ChatClient.prompt()...call().content()`. `A2UiDynamicAssemblyService.assemble` validates the whole document, then `SpringAiSurfaceRuntime` writes `createSurface`, `updateComponents`, and optional `updateDataModel` ([native A2UI v1.0 order](../guides/dynamic-generative-ui.md)). A catalog failure retries the planner once and then fails the stream ([ADR 006](006-prompt-first-generation.md)). Nothing from that attempt is on the SSE wire yet, so the retry is invisible to the renderer.

Spring AI 2.1 can deliver `renderA2Ui` arguments before the tool call is complete. This runtime does not read those chunks. The primary hop stays on `call()`. Template mode stays on `call()`.

### What 2.1.0 actually returns

Checked 2026-12-11 against the 2.1.0 jars this reactor resolves (`spring-ai.version` is `2.1.0`).

`ChatClient.StreamResponseSpec` exposes three methods:

- `chatClientResponse()` returns `Flux<ChatClientResponse>`.
- `chatResponse()` returns `Flux<ChatResponse>`.
- `content()` returns `Flux<String>` and keeps only non-empty assistant text.

Tool-argument chunks have no text. `content()` drops them. The planner has to read `stream().chatResponse()`.

`AssistantMessage.getParts()` includes every part. `getToolCalls()` and `hasToolCalls()` skip a `ToolCallPart` when `StreamingParts.isPartial(part)` is true (`AssistantMessage` in `spring-ai-model-2.1.0`). A partial part has attribute `partial` set to `true` (`StreamingParts.PARTIAL_ATTRIBUTE`). `StreamingParts` states that a partial `ToolCallPart` is an argument delta, that `ToolCallingManager` does not treat it as a tool call, and that the complete part arrives later at the same index. `MessageAggregator` still delivers the partial chunk to the subscriber. It only skips the partial when it builds the aggregate. `ToolCallingAdvisor.adviseStream` forwards that flux, then runs the tool if the aggregate `hasToolCalls()`. `returnDirect` ends the turn there.

`ToolCall.arguments()` on a partial part is that chunk's fragment, not the accumulated JSON.

- OpenAI Chat Completions (`OpenAiChatModel.StreamAccumulator.toolCallDelta` in `spring-ai-openai-2.1.0`) puts the chunk's `function.arguments` on the part. The first delta carries the id and the name. Later deltas repeat them beside their own fragment. A server that omits the tool index produces no delta. The merged complete part still arrives.
- Anthropic (`AnthropicChatModel.StreamingState.toolCallDelta` in `spring-ai-anthropic-2.1.0`) puts `input_json_delta.partial_json` on the part. `message_delta` then emits one complete `ToolCallPart` whose arguments are the accumulated JSON.

A complete part's `arguments()` is the full JSON object. The reader replaces its buffer with that string. It does not append the complete part onto the fragments.

Google GenAI is not a compile dependency ([ADR 006](006-prompt-first-generation.md)). The same 2.1.0 sources artifact on Maven Central (`spring-ai-google-genai-2.1.0-sources`) shows `GoogleGenAiChatModel.stampParts` calling `StreamingPartIndexer.stamp`. That method stamps a `ToolCallPart` as complete. It does not call `stampToolCallDelta`. A host-supplied Google GenAI model therefore delivers one whole `ToolCallPart` and no partial argument delta.

`ChatModel.stream(Prompt)` defaults to `UnsupportedOperationException` with the message `streaming is not supported`. The keyless `ScriptedSurfaceChatModel` implements `stream()` for the planner hop (one complete `renderA2Ui` part) and keeps `call()` for the primary hop.

The vendored v1.0 schema already allows the wire shape this ADR uses. `createSurface` may omit the component tree and send it later in `updateComponents`. `UpdateComponentsMessage` may be sent more than once for the same `surfaceId`, after `createSurface`. One component in the sequence must have id `root`. `updateDataModel` follows a created surface. The event names stay `createSurface`, `updateComponents`, `updateDataModel`, `error`, and `done`.

## Decision

**Read `renderA2Ui` from `stream().chatResponse()`.** Keep the tool callback and `returnDirect`. The stream reader does not call `renderA2Ui`. `ToolCallingAdvisor` does, after the chunks, on a real `ChatClient`. Tests that mock the request spec keep invoking `renderA2Ui` themselves, as they do around `call()` today.

**Two paths, one validator.**

1. **Delta path.** At least one partial `ToolCallPart` named `renderA2Ui` arrived for this call id. The reader appends each fragment to a buffer owned by that request. When an object in the top-level `components` array closes, the reader validates that object and may emit it. A later complete part replaces the buffer with the full arguments. The reader then emits any top-level component in that document that was not already sent and that passes the one-component checks. Those writes finish before `ToolCallingAdvisor` runs `renderA2Ui`. `assemble` checks that same complete document.
2. **Whole-surface path.** No partial fragment arrived. The reader emits nothing while the chunks flow. The existing `assemble` validates the full document. On success the runtime emits one `createSurface`, one `updateComponents` with every component, and optional `updateDataModel`. Google GenAI takes this path. So does an OpenAI-compatible server that sends the call in one complete part, and so does `call()` when `stream` throws `UnsupportedOperationException`.

`call()` remains the fallback for a `ChatModel` that does not implement `stream`. The primary hop and template mode stay on `call()`.

### Per-component validation before emit

Fail-fast stays this catalog ([ADR 003](003-catalog-scoped-fail-fast.md)). The reader validates one closed component with the same checks `assemble` uses for a component, before any SSE write for that component:

- `A2UiDynamicComponentNormalizer` for that object
- `A2UiMessageValidator.validateSingle` on one `updateComponents`, with `A2UiValidationContext.forCatalog(catalogId)`
- `A2UiAssembleGate` for that component
- `A2UiComponentVisibility` for that component

A failure produces no envelope for that component. The global type union stays out of this path. Pass `forCatalog` with the session catalog id.

`createSurface` is sent immediately before the first accepted component, with the negotiated `surfaceId` and `catalogId`. The runtime still pins the surface id. The planner's `surfaceId` hint is not the wire id.

`updateDataModel` is sent only after `assemble` accepts the full document. Data that appears in the argument JSON before the array closes stays off the wire until then. The envelope order on a successful delta stream is `createSurface`, one `updateComponents` per accepted component, then optional `updateDataModel`.

`assemble` still returns the full message list on the delta path. The runtime's write after `assemble` is the part of that list that was not already sent. Components already sent stay as the per-component `updateComponents` events. What remains is `updateDataModel` when `data` is non-empty, and nothing when `data` is omitted or empty. An empty post-generate list after a surface envelope was sent is a successful stream. `compose` does not report `TRANSFORM_FAILED` for that list.

That choice follows the envelopes already written on this attempt. It does not follow whether a partial argument delta was observed. A delta that never closed a component still takes the whole-surface write once `assemble` accepts the document.

`call()` is the fallback only when streaming is refused before any chunk and before any surface envelope, and the refusal is `UnsupportedOperationException` whose message contains `streaming is not supported`. That fallback clears the attempt's progressive cursor first, so the `call()` result is written as a whole surface. A later `UnsupportedOperationException`, including one after the first envelope, does not start a second planner call.

When the delta path ends without `renderA2Ui` having stored rendered messages, `assemble` runs once on the complete argument document captured from the stream, the same as the whole-surface path.

The whole-surface path keeps today's single `updateComponents`.

Sequence rules that need the full list stay on `assemble`. The one that matters here is a component with id `root`. A missing `root` fails `assemble` with `A2UI_VALIDATION_FAILED` and the diagnostic `UNKNOWN_ROOT_COMPONENT`. The reader does not invent a second error code.

### Mid-stream failure

**Commit on the first surface envelope.**

Before that envelope, `A2UI_VALIDATION_FAILED` follows [ADR 006](006-prompt-first-generation.md). The session drops its buffer and its rendered messages. The planner runs once more with those diagnostics. A second failure fails the stream. The renderer saw no surface envelope from the failed attempt.

After that envelope, the runtime does not start the retry. A later component that fails catalog checks, a gate or visibility rejection, a missing `root`, or a complete document that disagrees with a component already sent, fails the stream with the existing error code (`A2UI_VALIDATION_FAILED`, `COMPONENT_NOT_ALLOWED`, or `TRANSFORM_FAILED`, whichever `assemble` and the gate already throw). Envelopes already sent stay. `updateDataModel` is not sent. `runFinished` is not sent. `runError` and `error` follow the current failure path in `A2UiStreamController`.

Other error codes already skip the retry, including before the commit. That list does not grow.

A component already sent is identified by its `id`. The complete document must carry the same normalized definition for that id. A different definition for an id already sent fails the stream after the commit.

### Per-request state

The argument buffer, the set of emitted component ids, and the commit flag live on the request's `DynamicRenderSession`. `beginPlanner` creates them. The planner task is the only writer. `PlannerHop.join()` is the happens-before edge for the request thread, as it is for rendered messages today.

`A2UiComposeExecutor` stays a pool of threads. It does not store a buffer, a session, or a surface map. `A2UiDynamicTools` and `A2UiDynamicAssemblyService` stay singleton beans and do not grow a field that holds one request's cursor or `A2UiSurfaceBuffer`. `CallerRunsPolicy` may run the planner on the calling thread. The session object is still the only store, so a reused thread cannot see another request's fragments.

The SSE sink stays the per-request sink `SpringAiSurfaceRuntime` already uses. The planner thread pushes surface envelopes there. The request thread may push lifecycle events when `a2ui.web.stream.lifecycle-events` is true. That two-writer sink already exists for `toolProgress`. Surface bytes use it too. Dynamic compose binds the sink even when lifecycle events are off, so a delta path still flushes envelopes as components pass. Lifecycle event names stay off unless the flag is on.

This keeps the implementation at tier 2. A field on the executor or on a singleton that holds surface state for more than one request is tier 3 and stops the stack for a cross-check.

## Confirmation before implementation

The mid-stream contract above is the recommendation. The alternative is to emit `deleteSurface` for that `surfaceId` and then run the single validation retry. The alternative wipes components the renderer has already applied, and it sends a second `createSurface` only after `deleteSurface`, which `A2UiMessageValidator` allows.

Merging this ADR accepts commit-on-emit. Behavior and guides: [dynamic generative UI](../guides/dynamic-generative-ui.md), [native SSE utilization](../guides/native-sse-utilization.md), [REST API](../rest-api.md).

## Consequences

- On OpenAI and Anthropic, a renderer can receive `updateComponents` for each catalog-valid component while later arguments are still streaming.
- On Google GenAI, and on any model that sends one complete part, the SSE body matches today's whole-surface sequence.
- A keyless `ChatModel` that only implements `call()` keeps today's body. The plan adds `stream()` on `ScriptedSurfaceChatModel` so the keyless profile takes the whole-surface stream path.
- A failure after the first surface envelope leaves a partial tree on the wire and an `error` event. Clients that treat `error` as terminal already stop. Clients that paint each `updateComponents` as it arrives will show the accepted prefix.
- Guide text that says surface envelopes follow the joined planner changes in the implementation PR, in the same change as the code. This ADR does not rewrite those guides ahead of the code.

## Options set aside

| Option | Why it was set aside |
|--------|----------------------|
| Hold every component until `assemble` succeeds, then emit once | This is the code on `main`. It never puts a partial component on the wire, so it is not progressive rendering. |
| `deleteSurface`, then the one retry | It asks the renderer to drop a tree it has applied, and it spends a second model call after bytes have already been sent. It remains the owner's alternative in **Confirmation before implementation**. |
| One shared `A2UiSurfaceBuffer` on `A2UiComposeExecutor` | Pool threads would mutate one map across requests. That is tier 3 shared state. The session already isolates a request. |
| Parse with `ChatClient.stream().content()` | Argument deltas have no text. `content()` filters them out. |
| Read `getToolCalls()` for deltas | That method skips partial parts. The reader uses `getParts()` and `StreamingParts.isPartial`. |
| A new SSE event or a new error code | v1.0 envelopes and the existing fail-fast codes already cover the contract. |

## Implementation

Shipped on `main` (`4.0.0-SNAPSHOT`). An Opus cross-check runs only if a later PR puts mutable surface state on the compose pool.

## References

- [ADR 001](001-streaming-surface-generation.md), [ADR 003](003-catalog-scoped-fail-fast.md), [ADR 006](006-prompt-first-generation.md)
- Vendored `agent_to_renderer.json` descriptions of `createSurface` and `updateComponents` (`packages/a2ui-runtime-core/src/main/resources/META-INF/a2ui/v1/agent_to_renderer.json`)
- Spring AI 2.1.0 `StreamingParts`, `AssistantMessage`, `OpenAiChatModel`, `AnthropicChatModel`, and `ChatClient.StreamResponseSpec`, read from the resolved jars on 2026-12-11
- Spring AI 2.1.0 `GoogleGenAiChatModel.stampParts`, read from `spring-ai-google-genai-2.1.0-sources` on Maven Central on 2026-12-11. This repo does not depend on that artifact.
