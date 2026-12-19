package com.kutaybuyukkorukcu.a2ui.runtime.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parses {@code a2uiRendererDataModel} transport metadata against the v1.0
 * {@code renderer_data_model.json} shape: version {@code 1.0} and a
 * {@code surfaces} object of surface-id to data-model object.
 */
public final class A2UiRendererDataModelParser {

    private A2UiRendererDataModelParser() {
    }

    public static A2UiRendererDataModel parse(JsonNode node) {
        if (node == null || !node.isObject()) {
            throw invalid("a2uiRendererDataModel must be an object");
        }
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!"version".equals(name) && !"surfaces".equals(name)) {
                throw invalid("a2uiRendererDataModel has unknown key: " + name);
            }
        }
        JsonNode version = node.get("version");
        if (version == null || !version.isTextual() || !A2UiProtocol.isSupportedVersion(version.asText())) {
            throw invalid("a2uiRendererDataModel.version must be 1.0");
        }
        JsonNode surfaces = node.get("surfaces");
        if (surfaces == null || !surfaces.isObject()) {
            throw invalid("a2uiRendererDataModel.surfaces is required");
        }
        Map<String, Map<String, Object>> models = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = surfaces.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            if (entry.getKey() == null || entry.getKey().isBlank()) {
                throw invalid("a2uiRendererDataModel surface id is required");
            }
            if (entry.getValue() == null || !entry.getValue().isObject()) {
                throw invalid("a2uiRendererDataModel surface must be an object");
            }
            models.put(entry.getKey(), objectMap(entry.getValue()));
        }
        return new A2UiRendererDataModel(version.asText(), models);
    }

    private static Map<String, Object> objectMap(JsonNode node) {
        Map<String, Object> map = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            map.put(entry.getKey(), jsonValue(entry.getValue()));
        }
        return map;
    }

    private static Object jsonValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isIntegralNumber()) {
            return node.canConvertToLong() ? node.longValue() : node.bigIntegerValue();
        }
        if (node.isNumber()) {
            return node.doubleValue();
        }
        if (node.isArray()) {
            java.util.List<Object> list = new java.util.ArrayList<>();
            node.forEach(child -> list.add(jsonValue(child)));
            return list;
        }
        if (node.isObject()) {
            return objectMap(node);
        }
        return node.asText();
    }

    private static A2UiEnvelopeException invalid(String message) {
        return new A2UiEnvelopeException(A2UiErrorCode.INVALID_CLIENT_EVENT.code(), message);
    }
}
