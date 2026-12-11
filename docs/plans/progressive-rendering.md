# Progressive surface rendering

Status: proposed. The contract is [ADR 007](../adr/007-progressive-rendering.md). Implementation branches start after the owner accepts the mid-stream rule in that ADR.

Branch for this plan: the docs PR that adds this file. Code branches start from `main` after that acceptance. Each code PR is green under `mvn verify -B -ntp` before the next starts.

Checked 2026-12-11 against Spring AI **2.1.0** jars resolved by this reactor, plus `spring-ai-google-genai-2.1.0-sources` on Maven Central. Google GenAI is not a compile dependency. The API facts are in ADR 007.

## In

- Delta parsing of partial `renderA2Ui` arguments on the planner hop.
- Per-component catalog validation before an SSE write, then the existing whole-document `assemble`.
- Commit-on-emit failure handling from ADR 007.
- Request-scoped cursor state so the compose pool stays free of surface state.
- Guide sentences that describe the new timing, in the same PR as the behavior change.
- `stream()` on the keyless scripted model so that profile takes the whole-surface stream path.

## Out

- A facts hop, and the post-`4.0.0` module `a2ui-agent-starter`. World facts stay host tools or request `context`.
- Template mode, and the primary `generateA2Ui` hop. Both stay on `call()`.
- New SSE event names, new error codes, and a change to the vendored v1.0 schemas.
- Adding a Google GenAI dependency. The whole-surface path is tested with a mock that emits one complete `ToolCallPart`.
- Replacing `toolCallbacks(...)` with `tools(...)`. That deprecation is a separate cleanup.
- The `4.0.0` release cut. That cut is tier 3 and is not part of this stack.
- `mvp-demo-host` and `mvp-demo-fe`. The keyless showcase drive is the HTTP proof.

## Done

- ADR 007 and this plan.

## Constraints

- Event names stay `createSurface`, `updateComponents`, `updateDataModel`, `error`, and `done`.
- Delta path order is `createSurface`, then one `updateComponents` per accepted component, then optional `updateDataModel` after `assemble` succeeds.
- Whole-surface path order stays one `createSurface`, one `updateComponents`, optional `updateDataModel`.
- Catalog scope stays `A2UiValidationContext.forCatalog`. The reader does not call the global type union.
- The one retry stays `A2UI_VALIDATION_FAILED` only, and only when the session has not emitted a surface envelope.
- The cursor, emitted ids, and commit flag are fields of `DynamicRenderSession`. `A2UiComposeExecutor`, `A2UiDynamicTools`, and `A2UiDynamicAssemblyService` do not gain a field of type `RenderA2UiArgumentCursor`, `DynamicRenderSession`, or `A2UiSurfaceBuffer`.
- Lane: code is `composer-2.5`. A change that puts surface state on the pool returns to the design lane and becomes tier 3. One `claude-opus-5-5` cross-check then, on that PR only. Do not use a fast model.
- Each new test is run against the unfixed code first. The PR body pastes that failure.

## Files

### PR 2. Cursor and one-component validation

No SSE timing change. `invokePlanner` stays on `call()`.

| File | Change |
|------|--------|
| `packages/a2ui-runtime-spring-web-starter/src/main/java/com/kutaybuyukkorukcu/a2ui/runtime/webstarter/surface/RenderA2UiArgumentCursor.java` | New. Appends fragments. Reports each newly closed object in the top-level `components` array. A complete-document load replaces the buffer. |
| `packages/a2ui-runtime-spring-web-starter/src/main/java/com/kutaybuyukkorukcu/a2ui/runtime/webstarter/surface/A2UiDynamicAssemblyService.java` | New method that normalizes and validates one component map and returns the `ComponentDefinition`, or throws the same `SurfaceExecutionException` `assemble` throws for that failure. |
| `packages/a2ui-runtime-spring-web-starter/src/test/java/com/kutaybuyukkorukcu/a2ui/runtime/webstarter/surface/RenderA2UiArgumentCursorTest.java` | New. |
| `packages/a2ui-runtime-spring-web-starter/src/test/java/com/kutaybuyukkorukcu/a2ui/runtime/webstarter/surface/A2UiDynamicAssemblyServiceTest.java` | One case for the single-component method. Unknown type throws `A2UI_VALIDATION_FAILED` and returns no definition. |

