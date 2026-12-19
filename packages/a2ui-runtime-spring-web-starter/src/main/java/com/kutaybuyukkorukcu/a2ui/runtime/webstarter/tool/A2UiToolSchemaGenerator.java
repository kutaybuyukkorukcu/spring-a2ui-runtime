package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRefSchemas;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiMaps;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Generates the JSON Schema for the {@code renderA2Ui} tool's input parameters
 * from the A2UI catalog. Flat v0.9.1 form: {@code component} is a const string enum of
 * catalog types; Dynamic* props accept string | {@code {path}} (or number/boolean equivalents).
 */
public final class A2UiToolSchemaGenerator {

    private final A2UiCatalogRegistry catalogRegistry;
    private final ObjectMapper objectMapper;

    public A2UiToolSchemaGenerator(A2UiCatalogRegistry catalogRegistry) {
        this(catalogRegistry, new ObjectMapper());
    }

    public A2UiToolSchemaGenerator(A2UiCatalogRegistry catalogRegistry, ObjectMapper objectMapper) {
        this.catalogRegistry = catalogRegistry;
        this.objectMapper = objectMapper;
    }

    public String renderA2UiInputSchema(String catalogId) {
        Map<String, Object> schema = buildSchemaMap(catalogId);
        try {
            return objectMapper.writeValueAsString(schema);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize renderA2Ui tool schema", e);
        }
    }

    private Map<String, Object> buildSchemaMap(String catalogId) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("$schema", "https://json-schema.org/draft/2020-12/schema");
        root.put("type", "object");

        Map<String, Object> properties = new LinkedHashMap<>();

        properties.put("surfaceId", Map.of(
                "type", "string",
                "description", "Planner hint for surface id; runtime pins negotiated surface id"));

        properties.put("root", Map.of(
                "type", "string",
                "const", "root",
                "description", "Root component id must be \"root\""));

        properties.put("components", buildComponentsSchema(catalogId));

        properties.put("data", Map.of(
                "type", "object",
                "description",
                "Plain JSON data model values. Keys map under path \"/\"; values are native JSON.",
                "additionalProperties", true));

        root.put("properties", properties);
        root.put("required", List.of("surfaceId", "root", "components"));
        root.put("additionalProperties", false);

        Object sanitized = sanitizeOpenAiRegex(root);
        if (!(sanitized instanceof Map<?, ?> sanitizedMap)) {
            throw new IllegalStateException("renderA2Ui tool schema sanitizer did not return an object");
        }
        return A2UiMaps.asMutable(sanitizedMap);
    }

    /**
     * OpenAI tool schemas reject {@code \\p{...}} Unicode property escapes. Catalog
     * validation still applies the UAX #31 identifier pattern after the model returns.
     */
    private static Object sanitizeOpenAiRegex(Object node) {
        if (node instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                Object value = entry.getValue();
                if ("patternProperties".equals(key) && value instanceof Map<?, ?> patterns) {
                    Map<String, Object> rewritten = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> pattern : patterns.entrySet()) {
                        rewritten.put(
                                openAiSafeRegex(String.valueOf(pattern.getKey())),
                                sanitizeOpenAiRegex(pattern.getValue()));
                    }
                    copy.put(key, rewritten);
                } else if ("pattern".equals(key) && value instanceof String regex) {
                    copy.put(key, openAiSafeRegex(regex));
                } else {
                    copy.put(key, sanitizeOpenAiRegex(value));
                }
            }
            return copy;
        }
        if (node instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(sanitizeOpenAiRegex(item));
            }
            return copy;
        }
        return node;
    }

    private static String openAiSafeRegex(String regex) {
        if (regex == null || !regex.contains("\\p{")) {
            return regex;
        }
        String rewritten = regex
                .replace("\\p{XID_Start}", "A-Za-z")
                .replace("\\p{XID_Continue}", "A-Za-z0-9_");
        return rewritten.contains("\\p{") ? "^[A-Za-z_][A-Za-z0-9_]*$" : rewritten;
    }

    private Map<String, Object> buildComponentsSchema(String catalogId) {
        Set<String> componentTypes = catalogRegistry.componentTypesForCatalog(catalogId);
        String typeList = String.join(", ", componentTypes);

        Map<String, Object> stringComponent = new LinkedHashMap<>();
        stringComponent.put("type", "string");
        stringComponent.put("enum", List.copyOf(componentTypes));
        stringComponent.put("description", "Catalog component type name. Props are sibling fields.");

        Map<String, Object> itemSchema = new LinkedHashMap<>();
        itemSchema.put("type", "object");
        itemSchema.put("required", List.of("id", "component"));

        Map<String, Object> itemProperties = new LinkedHashMap<>();
        itemProperties.put("id", Map.of("type", "string", "description", "Unique component id"));
        itemProperties.put("component", stringComponent);

        // Embed per-type prop hints as additionalProperties guidance via description;
        // flat form uses sibling props with additionalProperties true.
        for (String componentType : componentTypes) {
            Map<String, Object> typeProps = buildComponentTypeProps(catalogId, componentType);
            for (Map.Entry<String, Object> entry : typeProps.entrySet()) {
                itemProperties.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
        itemSchema.put("properties", itemProperties);
        itemSchema.put("additionalProperties", true);
        itemSchema.put("description",
                "Flat component: id + component type string + sibling props. Allowed types: " + typeList);

        Map<String, Object> componentsSchema = new LinkedHashMap<>();
        componentsSchema.put("type", "array");
        componentsSchema.put("description",
                "Flat array of component objects. Every child UI element must be its own entry; "
                        + "reference children by id only (never inline nested components). "
                        + "Root component id must be \"root\".");
        componentsSchema.put("items", itemSchema);
        return componentsSchema;
    }

    private Map<String, Object> buildComponentTypeProps(String catalogId, String componentType) {
        Map<String, Object> catalogSchema = catalogRegistry.componentSchema(catalogId, componentType);
        Map<String, Object> adaptedProps = new LinkedHashMap<>();
        Object catalogProperties = catalogSchema.get("properties");
        if (catalogProperties instanceof Map<?, ?> propsMap) {
            for (Map.Entry<?, ?> entry : propsMap.entrySet()) {
                String propName = String.valueOf(entry.getKey());
                if ("id".equals(propName) || "component".equals(propName)) {
                    continue;
                }
                if (entry.getValue() instanceof Map<?, ?> propSchema) {
                    adaptedProps.put(propName, adaptPropSchema(A2UiMaps.copyOf(propSchema)));
                }
            }
        }
        return adaptedProps;
    }

    /**
     * Inline every {@code $ref} in this prop, including refs nested under {@code items},
     * {@code properties}, and {@code oneOf}. {@link A2UiCatalogRefSchemas#expand} throws when a
     * ref would otherwise collapse to {@code {}}.
     */
    private Map<String, Object> adaptPropSchema(Map<String, Object> catalogPropSchema) {
        return A2UiCatalogRefSchemas.expand(catalogPropSchema);
    }
}
