package com.kutaybuyukkorukcu.a2ui.runtime.catalog;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves catalog {@code $ref}s from vendored {@code $defs} (common types and the basic catalog).
 * A resolved ref is always a constrained schema. Callers must not delete an unresolved {@code $ref}
 * and leave {@code {}}.
 */
public final class A2UiCatalogRefSchemas {

    private static final Set<String> CONSTRAINT_KEYS = Set.of(
            "type", "oneOf", "anyOf", "allOf", "const", "enum", "properties",
            "patternProperties", "items", "prefixItems", "not", "additionalProperties", "required", "$ref");

    /**
     * Draft 2020-12 keywords the prop validator (draft 7) and tool schemas do not apply.
     * Dropping them keeps a resolved ref from depending on a keyword that would be ignored
     * or rejected, which is a different failure from collapsing the ref to {@code {}}.
     */
    private static final Set<String> DROPPED_KEYWORDS = Set.of(
            "unevaluatedProperties", "unevaluatedItems", "$schema", "$id", "$comment",
            "$anchor", "$dynamicRef", "$dynamicAnchor", "returnType", "allowedParents");

    private static final Map<String, Map<String, Object>> DEFS = loadDefs();

    private A2UiCatalogRefSchemas() {
    }

    /**
     * Inline {@code ref} from vendored {@code $defs}. Returns null when the name is not a known def.
     * Throws when a known def expands to a schema with no constraint.
     */
    public static Map<String, Object> inline(String ref) {
        String name = defName(ref);
        if (name == null || !DEFS.containsKey(name)) {
            return null;
        }
        Map<String, Object> resolved = resolve(ref, new HashSet<>());
        if (!isConstrained(resolved)) {
            throw new IllegalStateException("catalog $ref collapsed to an empty schema: " + ref);
        }
        return resolved;
    }

    public static boolean isConstrained(Map<String, Object> schema) {
        if (schema == null || schema.isEmpty()) {
            return false;
        }
        for (String key : CONSTRAINT_KEYS) {
            if (schema.containsKey(key)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Walk {@code schema} and inline every nested {@code $ref}. An unresolved ref throws
     * instead of being stripped to {@code {}}.
     */
    public static Map<String, Object> expand(Map<String, Object> schema) {
        if (schema == null) {
            throw new IllegalStateException("catalog schema collapsed to an empty schema");
        }
        return expandNode(schema, new HashSet<>());
    }

    private static Map<String, Object> resolve(String ref, Set<String> stack) {
        String name = defName(ref);
        if (name == null) {
            return null;
        }
        if ("anyFunction".equals(name) || "anyComponent".equals(name)) {
            return catalogUnion(name);
        }
        if (ref.contains("#/functions/") || ref.contains("#/components/")) {
            return catalogUnion(ref.contains("#/functions/") ? "anyFunction" : "anyComponent");
        }
        Map<String, Object> def = DEFS.get(name);
        if (def == null) {
            return null;
        }
        if (!stack.add(name)) {
            return cycleSchema(def);
        }
        try {
            return expandNode(A2UiMaps.deepCopy(def), stack);
        } finally {
            stack.remove(name);
        }
    }

    private static Map<String, Object> expandNode(Map<String, Object> schema, Set<String> stack) {
        Object ref = schema.get("$ref");
        if (ref instanceof String refString) {
            Map<String, Object> inlined = resolve(refString, stack);
            if (!isConstrained(inlined)) {
                throw new IllegalStateException("catalog $ref collapsed to an empty schema: " + refString);
            }
            Map<String, Object> merged = new LinkedHashMap<>(inlined);
            for (Map.Entry<String, Object> entry : schema.entrySet()) {
                if ("$ref".equals(entry.getKey()) || DROPPED_KEYWORDS.contains(entry.getKey())) {
                    continue;
                }
                merged.put(entry.getKey(), expandValue(entry.getValue(), stack));
            }
            return merged;
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : schema.entrySet()) {
            if (DROPPED_KEYWORDS.contains(entry.getKey())) {
                continue;
            }
            copy.put(entry.getKey(), expandValue(entry.getValue(), stack));
        }
        return copy;
    }

    private static Object expandValue(Object value, Set<String> stack) {
        if (value instanceof Map<?, ?> map) {
            return expandNode(A2UiMaps.copyOf(map), stack);
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new java.util.ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(expandValue(item, stack));
            }
            return copy;
        }
        return value;
    }

    /**
     * {@code anyFunction} and {@code anyComponent} point at the catalog document's function and
     * component maps, not at a self-contained {@code $defs} entry. A bounded object keeps the ref
     * from collapsing. The function arm does not also match {@code @index}, so it can sit in
     * {@code oneOf} beside {@code IndexSystemFunction}.
     */
    private static Map<String, Object> catalogUnion(String name) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", true);
        if ("anyFunction".equals(name)) {
            Map<String, Object> call = new LinkedHashMap<>();
            call.put("type", "string");
            call.put("not", Map.of("const", "@index"));
            schema.put("properties", Map.of("@call", call));
            schema.put("required", List.of("@call"));
            schema.put("description",
                    "A catalog function call. Argument shape is checked against the named function.");
        } else {
            schema.put("description", "A catalog component.");
        }
        return schema;
    }

    private static Map<String, Object> cycleSchema(Map<String, Object> def) {
        Map<String, Object> cycle = new LinkedHashMap<>();
        Object type = def.get("type");
        cycle.put("type", type instanceof String ? type : "object");
        Object description = def.get("description");
        if (description != null) {
            cycle.put("description", description);
        }
        return cycle;
    }

    private static Map<String, Map<String, Object>> loadDefs() {
        Map<String, Map<String, Object>> defs = new LinkedHashMap<>();
        putDefs(defs, "/META-INF/a2ui/v1/common_types.json");
        putDefs(defs, "/META-INF/a2ui/v1/catalog.json");
        return Map.copyOf(defs);
    }

    private static void putDefs(Map<String, Map<String, Object>> into, String resource) {
        try (InputStream inputStream = A2UiCatalogRefSchemas.class.getResourceAsStream(resource)) {
            if (inputStream == null) {
                throw new IllegalStateException("A2UI schema resource not found: " + resource);
            }
            Map<String, Object> document = new ObjectMapper().readValue(inputStream, new TypeReference<>() {});
            Object defsNode = document.get("$defs");
            if (!(defsNode instanceof Map<?, ?> defs)) {
                throw new IllegalStateException(resource + " is missing $defs");
            }
            for (Map.Entry<?, ?> entry : defs.entrySet()) {
                if (entry.getValue() instanceof Map<?, ?> schema) {
                    into.putIfAbsent(String.valueOf(entry.getKey()), A2UiMaps.deepCopy(schema));
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to load " + resource, ex);
        }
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
