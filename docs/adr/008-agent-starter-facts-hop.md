# ADR 008: Companion facts hop (`a2ui-agent-starter`)

| Status | Accepted |
|--------|----------|
| Date | 2026-12-20 |
| Deciders | spring-a2ui maintainers |
| Complements | [ADR 002](002-in-product-surfaces.md) (host supplies world facts) · [ADR 006](006-prompt-first-generation.md) (core stays prompt-first compose) · [ADR 007](007-progressive-rendering.md) (lifecycle events and fail-fast on the same SSE pipe) |

## Context

Choice B (2026-12-11) keeps `4.0.0` core a pure UI runtime. Dynamic compose stays `generateA2Ui` then one-shot `renderA2Ui`. The runtime does not add a facts hop. World facts stay host tools or request `context` ([BACKLOG](../../BACKLOG.md), [ADR 002](002-in-product-surfaces.md)).

Teams that already run an agent layer can put tool results on the stream request. Teams without that layer still need a turnkey way to call their Spring AI tools before compose.

## Decision

**Companion module.** `a2ui-agent-starter` is an optional Maven module. Core artifacts (`a2ui-runtime-core`, `a2ui-runtime-spring-starter`, `a2ui-runtime-spring-web-starter`) do not depend on it and do not grow a facts hop.

**Wrap compose, do not change the planner.** Auto-configuration registers a primary `A2UiSurfaceRuntime` that runs one host-tool hop, appends the gathered facts to request `context.instructions`, then delegates to the existing compose runtime. Planner prompts already read those instructions as context hints. `generateA2Ui` and `renderA2Ui` stay one-shot.

**Host tools only.** The hop registers Spring AI `@Tool` beans, `ToolCallback` beans, and `ToolCallbackProvider` beans. Compose tools (`generateA2Ui`, `renderA2Ui`, `selectTemplate`, `renderTemplate`) stay off this hop.

**Allow-list.** `a2ui.agent.tools` names the host tools the facts hop may offer. The default is empty, so no host tool reaches the model until the host opts in. An unknown name fails startup and the error lists registered host tool names. When the hop is enabled and the list is empty, startup logs a warning. The facts hop clones the host `ChatClient.Builder`, so a host with two `ChatModel` beans and its own builder still starts. It then drops builder default tools from the facts-hop prompt and offers only allow-listed tools. It replaces the host `ToolCallingAdvisor` with one that wraps the host manager. The manager is the one on a `ToolCallingAdvisor` already on the cloned prompt, else a manager the host bound to the builder, else the unique `ToolCallingManager` bean, else the manager on the builder. Spring AI tool-resolution fallback cannot run a tool outside `a2ui.agent.tools`. Host confirmation rules, tool limits, and tool observations on that manager still apply, including when the host registered a plain `ChatClient.builder(model)` and Spring AI's unique manager and eligibility checker beans. Host advisors other than `ToolAdvisor` on that builder still apply to the facts hop.

**Bounded rounds.** `a2ui.agent.max-tool-rounds` (default `4`) caps host-tool executions on that hop. Exceeding the cap fail-fasts.

**Opt-in.** Adding the module enables the hop (`a2ui.agent.enabled` defaults to true). `a2ui.agent.enabled=false` leaves the compose runtime unwrapped. An app that does not add the module is unchanged.

**Fail-fast.** A tool exception, a hop exception, or a round-cap breach becomes `SurfaceExecutionException` with `TRANSFORM_FAILED`. The stream emits the existing SSE `event: error` shape. Compose does not run after that failure.

**Lifecycle.** When `a2ui.web.stream.lifecycle-events` is true, host-tool `toolProgress` start/end events are written after `runStarted` and before compose tool progress. Failure still ends with `runError` and `error` ([ADR 007](007-progressive-rendering.md), [native SSE utilization](../guides/native-sse-utilization.md)).

## Consequences

- Hosts without an agent layer add one dependency, keep their `@Tool` beans, and name the tools the facts hop may call in `a2ui.agent.tools`.
- Hosts that already gather facts keep using request `context` and omit this module.
- Core planner semantics, wire envelopes, and catalog validation stay as on `4.0.0-SNAPSHOT`.
- When Spring Security is on the classpath, the stream copies the request `SecurityContext` onto the facts-hop and compose threads. Host tools read identity from that context. Spring Security stays optional.

## Not in this ADR

- HTTP data-model sync, slot layer, decisions API, Responses API.
- A facts hop inside core compose.
- Showcase enablement of the hop (keyless verification stays on the web starter alone).

## Rule trace