The cursor is plain Java. It uses the existing Jackson `ObjectMapper` only to parse a closed slice. The scanner tracks strings, escapes, and brace depth so a `{` or a quote inside a text prop does not close the object. A `components` key nested inside a component is not the top-level array.

### PR 3. Planner stream, emit, guides

Depends on PR 2.

| File | Change |
|------|--------|
| `packages/a2ui-runtime-spring-web-starter/src/main/java/com/kutaybuyukkorukcu/a2ui/runtime/webstarter/tool/A2UiDynamicTools.java` | Planner uses `stream().chatResponse()`. On `UnsupportedOperationException` from `stream`, use today's `call()` path. Retry only when the session is not committed and the code is `A2UI_VALIDATION_FAILED`. |
| `packages/a2ui-runtime-spring-web-starter/src/main/java/com/kutaybuyukkorukcu/a2ui/runtime/webstarter/tool/DynamicRenderSession.java` | Holds the cursor, emitted ids, and the commit flag. |
| `packages/a2ui-runtime-spring-web-starter/src/main/java/com/kutaybuyukkorukcu/a2ui/runtime/webstarter/runtime/SpringAiSurfaceRuntime.java` | Dynamic compose always binds the per-request sink. After `generate`, the whole-surface path emits the assembled list. The delta path emits `updateDataModel` only. Message `equals` is the wrong check for that skip: the assembled `updateComponents` is one envelope, and the wire already has one envelope per component. |
| `packages/a2ui-runtime-spring-web-starter/src/main/java/com/kutaybuyukkorukcu/a2ui/runtime/webstarter/runtime/A2UiRuntimeEventCollector.java` | A surface push that runs when a live consumer is set, including when lifecycle events are off. |
| `apps/be-transform-showcase/src/main/java/com/kutaybuyukkorukcu/a2ui/showcase/config/ScriptedSurfaceChatModel.java` | `stream()` emits one complete, non-partial `ToolCallPart` and does not execute the tool. `call()` stays as it is for the primary hop. |
| `docs/guides/dynamic-generative-ui.md` | Say when envelopes leave the server. |
| `docs/guides/native-sse-utilization.md` | Delta path may place `updateComponents` before `toolProgress` for `renderA2Ui` ends. Lifecycle events stay opt-in. |
| `docs/rest-api.md` | Note that dynamic compose may send more than one `updateComponents` for one surface. |

Planner tests that stub `ChatClientRequestSpec.call()` and then call `renderA2Ui` move the planner side to `stream().chatResponse()`. The stub still calls `renderA2Ui`, because a mocked request spec has no `ToolCallingAdvisor`. The primary hop stubs stay on `call()`.

Known planner `call()` stubs to retarget:

- `A2UiDynamicToolsTest`
- `DynamicGenerationAdapterTest`
- `ParallelTwoHopTest`
- `A2UiComposeHopMeterTest`
- `A2UiDynamicStreamIntegrationTest`
- `StoredModelResponseStreamIntegrationTest`

`A2UiAnthropicDynamicStreamIntegrationTest` talks to a local server through a real Anthropic client. Leave it on the whole-surface path unless a fixture in that test already streams argument deltas. Do not add a live provider call.

### Guardrail

Design first. The cursor exists only as a field of `DynamicRenderSession`.

Build check, in PR 3: a test that reflects `A2UiComposeExecutor`, `A2UiDynamicTools`, and `A2UiDynamicAssemblyService` and fails if any declares a field of type `RenderA2UiArgumentCursor`, `DynamicRenderSession`, or `A2UiSurfaceBuffer`. A second test runs two sessions on one `A2UiComposeExecutor` and asserts each surface text stays on its own session.

No `AGENTS.md` line. The field rule and the two-session test express it.

## Tests

Run each new test once before the production change and paste the failure in the PR.

