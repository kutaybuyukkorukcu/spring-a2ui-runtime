package com.kutaybuyukkorukcu.a2ui.runtime.protocol;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Renderer-reported surface data models from transport metadata
 * ({@code a2uiRendererDataModel}). This is the renderer's local state at the
 * time of the message. It is not host authority.
 */
public record A2UiRendererDataModel(String version, Map<String, Map<String, Object>> surfaces) {

    public A2UiRendererDataModel {
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("version is required");
        }
        surfaces = copySurfaces(surfaces);
    }

    public Map<String, Object> surface(String surfaceId) {
        if (surfaceId == null) {
            return Map.of();
        }
        Map<String, Object> model = surfaces.get(surfaceId);
        return model == null ? Map.of() : model;
    }

    private static Map<String, Map<String, Object>> copySurfaces(Map<String, Map<String, Object>> surfaces) {
        if (surfaces == null || surfaces.isEmpty()) {
            return Map.of();
        }
        Map<String, Map<String, Object>> copy = new LinkedHashMap<>();
        surfaces.forEach((id, model) -> copy.put(id, freezeModel(model)));
        return Collections.unmodifiableMap(copy);
    }

    /**
     * JSON objects may contain null field values. {@link Map#copyOf} rejects those,
     * so the freeze is an unmodifiable {@link LinkedHashMap} copy.
     */
    private static Map<String, Object> freezeModel(Map<String, Object> model) {
        if (model == null || model.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(model));
    }
}
