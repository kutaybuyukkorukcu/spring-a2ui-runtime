# Parallel two-hop generation

**Status:** in flight. Three PRs, each based on the previous. The root bases on `cursor/replay-stored-model-responses-8a01` (verification framework, PRs #59–#68).
**Backlog:** [Parallel two-hop generation](../../BACKLOG.md#next--parallel-two-hop-generation)
**Does not reopen** [ADR 001](../adr/001-streaming-surface-generation.md): still two hops, still forced one-shot `renderA2Ui`, still `returnDirect`.

## In

- Start the planner hop when `DynamicGenerationAdapter.generate` starts, on a bounded executor, at the same time as the forced primary hop.
- Cancel that planner when the primary hop fails or returns without calling `generateA2Ui`.
- Shut the executor down with the Spring context. No thread outlives `close`.
- Keep advisors and `ToolContext` safe across the two threads.
- Emit `toolProgress` and the other collector events into the SSE flux as they happen.
- Time each hop with Micrometer, tag `hop`.
- Tests use latches and a controlled executor. They do not sleep, and they do not call a provider.

## Out

- A benchmark harness, and any speedup number in a PR body.
- A third generation mode, or relaxing forced `renderA2Ui`, on Spring AI 1.1.x.
- Speculative partial surfaces on the wire (progressive rendering, Later).
- Host compose tools (facts hop). That hop stays after this stack.
- A second thread in `A2UiIngressDeduper` or `A2UiPendingRendererCalls`. Compose threads do not take those locks. The skipped formal model stays skipped unless a review of this stack shows an ordering bug there.

## Why the output can stay the same

`generateA2Ui` takes no arguments. The planner prompt is built from the request (`content`, context hints, catalog id, surface id `main`) and, on a validation retry, from diagnostics of the first planner attempt. The primary model's text is not an input. Overlapping the two `ChatClient.call`s does not change the assembled envelopes.

Surface messages are emitted only after `generateA2Ui` has joined the planner. A planner that finishes after the primary hop failed, or that was cancelled because the tool never ran, does not become the response. That matches today, where a primary hop that never calls the tool produces no surface.

## Shape

```
POST /a2ui/surface/stream
  SpringAiSurfaceRuntime
    clone both ChatClients on the calling thread
    submit planner (renderA2Ui, including the one validation retry) to A2UiComposeExecutor
    primary call (generateA2Ui) on the calling thread
      generateA2Ui joins the planner
    emit surface envelopes after generate returns
```

On hop 1 failure, or when the primary call returns without the tool, the adapter cancels the planner (`Future.cancel(true)`) and does not read its messages. The task checks the cancelled state before the first planner call and before the retry. A client disconnect (PR 3) uses the same cancel.

Saturation runs the planner on the calling thread (`CallerRunsPolicy` on a `SynchronousQueue`). Output matches the overlapped path. Overlap is skipped for that request. The pool does not grow and does not reject the request.

Each hop gets its own cloned `ChatClient` and its own `ToolContext` map. Both maps point at one `DynamicRenderSession`. `renderedMessages` stays volatile. `Future.get` is the happens-before edge between the planner write and the join. Advisors already return a new options object (`OpenAiChatOptions.fromOptions` and the other customizers). When lifecycle events are off, the collector keeps its list and the runtime drains it after `generate` returns. When they are on, each event is handed to the SSE flux as it happens and is not also buffered. Surface envelopes are still emitted only after `generate` returns. A disconnect cancels the planner through the same hop cancel as a failed primary hop. The compose pool clears the worker's interrupt flag after each task so a cancelled hop does not skip the next one.

## PRs

| PR | Branch | What lands |
| --- | --- | --- |
| 1 | `cursor/parallel-two-hop-plan-timer-452a` | This plan. Timer `a2ui.dynamic.hop` with tag `hop` (`primary`, `planner`) around each `ChatClient.call`. |
| 2 | `cursor/parallel-two-hop-executor-452a` | Bounded executor, overlap, cancel, advisor and `ToolContext` tests, envelope identity. |
| 3 | `cursor/parallel-two-hop-live-events-452a` | Collector events go into the SSE flux as they happen. Progress precedes surface envelopes. |

PR 1 is risk tier 1 (a meter behind the existing call). PRs 2 and 3 are risk tier 3 (compose threads and the live flux). One `claude-opus-5-5` cross-check covers the stack, on the concurrency diff, after PR 3. ADR 005 allows one such review per stack.

## Meter

`a2ui.dynamic.hop`, tag `hop`. `primary` is the primary `ChatClient.call`. `planner` is each planner `ChatClient.call`, including the validation retry as another sample. PR 2 subtracts time the primary call spends blocked in the planner join, so `primary` stays the primary hop's own work once the hops overlap. No speedup is claimed from the meter.

## Property

`a2ui.web.runtime.compose-parallelism`, default `8`. Fixed pool of that size, threads named `a2ui-compose-N`, closed when the dynamic compose beans shut down. Template mode does not create the pool. `1` is the floor.

## Decisions locked here

- CallerRuns when the pool is busy, so a full pool degrades to the serial hop order instead of failing the stream.
- Tag values `primary` and `planner`.
- Default parallelism `8`.
- The validation retry stays inside the planner task. It still does not read hop 1 output. It does not start a second overlapping planner.
- Ingress maps are out of this change.
