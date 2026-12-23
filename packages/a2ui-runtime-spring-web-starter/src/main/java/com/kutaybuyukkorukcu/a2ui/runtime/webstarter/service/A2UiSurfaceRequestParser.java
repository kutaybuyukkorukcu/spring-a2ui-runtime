package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import java.util.Map;

/**
 * HTTP carrier for {@code POST /a2ui/surface/stream}. Optional sibling
 * {@code metadata} is transport metadata, matching {@code POST /a2ui/actions}.
 */
public final class A2UiSurfaceRequestParser {

    private A2UiSurfaceRequestParser() {
    }

    @SuppressWarnings("unchecked")
    public static A2UiSurfaceRequest parse(JsonNode body, ObjectMapper mapper) {
        if (body == null || body.isNull() || !body.isObject()) {
            throw A2UiRendererCapabilities.invalid("stream body must be a JSON object");
        }
        try {
            Map<String, Object> payload = mapper.convertValue(body, Map.class);
            Object metadata = payload.get(A2UiRendererCapabilities.METADATA);
            A2UiRendererCapabilities.requireMetadataObject(metadata);
            if (metadata instanceof Map<?, ?> metadataMap
                    && metadataMap.containsKey(A2UiRendererCapabilities.RENDERER_CAPABILITIES)
                    && metadataMap.get(A2UiRendererCapabilities.RENDERER_CAPABILITIES) != null) {
                A2UiRendererCapabilities.parseVersion10(
                        metadataMap.get(A2UiRendererCapabilities.RENDERER_CAPABILITIES));
            }
            A2UiSurfaceRequest request = mapper.convertValue(payload, A2UiSurfaceRequest.class);
            if (payload.containsKey("a2uiClientCapabilities")
                    && payload.get("a2uiClientCapabilities") != null
                    && !(payload.get("a2uiClientCapabilities") instanceof Map<?, ?>)) {
                throw A2UiRendererCapabilities.invalid("a2uiClientCapabilities must be an object");
            }
            return request;
        } catch (IllegalArgumentException ex) {
            throw A2UiRendererCapabilities.invalid("stream body could not be parsed");
        }
    }
}
