# Agent starter (host-tool facts hop)

`a2ui-agent-starter` is the optional companion for a Spring Boot host that does
**not** already run an agent layer. It calls your Spring AI tools once **before**
compose, writes the results onto request `context`, and then uses the existing
UI runtime: `generateA2Ui` then one-shot `renderA2Ui`.

Core stays a catalog-bounded UI runtime ([ADR 002](../adr/002-in-product-surfaces.md),
[ADR 008](../adr/008-agent-starter-facts-hop.md)). Hosts that already gather
world facts keep putting them on the stream request and omit this module.

## Add the module

Keep `a2ui-runtime-spring-web-starter` and your Spring AI chat model. Add:

```xml
<dependency>
  <groupId>com.kutaybuyukkorukcu.a2ui.runtime</groupId>
  <artifactId>a2ui-agent-starter</artifactId>
  <version>4.0.0-SNAPSHOT</version>
</dependency>
```

Auto-configuration wraps the compose runtime. You do not add an `@Enable…`
annotation. Apps that omit this dependency keep today's compose path.

## Register host tools

Register the tool as one of:

- a Spring bean with `@Tool` methods
- a `ToolCallback` bean
- a `ToolCallbackProvider` bean

Then name it in `a2ui.agent.tools`. Registration alone does not expose the tool.

Compose tools owned by the runtime (`generateA2Ui`, `renderA2Ui`,
`selectTemplate`, `renderTemplate`) are not offered on the facts hop.

The facts hop offers a host tool only when `a2ui.agent.tools` names it.
The default list is empty, so no host tool reaches the model until the host
opts in. An unknown name fails startup and the error lists the host tools
that are registered. When `a2ui.agent.enabled=true` and the list is empty,
startup logs a warning.

The facts hop builds its own `ChatClient` from a `ChatModel`. One
`ChatModel` bean is used as-is.
Several `ChatModel` beans need an explicit choice: set
`a2ui.agent.chat-model` to the bean name, or declare a `ChatModel` bean
named `a2UiFactsHopChatModel`. Without that choice, startup fails and the
error lists the candidate bean names. With no `ChatModel` bean, startup
fails and asks the host to register one.

The hop offers only allow-listed tools and runs them through its own
`ToolCallingManager`, whose resolver holds only those callbacks. Resolution
fallback cannot run a name outside `a2ui.agent.tools`. Default tools on the
host `ChatClient.Builder` never reach the hop. Spring AI confirmation still
applies: `spring.ai.tools.confirmation.tools`,
`@Tool(requiresConfirmation = true)`, and `ToolCallConfirmationPolicy` beans.
A `ToolCallingManager` bean you registered for compose does not apply to the
facts hop.

Host memory or logging advisors apply to the facts hop only when you
register them for the hop. Name the bean `a2UiFactsHopAdvisor`, or put
`@Qualifier("a2UiFactsHopAdvisor")` on the `Advisor` bean. Advisors on the
host `ChatClient.Builder` stay on compose.

```java
@Component
class InventoryTools {
    @Tool(description = "Return on-hand quantity for a sku")
    String lookupStock(String sku) {
        return inventory.quantity(sku);
    }
}
```

The hop asks the chat model to call those tools, then appends the tool results
and the model's short summary to `context.instructions`. Compose already sends
those instructions to the primary hop and the planner as context hints.

## Identity in host tools

Read the signed-in user from the request session or Spring Security context
inside the tool. Do not take a customer id, user id, or other identity as a
model-supplied tool argument.

```java
@Component
class AccountTools {
    @Tool(description = "Return the signed-in account summary")
    String currentAccount() {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();
        String user = authentication == null ? null : authentication.getName();
        return accounts.summaryFor(user);
    }
}
```

When Spring Security is on the classpath, `POST /a2ui/surface/stream` copies
that request's `SecurityContext` onto the facts-hop thread and the compose
planner pool, then restores the worker thread afterwards. Lifecycle streams
keep that copy after the facts hop returns. A later request cannot see the
previous user. Apps that omit Spring Security are unchanged.
`POST /a2ui/actions` stays on the request thread.

## Properties

| Property | Default | Meaning |
| -------- | ------- | ------- |
| `a2ui.agent.enabled` | `true` | Wrap compose with the facts hop. `false` leaves compose unwrapped. |
| `a2ui.agent.max-tool-rounds` | `4` | Maximum host-tool executions on the facts hop for one stream request. |
| `a2ui.agent.tools` | empty | Host tool names the facts hop may offer. Empty exposes none. Unknown names fail startup. |
| `a2ui.agent.chat-model` | _(unset)_ | `ChatModel` bean name for the facts hop. Required when several `ChatModel` beans exist and the host does not declare `a2UiFactsHopChatModel`. |

```yaml
a2ui:
  agent:
    enabled: true
    max-tool-rounds: 4
    tools:
      - lookupStock
    chat-model: openAiChatModel
```

`chat-model` is needed only when the host registers more than one
`ChatModel` and does not declare `a2UiFactsHopChatModel`.

## Fail-fast and lifecycle

A tool exception, a hop exception, or a round-cap breach fails the stream with
the existing SSE error shape and `TRANSFORM_FAILED`. Compose does not run after
that failure.

```text
event: error
data: {"error":"Host tool lookupStock failed: …","errorCode":"TRANSFORM_FAILED"}
```

When `a2ui.web.stream.lifecycle-events=true`, the hop emits `toolProgress` for
each host tool after `runStarted` and before compose tool progress. See
[Native SSE utilization](native-sse-utilization.md).

## What this module does not do

- It does not change planner semantics or catalog validation.
- It does not add a datastore, memory, or hosted agent runtime.
- It does not replace host `assemble` for known trees.

## Next reading

- [ADR 008](../adr/008-agent-starter-facts-hop.md) — module boundary
- [Getting started](getting-started.md) — first SSE stream
- [Dynamic generative UI](dynamic-generative-ui.md) — two-hop compose
- [REST API](../rest-api.md) — stream request `context`