| Rule | Test |
|------|------|
| Host tools run before the planner, and their results reach compose context. | `A2UiAgentFactsHopIntegrationTest.toolsRunBeforePlannerAndResultsReachComposeContext` |
| With no `a2ui.agent.tools` list, the facts hop exposes no host tools. | `A2UiAgentDefaultNoToolsIntegrationTest.defaultAllowListExposesNoHostTools` |
| Only names in `a2ui.agent.tools` reach the facts-hop model request. | `A2UiAgentToolAllowListIntegrationTest.onlyAllowListedToolsReachTheFactsHopModelRequest` |
| An unknown `a2ui.agent.tools` name fails startup and lists available host tools. | `A2UiAgentUnknownToolStartupTest.unknownAllowListNameFailsStartupAndListsAvailableTools` |
| Spring AI's auto-configured `ChatClient.Builder` still activates the hop, and an unknown name fails startup. | `A2UiAgentAutoConfiguredBuilderStartupTest.unknownAllowListNameFailsStartupWithAutoConfiguredChatClientBuilder` |
| A request-scoped bean does not fail startup when the allow-list is empty. | `A2UiAgentRequestScopedBeanStartupTest.requestScopedBeanDoesNotFailStartupWhenAllowListIsEmpty` |
| `ChatClient.Builder` default tools do not reach the facts-hop model request unless allow-listed. | `A2UiAgentDefaultToolsAllowListIntegrationTest.builderDefaultToolsDoNotBypassTheAllowList` |
| Spring AI tool-resolution fallback cannot run a host tool that is not on `a2ui.agent.tools`. | `A2UiAgentToolResolutionFallbackIntegrationTest.toolResolutionFallbackDoesNotRunAToolOutsideTheAllowList` |
| A listed tool that needs confirmation does not run until a person confirms it. | `A2UiAgentToolConfirmationIntegrationTest.confirmationPropertyKeepsAListedToolFromRunningUnconfirmed` |
| Confirmation still applies when the host registers a plain `ChatClient.Builder`. | `A2UiAgentCustomBuilderConfirmationIntegrationTest.confirmationPropertyAppliesWhenHostRegistersAPlainChatClientBuilder` |
| A confirming manager the host bound to `ChatClient.Builder` still applies on the facts hop. | `A2UiAgentHostBoundToolCallingIntegrationTest.fiveArgBuilderWithConfirmingManagerKeepsAListedToolFromRunning` |
| An or-combined confirmation policy on a host-bound manager still applies on the facts hop. | `A2UiAgentHostBoundToolCallingIntegrationTest.fiveArgBuilderWithOrCombinedChargeCardPolicyKeepsAListedToolFromRunning` |
| An advisor-order-only `ToolCallingAdvisor.Builder` still uses Spring AI confirmation when a registry bean exists. | `A2UiAgentHostBoundToolCallingIntegrationTest.advisorOrderOnlyBuilderKeepsConfirmationWhenARegistryBeanExists` |
| A host `ToolCallback` that needs `A2UiSurfaceRuntime` does not fail startup when the host registers a plain `ChatClient.Builder`. | `A2UiAgentToolCallbackRuntimeCycleStartupTest.toolCallbackThatNeedsSurfaceRuntimeStartsWithAPlainChatClientBuilder` |
| Two `ToolCallingManager` beans do not fail startup when ChatClient auto-configuration is off and the host registers its own builder. | `A2UiAgentTwoToolCallingManagersStartupTest.twoToolCallingManagersWithHostBuilderStartsWhenChatClientAutoConfigIsOff` |
| A host with two `ChatModel` beans and its own `ChatClient.Builder` starts and wraps compose. | `A2UiAgentTwoChatModelsStartupTest.twoChatModelsWithHostBuilderStartsAndWrapsCompose` |
| The facts hop uses the `ChatModel` bound to the host `ChatClient.Builder`. | `A2UiAgentTwoChatModelsStartupTest.factsHopUsesTheChatModelBoundToTheHostBuilder` |
| A host-registered `ChatClient.Builder` still activates the facts hop. | `A2UiAgentCustomBuilderStartupTest.customChatClientBuilderStartsAndWrapsCompose` |
| `a2ui.agent.enabled=false` leaves compose unwrapped and does not call host tools. | `A2UiAgentDisabledIntegrationTest.disabledModuleLeavesComposeUnchanged` |
| A host-tool failure fail-fasts with `TRANSFORM_FAILED` and does not compose. | `A2UiAgentToolFailureIntegrationTest.toolFailureFailFastWithoutCompose` |
| Exceeding `a2ui.agent.max-tool-rounds` fail-fasts and does not compose. | `A2UiAgentMaxToolRoundsIntegrationTest.exceedingMaxToolRoundsFailFastWithoutCompose` |
| Lifecycle mode emits host-tool `toolProgress` after `runStarted` and before compose tools. | `A2UiAgentLifecycleIntegrationTest.factsHopEmitsToolProgressBeforeComposeTools` |
| A signed-in stream request is visible to a host `@Tool` and to host code on the compose planner pool; a later unauthenticated request sees no principal. | `A2UiAgentSecurityContextIntegrationTest.signedInUserIsVisibleToFactsHopToolAndPlannerPoolThenCleared` |
| With lifecycle events on, compose and the planner pool still see that signed-in user after the facts hop returns. | `A2UiAgentSecurityContextLifecycleTest.lifecycleComposeAndPlannerSeeTheSignedInUserThenClear` |
| A lifecycle stream request through the controller still shows that signed-in user to the facts-hop tool and the planner pool. | `A2UiAgentSecurityContextLifecycleIntegrationTest.lifecycleStreamKeepsTheSignedInUserOnFactsHopAndPlannerThenClears` |
| Core runtime poms do not name `a2ui-agent-starter`. | `CoreModulesDoNotDependOnAgentStarterTest.coreRuntimePomsDoNotDependOnAgentStarter` |
| Core runtime classes do not depend on the agent package. | `RuntimeLibraryArchitectureRulesTest.coreArtifactsShouldNotDependOnAgentStarter` |

## References

- [Agent starter guide](../guides/agent-starter.md)
- [Dynamic generative UI](../guides/dynamic-generative-ui.md)
- [ADR 002](002-in-product-surfaces.md), [ADR 006](006-prompt-first-generation.md), [ADR 007](007-progressive-rendering.md)
