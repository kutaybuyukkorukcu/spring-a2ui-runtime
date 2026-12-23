package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.A2UiPromptContext;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.properties.A2UiWebProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRendererCapabilities;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.core.env.Environment;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Compose module: ChatClient hop, lifecycle collector, and fail-fast around
 * the active {@link GenerationModeAdapter}. Auto-config registers only the
 * adapter for {@code a2ui.web.runtime.generation-mode}. A custom
 * {@link A2UiSurfaceRuntime} bean bypasses assembly validation by design —
 * the default adapters validate inside assembly before messages reach this pipe.
 *
 * @apiNote internal — not a host SPI; remains public until a major version.
 */
public class SpringAiSurfaceRuntime implements A2UiSurfaceRuntime {

    private static final Sinks.EmitFailureHandler RETRY_NON_SERIALIZED =
            (signalType, result) -> result == Sinks.EmitResult.FAIL_NON_SERIALIZED;

    private final ChatClient.Builder chatClientBuilder;
    private final List<Advisor> advisors;
    private final Environment environment;
    private final A2UiWebProperties properties;
    private final GenerationModeAdapter generationAdapter;
    private final boolean lifecycleEventsEnabled;
    private final A2UiRequestContextPropagator requestContext;

    public SpringAiSurfaceRuntime(
            ChatClient.Builder chatClientBuilder,
            List<Advisor> advisors,
            Environment environment,
            A2UiWebProperties properties,
            GenerationModeAdapter generationAdapter) {
        this(chatClientBuilder, advisors, environment, properties, generationAdapter,
                A2UiRequestContextPropagator.noop());
    }

    public SpringAiSurfaceRuntime(
            ChatClient.Builder chatClientBuilder,
            List<Advisor> advisors,
            Environment environment,
            A2UiWebProperties properties,
            GenerationModeAdapter generationAdapter,
            A2UiRequestContextPropagator requestContext) {
        this.chatClientBuilder = chatClientBuilder;
        this.advisors = advisors == null ? List.of() : advisors;
        this.environment = environment;
        this.properties = properties;
        this.generationAdapter = Objects.requireNonNull(generationAdapter, "generationAdapter");
        this.lifecycleEventsEnabled = properties != null && properties.getStream().isLifecycleEvents();
        this.requestContext = requestContext == null
                ? A2UiRequestContextPropagator.noop()
                : requestContext;
    }

    @Override
    public String getActiveModelName() {
        if (properties.getRuntime().getModelName() != null) {
            return properties.getRuntime().getModelName();
        }
        return environment.getProperty("spring.ai.chat.options.model", "unknown");
    }

    @Override
    public Flux<A2UiRuntimeEvent> stream(A2UiSurfaceRequest request, String requestId, String catalogId) {
        // A per-request collector even when events are off, so a disconnect can cancel the planner.
        // The shared DISABLED singleton must not hold one request's hook.
        A2UiRuntimeEventCollector collector = new A2UiRuntimeEventCollector(requestId, lifecycleEventsEnabled);
        Inflight inflight = new Inflight();
        if (!lifecycleEventsEnabled) {
            return Mono.fromCallable(requestContext.decorate(
                            () -> buffered(request, catalogId, collector, inflight)))
                    .subscribeOn(Schedulers.boundedElastic())
                    .doOnCancel(() -> inflight.cancel(collector))
                    .flatMapMany(Flux::fromIterable);
        }
        return live(request, catalogId, collector, inflight);
    }

    private List<A2UiRuntimeEvent> buffered(
            A2UiSurfaceRequest request,
            String catalogId,
            A2UiRuntimeEventCollector collector,
            Inflight inflight) {
        inflight.begin();
        List<A2UiRuntimeEvent> streamed = Collections.synchronizedList(new ArrayList<>());
        collector.sendLive(streamed::add);
        try {
            return toRuntimeEvents(collector, streamed, compose(request, catalogId, collector));
        } catch (RuntimeException ex) {
            // The subscriber is already gone. Signalling the error makes Reactor log it as dropped.
            if (inflight.cancelRequested()) {
                return List.of();
            }
            throw ex;
        } finally {
            inflight.end();
        }
    }

    /**
     * Tool progress and assistant text are emitted as the hops run. Surface envelopes follow
     * {@code generate}, so progress precedes them. Two threads emit; {@code FAIL_NON_SERIALIZED} is retried.
     */
    private Flux<A2UiRuntimeEvent> live(
            A2UiSurfaceRequest request,
            String catalogId,
            A2UiRuntimeEventCollector collector,
            Inflight inflight) {
        Sinks.Many<A2UiRuntimeEvent> sink = Sinks.many().unicast().onBackpressureBuffer();
        collector.sendLive(event -> emit(sink, event)); // surface + lifecycle when enabled
        AtomicReference<Disposable> task = new AtomicReference<>();
        // Capture now: the facts hop restores the worker after stream() returns, and
        // this live sink is subscribed later on a thread that no longer holds the user.
        Object captured = requestContext.capture();
        return sink.asFlux()
                .doOnSubscribe(subscription -> {
                    Disposable scheduled = Schedulers.boundedElastic().schedule(
                            requestContext.decorate(captured, () -> {
                                inflight.begin();
                                try {
                                    List<A2UiMessage> messages = compose(request, catalogId, collector);
                                    for (A2UiMessage message : messages) {
                                        emit(sink, new A2UiRuntimeEvent.Surface(message)); // post-generate only (e.g. data model)
                                    }
                                    complete(sink);
                                } catch (RuntimeException ex) {
                                    if (!inflight.cancelRequested()) {
                                        emitError(sink, ex);
                                    }
                                } finally {
                                    inflight.end();
                                }
                            }));
                    task.set(scheduled);
                })
                .doOnCancel(() -> {
                    if (inflight.cancel(collector)) {
                        Disposable disposable = task.get();
                        if (disposable != null) {
                            disposable.dispose();
                        }
                    }
                });
    }

