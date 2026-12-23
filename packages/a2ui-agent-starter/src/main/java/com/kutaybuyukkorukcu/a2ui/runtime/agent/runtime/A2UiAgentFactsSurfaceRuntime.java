package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.properties.A2UiWebProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEvent;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import java.util.ArrayList;
import java.util.List;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Runs the host-tool facts hop, then delegates to the UI compose runtime.
 */
public final class A2UiAgentFactsSurfaceRuntime implements A2UiSurfaceRuntime {

    private final A2UiSurfaceRuntime composeRuntime;
    private final A2UiFactsHop factsHop;
    private final boolean lifecycleEventsEnabled;

    public A2UiAgentFactsSurfaceRuntime(
            A2UiSurfaceRuntime composeRuntime,
            A2UiFactsHop factsHop,
            A2UiWebProperties webProperties) {
        this.composeRuntime = composeRuntime;
        this.factsHop = factsHop;
        this.lifecycleEventsEnabled = webProperties != null && webProperties.getStream().isLifecycleEvents();
    }

    @Override
    public Flux<A2UiRuntimeEvent> stream(A2UiSurfaceRequest request, String requestId, String catalogId) {
        return Mono.fromCallable(() -> runHop(request, requestId))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMapMany(hop -> {
                    Flux<A2UiRuntimeEvent> compose =
                            composeRuntime.stream(hop.request(), requestId, catalogId);
                    if (!lifecycleEventsEnabled || hop.progress().isEmpty()) {
                        return compose;
                    }
                    return Flux.fromIterable(hop.progress()).concatWith(compose);
                });
    }

    @Override
    public String getActiveModelName() {
        return composeRuntime.getActiveModelName();
    }

    private HopResult runHop(A2UiSurfaceRequest request, String requestId) {
        List<A2UiRuntimeEvent> progress = new ArrayList<>();
        A2UiSurfaceRequest enriched = factsHop.enrich(
                request, requestId, lifecycleEventsEnabled, progress::add);
        return new HopResult(enriched, List.copyOf(progress));
    }

    private record HopResult(A2UiSurfaceRequest request, List<A2UiRuntimeEvent> progress) {
    }
}
