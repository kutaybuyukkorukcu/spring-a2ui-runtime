package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Resolves catalog negotiation input from a stream request. v1.0 transport
 * metadata wins over the deprecated top-level {@code a2uiClientCapabilities}.
 */
public final class A2UiRendererCapabilities {

    static final String METADATA = "metadata";
    static final String RENDERER_CAPABILITIES = "a2uiRendererCapabilities";
    static final String VERSION_1_0 = "1.0";
    static final String SUPPORTED_CATALOG_IDS = "supportedCatalogIds";
    static final String INLINE_CATALOGS = "inlineCatalogs";

    private A2UiRendererCapabilities() {
    }

    public static A2UiSurfaceRequest.ClientCapabilities resolve(A2UiSurfaceRequest request) {
        if (request == null) {
            return null;
        }
        Map<String, Object> metadata = request.metadata();
        if (metadata == null) {
            return request.a2uiClientCapabilities();
        }
        if (!metadata.containsKey(RENDERER_CAPABILITIES) || metadata.get(RENDERER_CAPABILITIES) == null) {
            return request.a2uiClientCapabilities();
        }
        return parseVersion10(metadata.get(RENDERER_CAPABILITIES));
    }

    static A2UiSurfaceRequest.ClientCapabilities parseVersion10(Object capabilities) {
        if (!(capabilities instanceof Map<?, ?> capabilitiesMap)) {
            throw invalid("metadata.a2uiRendererCapabilities must be an object");
        }
        if (!capabilitiesMap.containsKey(VERSION_1_0) || capabilitiesMap.get(VERSION_1_0) == null) {
            throw invalid("metadata.a2uiRendererCapabilities must include a \"1.0\" entry");
        }
        Object versionEntry = capabilitiesMap.get(VERSION_1_0);
        if (!(versionEntry instanceof Map<?, ?> versionMap)) {
            throw invalid("metadata.a2uiRendererCapabilities[\"1.0\"] must be an object");
        }
        if (!versionMap.containsKey(SUPPORTED_CATALOG_IDS) || versionMap.get(SUPPORTED_CATALOG_IDS) == null) {
            throw invalid("metadata.a2uiRendererCapabilities[\"1.0\"].supportedCatalogIds is required");
        }
        List<String> supportedCatalogIds = stringList(
                versionMap.get(SUPPORTED_CATALOG_IDS),
                "metadata.a2uiRendererCapabilities[\"1.0\"].supportedCatalogIds");
        List<Map<String, Object>> inlineCatalogs = null;
        if (versionMap.containsKey(INLINE_CATALOGS) && versionMap.get(INLINE_CATALOGS) != null) {
            inlineCatalogs = objectList(
                    versionMap.get(INLINE_CATALOGS),
                    "metadata.a2uiRendererCapabilities[\"1.0\"].inlineCatalogs");
        }
        return new A2UiSurfaceRequest.ClientCapabilities(supportedCatalogIds, inlineCatalogs);
    }

    static void requireMetadataObject(Object metadata) {
        if (metadata != null && !(metadata instanceof Map<?, ?>)) {
            throw invalid("metadata must be an object");
        }
    }

    private static List<String> stringList(Object value, String path) {
        if (!(value instanceof List<?> list)) {
            throw invalid(path + " must be an array of strings");
        }
        List<String> ids = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof String text)) {
                throw invalid(path + " must be an array of strings");
            }
            ids.add(text);
        }
        return List.copyOf(ids);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objectList(Object value, String path) {
        if (!(value instanceof List<?> list)) {
            throw invalid(path + " must be an array of objects");
        }
        List<Map<String, Object>> catalogs = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                throw invalid(path + " must be an array of objects");
            }
            catalogs.add((Map<String, Object>) map);
        }
        return List.copyOf(catalogs);
    }

    static SurfaceExecutionException invalid(String message) {
        return new SurfaceExecutionException(message, A2UiErrorCode.INVALID_CLIENT_EVENT.code(), null);
    }
}