    private List<A2UiMessage> compose(
            A2UiSurfaceRequest request,
            String catalogId,
            A2UiRuntimeEventCollector collector) {
        A2UiPromptContext promptContext = new A2UiPromptContext(
                request.content(),
                buildContextHints(request),
                catalogId,
                extractSupportedCatalogIds(request));
        GeneratedSurface generated = generationAdapter.generate(createClient(), promptContext, collector);
        if (generated == null || !generated.producedSurface()) {
            throw new SurfaceExecutionException(
                    generationAdapter.missingSurfaceMessage(),
                    SurfaceErrorCodes.TRANSFORM_FAILED,
                    null);
        }
        return generated.pendingWrites();
    }

    /**
     * The compose worker is a pooled thread. {@link #cancel} interrupts it only while it is inside
     * this request, and {@link #end()} clears the flag before the thread can run another request.
     * A cancel that wins before {@link #begin()} is remembered and applied there.
     */
    private static final class Inflight {
        private Thread thread;
        private boolean finished;
        private boolean cancelRequested;

        private void begin() {
            synchronized (this) {
                this.thread = Thread.currentThread();
                if (this.cancelRequested) {
                    this.thread.interrupt();
                }
            }
        }

        private void end() {
            synchronized (this) {
                this.finished = true;
                this.thread = null;
                Thread.interrupted();
            }
        }

        private boolean cancelRequested() {
            synchronized (this) {
                return this.cancelRequested;
            }
        }

        /**
         * @return true when the task has not started, so the caller can dispose the schedule
         */
        private boolean cancel(A2UiRuntimeEventCollector collector) {
            boolean notStarted;
            synchronized (this) {
                this.cancelRequested = true;
                notStarted = !this.finished && this.thread == null;
                if (!this.finished && this.thread != null) {
                    this.thread.interrupt();
                }
            }
            collector.cancel();
            return notStarted;
        }
    }

    private static void emit(Sinks.Many<A2UiRuntimeEvent> sink, A2UiRuntimeEvent event) {
        try {
            sink.emitNext(event, RETRY_NON_SERIALIZED);
        } catch (Sinks.EmissionException ignored) {
            // The subscriber already cancelled, or the sink already terminated.
        }
    }

    private static void complete(Sinks.Many<A2UiRuntimeEvent> sink) {
        try {
            sink.emitComplete(RETRY_NON_SERIALIZED);
        } catch (Sinks.EmissionException ignored) {
            // The subscriber already cancelled.
        }
    }

    private static void emitError(Sinks.Many<A2UiRuntimeEvent> sink, RuntimeException error) {
        try {
            sink.emitError(error, RETRY_NON_SERIALIZED);
        } catch (Sinks.EmissionException ignored) {
            // The subscriber already cancelled.
        }
    }

    private ChatClient createClient() {
        return ChatClientFactories.cloneWithAdvisors(chatClientBuilder, advisors);
    }

    private static List<A2UiRuntimeEvent> toRuntimeEvents(
            A2UiRuntimeEventCollector collector,
            List<A2UiRuntimeEvent> streamedDuringCompose,
            List<A2UiMessage> renderedMessages) {
        List<A2UiRuntimeEvent> events = new ArrayList<>();
        if (streamedDuringCompose != null && !streamedDuringCompose.isEmpty()) {
            events.addAll(streamedDuringCompose);
        } else {
            events.addAll(collector.drain());
        }
        for (A2UiMessage message : renderedMessages) {
            events.add(new A2UiRuntimeEvent.Surface(message));
        }
        return events;
    }

    private static String buildContextHints(A2UiSurfaceRequest request) {
        if (request.context() == null) {
            return null;
        }
        StringBuilder hints = new StringBuilder();
        if (request.context().intent() != null) {
            hints.append("Intent: ").append(request.context().intent()).append(". ");
        }
        if (request.context().preferredComponents() != null && !request.context().preferredComponents().isEmpty()) {
            hints.append("Preferred components: ")
                    .append(String.join(", ", request.context().preferredComponents()))
                    .append(". ");
        }
        if (request.context().instructions() != null) {
            hints.append(request.context().instructions());
        }
        String value = hints.toString().trim();
        return value.isEmpty() ? null : value;
    }

    private static List<String> extractSupportedCatalogIds(A2UiSurfaceRequest request) {
        A2UiSurfaceRequest.ClientCapabilities capabilities = A2UiRendererCapabilities.resolve(request);
        if (capabilities == null) {
            return List.of();
        }
        List<String> ids = capabilities.supportedCatalogIds();
        return ids == null ? List.of() : ids;
    }
}
