package com.kutaybuyukkorukcu.a2ui.runtime.catalog;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared JSON Schema fragments for catalog {@code $ref}s (Dynamic*, ChildList, Action).
 * Used by prop validation and by tool-schema generation.
 */
public final class A2UiCatalogRefSchemas {

    private static final Map<String, Object> VENDORED_EXTENSIONS = vendoredDef("Extensions");

    private A2UiCatalogRefSchemas() {
    }

    public static Map<String, Object> inline(String ref) {
        String defName = defName(ref);
        if (defName == null) {
            return null;
        }
        return switch (defName) {
            case "DynamicStringList" -> dynamicStringListSchema();
            case "DynamicString" -> dynamicStringSchema();
            case "DynamicNumber" -> dynamicNumberSchema();
            case "DynamicBoolean" -> dynamicBooleanSchema();
            case "DynamicValue" -> dynamicValueSchema();
            case "DataBinding" -> dataBindingSchema();
            case "ComponentId" -> Map.of("type", "string");
            case "ChildList" -> childListSchema();
            case "Action" -> actionSchema();
            case "FunctionCall" -> functionCallSchema();
            case "CheckRule" -> checkRuleSchema();
            case "Checkable" -> checkableSchema();
            case "AccessibilityAttributes" -> accessibilitySchema();
            case "Extensions" -> extensionsSchema();
            default -> null;
        };
    }

