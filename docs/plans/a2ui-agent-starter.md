# Plan: `a2ui-agent-starter`

**Status:** in flight on `cursor/agent-tool-allow-list-681a`  
**Branch:** `cursor/agent-tool-allow-list-681a`  
**Decision:** [ADR 008](../adr/008-agent-starter-facts-hop.md)

## In

- Companion Maven module `a2ui-agent-starter` for hosts without their own agent layer.
- One hop **before** compose: host Spring AI `@Tool` beans, `ToolCallback` beans, and `ToolCallbackProvider` beans.
- Bounded tool rounds. Facts append to request `context.instructions` and travel the existing compose path.
- Fail-fast SSE `event: error` in the existing shape. Lifecycle `toolProgress` when `a2ui.web.stream.lifecycle-events` is on.
- Opt-in: add the module. `a2ui.agent.enabled=false` turns the hop off. Apps that omit the module are unchanged.
- Host tools reach the model only when named in `a2ui.agent.tools`. The default list is empty. Unknown names fail startup.
- The facts hop builds its own `ChatClient` from a `ChatModel`. One model is used as-is. Several models need `a2ui.agent.chat-model` or a bean named `a2UiFactsHopChatModel`. The hop's own `ToolCallingManager` resolves only allow-listed callbacks. Host builder advisors apply only when registered for the hop.
- Behavior tests with a stubbed `ChatModel` (no provider key). Core poms and ArchUnit prove no dependency on this module.
- When Spring Security is on the classpath, the signed-in request context is visible to host `@Tool` methods and compose-planner host code; a later unauthenticated request does not see the previous principal. Spring Security stays optional.

## Out

- HTTP data-model sync, slot layer, decisions API, Responses API.
- Release or version bump.
- Changes to core planner semantics (`generateA2Ui` → one-shot `renderA2Ui`).
- Facts hop inside `a2ui-runtime-*` artifacts.
- Showcase wiring (keyless verification stays on the current host).

## Constraints

- Choice B: core stays a pure UI runtime.
- Do not modify `DynamicGenerationAdapter` (ADR 005 tier 3 path).
- HTTP data-model sync and v1.0 stream renderer capabilities are already on `main`. This branch does not change those paths. The facts hop copies request `metadata` through so compose still sees `a2uiRendererCapabilities`.

## Done when

- `mvn verify -B -ntp` is green.
- Tests prove: tools run before the planner and results reach compose context; module absent keeps identical compose; tool failure fail-fasts; signed-in SecurityContext reaches host tools and the planner pool without leaking to the next request, including when lifecycle events are on; default `a2ui.agent.tools` exposes no host tools; only allow-listed names reach the facts-hop model request; an unknown name fails startup; two `ChatModel` beans without an explicit choice fail startup and list candidates; request-scoped beans still start.
- ADR 008, guide, BACKLOG, and platform pointers match the code.
