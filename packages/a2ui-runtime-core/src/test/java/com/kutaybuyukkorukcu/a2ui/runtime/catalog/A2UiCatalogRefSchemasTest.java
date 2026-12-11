package com.kutaybuyukkorukcu.a2ui.runtime.catalog;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class A2UiCatalogRefSchemasTest {

    @Test
    void shouldInlineDynamicStringListAsArrayOrPathNotPlainString() {
        Map<String, Object> schema = A2UiCatalogRefSchemas.inline(
                "https://a2ui.org/specification/v0_9/common_types.json#/$defs/DynamicStringList");

        assertThat(schema).containsKey("oneOf");
        assertThat(schema.get("oneOf").toString()).contains("array");
        assertThat(schema).doesNotContainKey("type");
        assertThat(schema.toString()).contains("@path");
    }

    @Test
    void shouldInlineDynamicStringAsStringOrPath() {
        Map<String, Object> schema = A2UiCatalogRefSchemas.inline(
                "https://a2ui.org/specification/v0_9/common_types.json#/$defs/DynamicString");

        assertThat(schema).containsKey("oneOf");
        assertThat(schema.toString()).contains("type=string");
        assertThat(schema.toString()).contains("@path");
    }

    @Test
    void shouldInlineEachKnownDefsFragment() {
        assertConstrained("#/$defs/DynamicNumber");
        assertConstrained("#/$defs/DynamicBoolean");
        assertConstrained("#/$defs/DynamicValue");
        assertConstrained("#/$defs/DataBinding");
        assertConstrained("#/$defs/ChildList");
        assertConstrained("#/$defs/Action");
        assertThat(A2UiCatalogRefSchemas.inline("#/$defs/ComponentId")).containsEntry("type", "string");
        assertThat(A2UiCatalogRefSchemas.inline("#/$defs/Checkable")).containsEntry("type", "object");
        assertThat(A2UiCatalogRefSchemas.inline("#/$defs/Child")).containsEntry("type", "string");
        assertThat(A2UiCatalogRefSchemas.inline("#/$defs/Weight")).containsEntry("type", "number");
        assertThat(A2UiCatalogRefSchemas.inline("#/$defs/UnknownFragment")).isNull();
    }

    @Test
    void everyVendoredDefInlinesToAConstrainedSchema() throws Exception {
        assertConstrained("#/$defs/Weight");
        assertConstrained("common_types.json#/$defs/Child");
        for (String name : defNames("/META-INF/a2ui/v1/common_types.json")) {
            assertConstrained("common_types.json#/$defs/" + name);
        }
        for (String name : defNames("/META-INF/a2ui/v1/catalog.json")) {
            assertConstrained("#/$defs/" + name);
        }
    }

    private static final Set<String> CONSTRAINTS = Set.of(
            "type", "oneOf", "anyOf", "allOf", "const", "enum", "properties",
            "patternProperties", "items", "not", "additionalProperties", "required");

    private static void assertConstrained(String ref) {
        Map<String, Object> schema = A2UiCatalogRefSchemas.inline(ref);
        assertThat(schema).as(ref).isNotNull();
        assertThat(schema.keySet()).as(ref).anyMatch(CONSTRAINTS::contains);
    }

    @SuppressWarnings("unchecked")
    private static Iterable<String> defNames(String resource) throws Exception {
        try (InputStream input = A2UiCatalogRefSchemasTest.class.getResourceAsStream(resource)) {
            Map<String, Object> document = new ObjectMapper().readValue(input, new TypeReference<>() {});
            Object defs = document.get("$defs");
            assertThat(defs).isInstanceOf(Map.class);
            return ((Map<String, Object>) defs).keySet();
        }
    }
}
