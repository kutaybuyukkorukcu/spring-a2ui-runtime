package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogFunction;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiIdentifiers;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiFunctionId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Exact {@link A2UiFunctionId} lookup for host functions the runtime executes.
 * A bean whose catalog entry is {@code agentOnly} or {@code requiresUserActivation}, missing from the
 * catalog, or duplicated fails startup. Lookup takes a full {@link A2UiFunctionId}: this process has no
 * surface table, so a call without {@code catalogId} cannot be resolved here.
 */
public final class A2UiAgentFunctionRegistry {

    private final Map<A2UiFunctionId, A2UiAgentFunction> byId;
    private final A2UiCatalogRegistry catalogs;

    public A2UiAgentFunctionRegistry(List<A2UiAgentFunction> functions, A2UiCatalogRegistry catalogs) {
        if (catalogs == null) {
            throw new IllegalStateException("catalog registry is required");
        }
        Map<A2UiFunctionId, A2UiAgentFunction> ids = new LinkedHashMap<>();
        if (functions != null) {
            for (A2UiAgentFunction function : functions) {
                if (function == null || function.id() == null) {
                    throw new IllegalStateException("agent function id is required");
                }
                A2UiFunctionId id = function.id();
                if (A2UiIdentifiers.INDEX_CALL.equals(id.call()) || !A2UiIdentifiers.isUax31(id.call())) {
                    throw new IllegalStateException("agent function call is not a catalog function name");
                }
                A2UiCatalogFunction definition = catalogs.function(id.catalogId(), id.call());
                if (definition == null) {
                    throw new IllegalStateException("agent function is not in the catalog: " + id.catalogId());
                }
                if (A2UiIdentifiers.AGENT_ONLY.equals(definition.allowedCallers())) {
                    throw new IllegalStateException("agent function allowedCallers must not be agentOnly");
                }
                if (definition.requiresUserActivation()) {
                    throw new IllegalStateException("agent function must not require user activation");
                }
                if (ids.putIfAbsent(id, function) != null) {
                    throw new IllegalStateException("duplicate agent function");
                }
            }
        }
        this.byId = Map.copyOf(ids);
        this.catalogs = catalogs;
    }

    public static A2UiAgentFunctionRegistry empty(A2UiCatalogRegistry catalogs) {
        return new A2UiAgentFunctionRegistry(List.of(), catalogs);
    }

    /**
     * Routes one {@code callAgentFunction}. A registered bean runs. Without one, a {@code rendererOnly}
     * definition is {@link Resolved.Forbidden} (the renderer should have run it locally), {@code agentOnly}
     * is {@link Resolved.Forbidden}, and {@code rendererOrAgent} is {@link Resolved.Unknown}.
     */
    public Resolved classify(A2UiFunctionId id) {
        if (A2UiIdentifiers.INDEX_CALL.equals(id.call())) {
            return new Resolved.Invalid(id.call());
        }
        if (!catalogs.isSupportedCatalogId(id.catalogId())) {
            return new Resolved.UnsupportedCatalog(id.catalogId(), id.call());
        }
        A2UiCatalogFunction definition = catalogs.function(id.catalogId(), id.call());
        if (definition == null) {
            return new Resolved.Unknown(id.catalogId(), id.call());
        }
        A2UiAgentFunction function = byId.get(id);
        if (function != null) {
            return new Resolved.Ready(id, function);
        }
        if (A2UiIdentifiers.RENDERER_OR_AGENT.equals(definition.allowedCallers())) {
            return new Resolved.Unknown(id.catalogId(), id.call());
        }
        return new Resolved.Forbidden(id);
    }

    public String formatPlannerBlock() {
        if (byId.isEmpty()) {
            return "";
        }
        StringBuilder block = new StringBuilder("Registered agent functions:\n");
        for (A2UiFunctionId id : byId.keySet()) {
            block.append("- catalog ").append(id.catalogId()).append(" call ").append(id.call()).append('\n');
        }
        block.append("\nThese are function calls. Do not put them in action.event.name.");
        return block.toString();
    }

    public sealed interface Resolved {
        record Ready(A2UiFunctionId id, A2UiAgentFunction function) implements Resolved {}

        record Unknown(String catalogId, String call) implements Resolved {}

        record UnsupportedCatalog(String catalogId, String call) implements Resolved {}

        record Forbidden(A2UiFunctionId id) implements Resolved {}

        record MissingCatalogId(String call) implements Resolved {}

        record Invalid(String call) implements Resolved {}
    }
}