    public static Map<String, Object> dataBindingSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("required", List.of("@path"));
        schema.put("additionalProperties", false);
        schema.put("properties", Map.of("@path", Map.of("type", "string")));
        return schema;
    }

    public static Map<String, Object> dynamicStringSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("oneOf", List.of(
                Map.of("type", "string"),
                dataBindingSchema(),
                functionCallSchema()));
        return schema;
    }

    public static Map<String, Object> dynamicNumberSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("oneOf", List.of(
                Map.of("type", "number"),
                dataBindingSchema(),
                functionCallSchema()));
        return schema;
    }

    public static Map<String, Object> dynamicBooleanSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("oneOf", List.of(
                Map.of("type", "boolean"),
                dataBindingSchema(),
                functionCallSchema()));
        return schema;
    }

    public static Map<String, Object> functionCallSchema() {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("type", "object");
        args.put("additionalProperties", true);
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("required", List.of("@call"));
        schema.put("additionalProperties", true);
        schema.put("properties", Map.of(
                "@call", Map.of("type", "string"),
                "catalogId", Map.of("type", "string"),
                "args", args));
        return schema;
    }

    public static Map<String, Object> dynamicStringListSchema() {
        Map<String, Object> array = new LinkedHashMap<>();
        array.put("type", "array");
        array.put("items", Map.of("type", "string"));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("oneOf", List.of(array, dataBindingSchema()));
        return schema;
    }

    public static Map<String, Object> dynamicValueSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("oneOf", List.of(
                Map.of("type", "string"),
                Map.of("type", "number"),
                Map.of("type", "boolean"),
                Map.of("type", "array"),
                Map.of("type", "object"),
                dataBindingSchema(),
                functionCallSchema()));
        return schema;
    }

    public static Map<String, Object> childListSchema() {
        Map<String, Object> bareList = new LinkedHashMap<>();
        bareList.put("type", "array");
        bareList.put("items", Map.of("type", "string"));

        Map<String, Object> template = new LinkedHashMap<>();
        template.put("type", "object");
        template.put("required", List.of("componentId", "path"));
        template.put("additionalProperties", false);
        template.put("properties", Map.of(
                "componentId", Map.of("type", "string"),
                "path", Map.of("type", "string")));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("oneOf", List.of(bareList, template));
        return schema;
    }

    public static Map<String, Object> checkRuleSchema() {
        Map<String, Object> condition = new LinkedHashMap<>();
        condition.put("oneOf", List.of(dataBindingSchema(), functionCallSchema()));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("required", List.of("condition"));
        schema.put("properties", Map.of(
                "condition", condition,
                "message", Map.of("type", "string")));
        return schema;
    }

    public static Map<String, Object> checkableSchema() {
        Map<String, Object> checks = new LinkedHashMap<>();
        checks.put("type", "array");
        checks.put("items", checkRuleSchema());
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("properties", Map.of("@checks", checks));
        return schema;
    }

    public static Map<String, Object> accessibilitySchema() {
        Map<String, Object> live = new LinkedHashMap<>();
        live.put("type", "string");
        live.put("enum", List.of("off", "polite", "assertive"));
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("label", dynamicStringSchema());
        properties.put("description", dynamicStringSchema());
        properties.put("live", live);
        properties.put("hidden", dynamicBooleanSchema());
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("properties", properties);
        return schema;
    }

    /**
     * {@code @metadata.extensions} uses the vendored {@code Extensions} def: UAX #31
     * {@code patternProperties} and {@code additionalProperties: false}. A handwritten
     * open object would accept keys the spec rejects, such as {@code 123start_with_number}.
     */
    public static Map<String, Object> extensionsSchema() {
        Object patterns = VENDORED_EXTENSIONS.get("patternProperties");
        if (!(patterns instanceof Map<?, ?> patternMap) || patternMap.isEmpty()) {
            throw new IllegalStateException("vendored Extensions is missing patternProperties");
        }
        Object additional = VENDORED_EXTENSIONS.get("additionalProperties");
        if (!Boolean.FALSE.equals(additional)) {
            throw new IllegalStateException("vendored Extensions must set additionalProperties to false");
        }
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("patternProperties", A2UiMaps.deepCopy(patternMap));
        return schema;
    }

    private static Map<String, Object> vendoredDef(String name) {
        try (InputStream inputStream = A2UiCatalogRefSchemas.class.getResourceAsStream(
                "/META-INF/a2ui/v1/common_types.json")) {
            if (inputStream == null) {
                throw new IllegalStateException("A2UI common types resource not found");
            }
            Map<String, Object> document = new ObjectMapper().readValue(inputStream, new TypeReference<>() {});
            Object defsNode = document.get("$defs");
            if (!(defsNode instanceof Map<?, ?> defs) || !(defs.get(name) instanceof Map<?, ?> def)) {
                throw new IllegalStateException("A2UI common types are missing $defs." + name);
            }
            return A2UiMaps.copyOf(def);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to load A2UI common types", ex);
        }
    }

    public static Map<String, Object> actionSchema() {
        Map<String, Object> eventObj = new LinkedHashMap<>();
        eventObj.put("type", "object");
        eventObj.put("required", List.of("name"));
        eventObj.put("additionalProperties", false);
        eventObj.put("properties", Map.of(
                "name", Map.of("type", "string"),
                "context", Map.of("type", "object", "additionalProperties", true)));

        Map<String, Object> eventAction = new LinkedHashMap<>();
        eventAction.put("type", "object");
        eventAction.put("required", List.of("event"));
        eventAction.put("additionalProperties", false);
        eventAction.put("properties", Map.of("event", eventObj));

        Map<String, Object> functionCallAction = new LinkedHashMap<>();
        functionCallAction.put("type", "object");
        functionCallAction.put("required", List.of("functionCall"));
        functionCallAction.put("additionalProperties", false);
        functionCallAction.put("properties", Map.of(
                "functionCall", Map.of("type", "object", "additionalProperties", true)));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("oneOf", List.of(eventAction, functionCallAction));
        return schema;
    }

    /**
     * Last path segment of a catalog {@code $ref}, so {@code DynamicStringList} does not
     * match as {@code DynamicString}.
     */
    private static String defName(String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        int defs = ref.lastIndexOf("#/$defs/");
        if (defs >= 0) {
            String name = ref.substring(defs + "#/$defs/".length());
            return name.isBlank() ? null : name;
        }
        int slash = ref.lastIndexOf('/');
        String name = slash >= 0 ? ref.substring(slash + 1) : ref;
        return name.isBlank() ? null : name;
    }
}
