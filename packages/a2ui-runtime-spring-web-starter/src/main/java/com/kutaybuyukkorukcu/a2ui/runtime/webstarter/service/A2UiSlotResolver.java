package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;

import java.util.Map;
import java.util.Set;

/**
 * Turns an optional stream-request slot reference or inline spec into one
 * resolved {@link A2UiSlotDeclaration}. Requests without a slot pass through.
 */
public final class A2UiSlotResolver {

    private final A2UiSlotRegistry registry;
    private final A2UiCatalogRegistry catalogRegistry;

    public A2UiSlotResolver(A2UiSlotRegistry registry, A2UiCatalogRegistry catalogRegistry) {
        this.registry = registry == null ? A2UiSlotRegistry.empty() : registry;
        this.catalogRegistry = catalogRegistry == null ? A2UiCatalogRegistry.shared() : catalogRegistry;
    }

    public A2UiSurfaceRequest resolve(A2UiSurfaceRequest request, String catalogId) {
        if (request == null) {
            return null;
        }
        A2UiSlotDeclaration resolved = resolveDeclaration(request, catalogId);
        if (resolved == null) {
            return request;
        }
        return request.withSlot(resolved);
    }

    A2UiSlotDeclaration resolveDeclaration(A2UiSurfaceRequest request, String catalogId) {
        String slotId = blankToNull(request.slotId());
        A2UiSlotDeclaration inline = request.slot();
        if (slotId == null && inline == null) {
            return null;
        }

        A2UiSlotDeclaration registered = null;
        if (slotId != null) {
            registered = registry.find(slotId).orElseThrow(() -> new SurfaceExecutionException(
                    "Unknown slot: " + slotId,
                    SurfaceErrorCodes.TRANSFORM_FAILED,
                    Map.of("slotId", slotId)));
        }

        A2UiSlotDeclaration resolved;
        if (registered != null && inline != null) {
            if (inline.id() != null && !inline.id().equals(registered.id())) {
                throw new SurfaceExecutionException(
                        "slot.id must match slotId",
                        SurfaceErrorCodes.TRANSFORM_FAILED,
                        Map.of("slotId", slotId, "slot.id", inline.id()));
            }
            resolved = registered.overlay(inline);
        } else if (registered != null) {
            resolved = registered;
        } else {
            resolved = inline;
        }

        validate(resolved, catalogId);
        return resolved;
    }

    private void validate(A2UiSlotDeclaration slot, String catalogId) {
        if (slot.id() == null) {
            throw new SurfaceExecutionException(
                    "slot.id is required",
                    SurfaceErrorCodes.TRANSFORM_FAILED,
                    null);
        }
        if (slot.allowedComponents() == null || slot.allowedComponents().isEmpty()) {
            throw new SurfaceExecutionException(
                    "slot.allowedComponents is required",
                    SurfaceErrorCodes.TRANSFORM_FAILED,
                    Map.of("slotId", slot.id()));
        }
        Set<String> catalogTypes = catalogRegistry.componentTypesForCatalog(catalogId);
        for (String type : slot.allowedComponents()) {
            if (!catalogTypes.contains(type)) {
                throw new SurfaceExecutionException(
                        "slot.allowedComponents contains a type that is not in this catalog: " + type,
                        SurfaceErrorCodes.TRANSFORM_FAILED,
                        Map.of("slotId", slot.id(), "componentType", type, "catalogId", catalogId));
            }
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
