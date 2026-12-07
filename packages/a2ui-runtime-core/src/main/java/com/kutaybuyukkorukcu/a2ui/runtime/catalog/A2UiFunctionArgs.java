package com.kutaybuyukkorukcu.a2ui.runtime.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiNetworkntSchemas;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class A2UiFunctionArgs {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private A2UiFunctionArgs() {
    }

    public static List<String> violations(A2UiCatalogFunction function, Map<String, Object> args) {
        Map<String, Object> argsSchema = argsSchema(function);
        if (argsSchema.isEmpty()) {
            return List.of();
        }
        JsonNode schemaNode = MAPPER.valueToTree(resolveSchema(argsSchema));
        try {
            SchemaRegistry registry = A2UiNetworkntSchemas.inlineDraft202012Registry();
            Schema schema = A2UiNetworkntSchemas.schemaFromJacksonTree(registry, schemaNode);
            List<Error> messages =
                    A2UiNetworkntSchemas.validate(schema, MAPPER.valueToTree(args == null ? Map.of() : args));
            if (messages.isEmpty()) {
                return List.of();
            }
            List<String> violations = new ArrayList<>();
            for (Error message : messages) {
                violations.add(message.getMessage());
            }
            return List.copyOf(violations);
        } catch (Exception ex) {
            throw new IllegalStateException("failed to validate function args", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> argsSchema(A2UiCatalogFunction function) {
        if (function == null) {
            return Map.of();
        }
        Object properties = function.definition().get("properties");
        if (!(properties instanceof Map<?, ?> propertiesMap)) {
            return Map.of();
        }
        Object args = propertiesMap.get("args");
        if (!(args instanceof Map<?, ?> argsMap) || argsMap.isEmpty()) {
            return Map.of();
        }
        return (Map<String, Object>) argsMap;
    }

    /**
     * Inlines catalog {@code $ref}s the same way component prop validation does, so a relative
     * {@code common_types.json#/$defs/...} reference is not loaded as a URI.
     */
    private static Map<String, Object> resolveSchema(Map<String, Object> schema) {
        Object ref = schema.get("$ref");
        if (ref instanceof String refString) {
            Map<String, Object> inlined = A2UiCatalogRefSchemas.inline(refString);
            if (inlined != null) {
                Map<String, Object> resolved = new LinkedHashMap<>(inlined);
                Object description = schema.get("description");
                if (description != null) {
                    resolved.put("description", description);
                }
                return resolveSchema(resolved);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : schema.entrySet()) {
            out.put(entry.getKey(), resolveNode(entry.getValue()));
        }
        return out;
    }

    private static Object resolveNode(Object node) {
        if (node instanceof Map<?, ?> map) {
            return resolveSchema(A2UiMaps.copyOf(map));
        }
        if (node instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(resolveNode(item));
            }
            return copy;
        }
        return node;
    }
}
