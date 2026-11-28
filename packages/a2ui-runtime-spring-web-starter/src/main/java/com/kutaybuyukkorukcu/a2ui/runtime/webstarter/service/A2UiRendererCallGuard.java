package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogFunction;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiIdentifiers;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiFunctionId;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Rejects a {@code callRendererFunction} the host frontend must not run, mints {@code functionCallId},
 * and remembers the pair for the later POST. The agent caller boundary covers the target and every
 * nested {@code @call} and {@code formatString} {@code ${...}} call in {@code args}.
 */
public final class A2UiRendererCallGuard {

    private static final String FORMAT_STRING = "formatString";

    private final A2UiCatalogRegistry catalogs;
    private final A2UiPendingRendererCalls pending;

    public A2UiRendererCallGuard(A2UiCatalogRegistry catalogs, A2UiPendingRendererCalls pending) {
        this.catalogs = catalogs;
        this.pending = pending;
    }

    public Optional<A2UiFunctionId> consume(String functionCallId) {
        return pending.consume(functionCallId);
    }

    /**
     * One ordered run of agent messages (a POST response or an SSE stream). It remembers each
     * {@code createSurface} default catalog so a later nested call without {@code catalogId} resolves there.
     */
    public Batch batch() {
        return new Batch();
    }

    public List<A2UiMessage> prepare(List<A2UiMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return List.of();
        }
        Batch batch = batch();
        List<A2UiMessage> prepared = new ArrayList<>(messages.size());
        for (A2UiMessage message : messages) {
            prepared.add(batch.prepare(message));
        }
        return List.copyOf(prepared);
    }

    public final class Batch {

        private final Map<String, String> surfaceCatalogs = new HashMap<>();

        private Batch() {
        }

        public A2UiMessage prepare(A2UiMessage message) {
            if (message instanceof A2UiMessage.CreateSurface create) {
                surfaceCatalogs.put(create.surfaceId(), blankToNull(create.catalogId()));
            } else if (message instanceof A2UiMessage.DeleteSurface delete) {
                surfaceCatalogs.remove(delete.surfaceId());
            }
            if (message instanceof A2UiMessage.CallRendererFunction call) {
                return prepareCall(call);
            }
            return message;
        }

        private A2UiMessage.CallRendererFunction prepareCall(A2UiMessage.CallRendererFunction call) {
            if (call.catalogId() == null || call.catalogId().isBlank()) {
                throw failed("callRendererFunction requires catalogId", A2UiErrorCode.MISSING_CATALOG_ID.code(), Map.of());
            }
            if (call.call() == null || call.call().isBlank() || A2UiIdentifiers.INDEX_CALL.equals(call.call())) {
                throw failed(
                        "callRendererFunction @call is not a host function",
                        A2UiErrorCode.INVALID_FUNCTION_CALL.code(),
                        Map.of());
            }
            if (!catalogs.isSupportedCatalogId(call.catalogId())) {
                throw failed(
                        "Unsupported catalog",
                        A2UiErrorCode.UNSUPPORTED_CATALOG_ID.code(),
                        Map.of("catalogId", call.catalogId()));
            }
            A2UiCatalogFunction definition = catalogs.function(call.catalogId(), call.call());
            if (definition == null) {
                throw failed(
                        "Unknown function",
                        A2UiErrorCode.UNKNOWN_FUNCTION.code(),
                        Map.of("catalogId", call.catalogId()));
            }
            if (!agentMayCall(definition)) {
                throw forbidden(call.catalogId());
            }
            checkTemplate(call.call(), call.args(), new Home.Catalog(call.catalogId()));
            checkNested(call.args(), homeOf(call));
            String functionCallId = call.functionCallId() == null || call.functionCallId().isBlank()
                    ? UUID.randomUUID().toString()
                    : call.functionCallId();
            try {
                pending.remember(functionCallId, new A2UiFunctionId(call.catalogId(), call.call()));
            } catch (IllegalStateException ex) {
                throw failed(ex.getMessage(), A2UiErrorCode.INVALID_FUNCTION_CALL.code(), Map.of("functionCallId", functionCallId));
            }
            return new A2UiMessage.CallRendererFunction(
                    call.surfaceId(), functionCallId, call.catalogId(), call.call(), call.args());
        }

        private Home homeOf(A2UiMessage.CallRendererFunction call) {
            if (call.surfaceId() == null) {
                return new Home.Catalog(call.catalogId());
            }
            if (!surfaceCatalogs.containsKey(call.surfaceId())) {
                return new Home.UnknownSurface();
            }
            String surfaceDefault = surfaceCatalogs.get(call.surfaceId());
            return surfaceDefault == null ? new Home.NoDefault() : new Home.Catalog(surfaceDefault);
        }
    }

    private void checkNested(Map<String, Object> args, Home home) {
        Deque<Object> nodes = new ArrayDeque<>();
        pushAll(nodes, args == null ? List.of() : args.values());
        while (!nodes.isEmpty()) {
            Object node = nodes.pop();
            if (node instanceof Collection<?> items) {
                pushAll(nodes, items);
            } else if (node instanceof Map<?, ?> map && map.get("@call") instanceof String name) {
                checkNestedCall(name, map, home);
                Object nestedArgs = map.get("args");
                pushAll(nodes, nestedArgs instanceof Map<?, ?> argMap ? argMap.values() : Collections.singleton(nestedArgs));
            } else if (node instanceof Map<?, ?> map) {
                pushAll(nodes, map.values());
            }
        }
    }

    private static void pushAll(Deque<Object> nodes, Collection<?> items) {
        for (Object item : items) {
            if (item != null) {
                nodes.push(item);
            }
        }
    }

    private void checkNestedCall(String name, Map<?, ?> record, Home home) {
        if (name.startsWith("@")) {
            return;
        }
        Home callHome = record.get("catalogId") instanceof String catalogId ? new Home.Catalog(catalogId) : home;
        Optional<String> resolved = checkCaller(name, callHome);
        if (resolved.isPresent()) {
            checkTemplate(name, record.get("args"), new Home.Catalog(resolved.get()));
        } else if (callHome instanceof Home.UnknownSurface) {
            checkTemplate(name, record.get("args"), callHome);
        }
    }

    /**
     * Applies the agent caller boundary to one nested call and returns the catalog it runs in, when known.
     * A catalog this runtime does not hold, or a function it does not declare, is left to the renderer.
     */
    private Optional<String> checkCaller(String name, Home home) {
        return switch (home) {
            case Home.Catalog catalog -> {
                A2UiCatalogFunction definition = catalogs.isSupportedCatalogId(catalog.catalogId())
                        ? catalogs.function(catalog.catalogId(), name)
                        : null;
                if (definition == null) {
                    yield Optional.empty();
                }
                if (!agentMayCall(definition)) {
                    throw forbidden(catalog.catalogId());
                }
                yield Optional.of(catalog.catalogId());
            }
            case Home.UnknownSurface ignored -> {
                List<String> declaring = catalogs.supportedCatalogIds().stream()
                        .filter(catalogId -> catalogs.function(catalogId, name) != null)
                        .toList();
                if (!declaring.isEmpty()
                        && declaring.stream().noneMatch(catalogId -> agentMayCall(catalogs.function(catalogId, name)))) {
                    throw forbidden(declaring.get(0));
                }
                yield Optional.empty();
            }
            case Home.NoDefault ignored -> Optional.empty();
        };
    }

    private void checkTemplate(String name, Object args, Home home) {
        if (!FORMAT_STRING.equals(name)
                || !(args instanceof Map<?, ?> argMap)
                || !(argMap.get("value") instanceof String template)) {
            return;
        }
        for (String call : A2UiTemplateCalls.in(template)) {
            if (!call.startsWith("@")) {
                checkCaller(call, home);
            }
        }
    }

    private static boolean agentMayCall(A2UiCatalogFunction definition) {
        return !definition.requiresUserActivation()
                && (A2UiIdentifiers.AGENT_ONLY.equals(definition.allowedCallers())
                        || A2UiIdentifiers.RENDERER_OR_AGENT.equals(definition.allowedCallers()));
    }

    private static SurfaceExecutionException forbidden(String catalogId) {
        return failed(
                "rendererOnly functions are not emitted as callRendererFunction",
                A2UiErrorCode.INVALID_FUNCTION_CALL.code(),
                Map.of("catalogId", catalogId));
    }

    private static SurfaceExecutionException failed(String message, String code, Map<String, Object> details) {
        return new SurfaceExecutionException(message, code, details);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** Where a nested call without {@code catalogId} runs. */
    private sealed interface Home {
        record Catalog(String catalogId) implements Home {}

        record UnknownSurface() implements Home {}

        record NoDefault() implements Home {}
    }
}