### Unit (PR 2)

- Fragments that split inside a key, a string, and a nested object still yield one component per closed object, in order.
- A text value that contains `{`, `}`, and a quote does not close the component early.
- An unclosed tail reports nothing further.
- `replaceWithComplete` drops the fragment buffer and reports only objects not already returned.
- A second top-level key named `components` inside a component object is ignored.
- Unknown component type on the new assembly method throws `A2UI_VALIDATION_FAILED` with `UNKNOWN_COMPONENT_TYPE` and the session catalog id in the diagnostic.

### Mocked stream (PR 3)

Build `ChatResponse` chunks with `ToolCallPart` and `StreamingParts.partial` or `StreamingParts.complete`. Assert `getToolCalls()` is empty on the partial chunk so the test matches the 2.1.0 contract.

- OpenAI-shaped fragments, then one complete part with the full JSON. SSE order is `createSurface`, one `updateComponents` per component, `updateDataModel` if `data` is present. `renderA2Ui` runs once.
- Google-shaped one complete part, no partial. One `updateComponents` carries every component. A catalog failure emits no surface envelope and runs the planner twice.
- First closed component invalid, nothing emitted, planner runs twice, second attempt succeeds.
- First component valid and emitted, second component unknown type. The flux ends with `A2UI_VALIDATION_FAILED`. The planner runs once. The body contains `createSurface` and one `updateComponents`, and no `deleteSurface`, and no `updateDataModel`.
- Lifecycle flag off. The same delta fixture still emits surface envelopes, and it does not emit `toolProgress`.
- Lifecycle flag on. `toolProgress` may interleave. Surface envelopes for accepted components are present before `done`.
- `stream()` throws `UnsupportedOperationException`. The hop uses `call()` and emits the whole-surface sequence.

### Keyless showcase (PR 3)

After `mvn verify` is green, run `.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh` for a surface stream. Expect `createSurface`, one `updateComponents`, and `done`. The scripted model sends one complete part, so this drive does not prove deltas. The mocked stream tests prove deltas.

## Risk tier

| Step | Tier | Why |
|------|------|-----|
| This plan and ADR 007 | 2 | The ADR states when surface bytes are written and when the validation retry runs. The code does not change yet. Review is one medium-model pass on the ADR. |
| PR 2 | 2 | New catalog-validation entry point. No wire change. |
| PR 3 | 2 | SSE timing and the retry rule. State stays on the request session. |
| PR 3 if the diff stores surface state on the pool | 3 | One Opus cross-check on that PR, then only on later fix commits. |

## Stack

Two code PRs after this docs PR. PR 3 branches from PR 2.

| PR | Size | Lane |
|----|------|------|
| PR 2 cursor and one-component validation | Medium. One new class, one method, unit tests. | `composer-2.5` |
| PR 3 stream, emit, guides, keyless `stream()` | Large. Planner loop, session fields, sink binding, guide sentences, retargeted stubs. | `composer-2.5` |

## How the API was checked

From the reactor root, after `mvn` had resolved Spring AI 2.1.0:

```bash
javap -public -classpath ~/.m2/repository/org/springframework/ai/spring-ai-client-chat/2.1.0/spring-ai-client-chat-2.1.0.jar 'org.springframework.ai.chat.client.ChatClient$StreamResponseSpec'
javap -public -classpath ~/.m2/repository/org/springframework/ai/spring-ai-model/2.1.0/spring-ai-model-2.1.0.jar org.springframework.ai.chat.messages.AssistantMessage
javap -public -classpath ~/.m2/repository/org/springframework/ai/spring-ai-model/2.1.0/spring-ai-model-2.1.0.jar org.springframework.ai.chat.model.ChatModel
```

Provider behavior was read from the 2.1.0 `-sources` jars for `OpenAiChatModel`, `AnthropicChatModel`, `StreamingParts`, `MessageAggregator`, and `ToolCallingAdvisor`, and from Maven Central `spring-ai-google-genai-2.1.0-sources` for `GoogleGenAiChatModel.stampParts`.
