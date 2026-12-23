package com.kutaybuyukkorukcu.a2ui.runtime.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Resolves every {@code $ref} the way the A2UI v1.0 spec runner does at pin
 * {@code 7a776e7a4} ({@code specification/v1_0/test/run_tests.py}).
 *
 * <p>Catalog documents follow rule 3 ("Restricted {@code $ref} Targets") in the
 * v1.0 protocol doc: a local target names a component, function, or {@code $defs}
 * entry the catalog declares, and an external target is {@code common_types.json}
 * plus one of the allowed schema names. Protocol schemas resolve {@code #}
 * pointers, sibling {@code common_types.json} and {@code catalog.json} (the basic
 * catalog, aliased the way the spec runner aliases it), and the JSON Schema
 * 2020-12 dialect URI.
 *
 * <p>{@code ShowcaseCatalogContribution} adds no component or function schemas.
 * Its catalog id is the vendored basic catalog, so that document is the
 * contribution this test loads.
 */
class A2UiVendoredSchemaRefTest {

    /**
     * {@code common_types.json} names a catalog {@code $ref} may target.
     * Copied from the spec runner's {@code ALLOWED_EXTERNAL_REF_TARGETS}.
     */
    private static final Set<String> ALLOWED_EXTERNAL_REF_TARGETS = Set.of(
            "ComponentId",
            "Child",
            "ChildList",
            "DynamicString",
            "DynamicNumber",
            "DynamicBoolean",
            "DynamicStringList",
            "DynamicValue",
            "AccessibilityAttributes",
            "CheckRule",
            "Checkable",
            "Action",
            "DataBinding",
            "FunctionCall");

    /** Annotation and literal keys. A {@code $ref} inside them is not a reference. */
    private static final Set<String> NON_SCHEMA_KEYS = Set.of(
            "metadata", "examples", "const", "default", "enum", "description");

    private static final String V1 = "META-INF/a2ui/v1/";
    private static final String SHOWCASE_CATALOG = "META-INF/a2ui/catalogs/basic/catalog.json";
    private static final String DIALECT = "https://json-schema.org/draft/2020-12/schema";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void everyVendoredSchemaRefResolves() throws IOException, URISyntaxException {
        Map<String, JsonNode> documents = new TreeMap<>();
        for (String resource : vendoredSchemaResources()) {
            documents.put(resource, read(resource));
        }
        documents.put(SHOWCASE_CATALOG, read(SHOWCASE_CATALOG));

        assertThat(documents).containsKeys(
                V1 + "agent_to_renderer.json",
                V1 + "renderer_to_agent.json",
                V1 + "common_types.json",
                V1 + "catalog.json",
                V1 + "catalog_definition.json",
                V1 + "renderer_data_model.json",
                V1 + "renderer_capabilities.json",
                SHOWCASE_CATALOG);
        assertThat(documents.get(SHOWCASE_CATALOG).path("catalogId").asText())
                .isEqualTo(A2UiCatalogIds.BASIC_V1);

        List<String> problems = new ArrayList<>();
        int refs = 0;
        for (Map.Entry<String, JsonNode> entry : documents.entrySet()) {
            List<String> found = new ArrayList<>();
            if (isCatalog(entry.getValue())) {
                collectCatalogRefs(entry.getValue(), found);
                for (String ref : found) {
                    String problem = catalogRefProblem(ref, entry.getValue(), documents);
                    if (problem != null) {
                        problems.add(entry.getKey() + ": " + problem);
                    }
                }
            } else {
                collectRefs(entry.getValue(), found);
                for (String ref : found) {
                    String problem = protocolRefProblem(ref, entry.getValue(), documents);
                    if (problem != null) {
                        problems.add(entry.getKey() + ": " + problem);
                    }
                }
            }
            if (!(V1 + "renderer_data_model.json").equals(entry.getKey())) {
                assertThat(found).as("refs in %s", entry.getKey()).isNotEmpty();
            }
            refs += found.size();
        }
        assertThat(problems).as("unresolved $ref").isEmpty();
        assertThat(refs).isGreaterThan(100);
    }

    private static boolean isCatalog(JsonNode document) {
        return document.path("catalogId").isTextual() && document.path("components").isObject();
    }

    private static void collectCatalogRefs(JsonNode catalog, List<String> refs) {
        for (String section : List.of("components", "functions", "$defs")) {
            JsonNode definitions = catalog.get(section);
            if (definitions != null && definitions.isObject()) {
                definitions.properties().forEach(entry -> collectRefs(entry.getValue(), refs));
            }
        }
    }

    private static void collectRefs(JsonNode node, List<String> refs) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isObject()) {
            JsonNode ref = node.get("$ref");
            if (ref != null && ref.isTextual()) {
                refs.add(ref.asText());
            }
            JsonNode properties = node.get("properties");
            if (properties != null && properties.isObject()) {
                properties.properties().forEach(entry -> collectRefs(entry.getValue(), refs));
            }
            node.properties().forEach(entry -> {
                if ("properties".equals(entry.getKey()) || NON_SCHEMA_KEYS.contains(entry.getKey())) {
                    return;
                }
                if (entry.getValue().isContainerNode()) {
                    collectRefs(entry.getValue(), refs);
                }
            });
        } else if (node.isArray()) {
            node.forEach(item -> {
                if (item.isContainerNode()) {
                    collectRefs(item, refs);
                }
            });
        }
    }

    private static String catalogRefProblem(String ref, JsonNode catalog, Map<String, JsonNode> documents) {
        if (ref.startsWith("#/components/")) {
            String target = ref.substring("#/components/".length());
            if (!catalog.path("components").has(target)) {
                return "Unknown local $ref target: '" + ref + "'";
            }
            return null;
        }
        if (ref.startsWith("#/functions/")) {
            String target = ref.substring("#/functions/".length());
            if (!catalog.path("functions").has(target)) {
                return "Unknown local $ref target: '" + ref + "'";
            }
            return null;
        }
        if (ref.startsWith("#/$defs/")) {
            String target = ref.substring("#/$defs/".length());
            if ("anyComponent".equals(target) || "anyFunction".equals(target)) {
                return "Disallowed $ref target: '" + ref + "'";
            }
            if (!catalog.path("$defs").has(target)) {
                return "Unknown local $ref target: '" + ref + "'";
            }
            return null;
        }
        if (ref.startsWith("common_types.json#/$defs/")) {
            String target = ref.substring("common_types.json#/$defs/".length());
            if (!ALLOWED_EXTERNAL_REF_TARGETS.contains(target)) {
                return "Disallowed external $ref target: '" + ref + "'";
            }
            if (!pointerExists(documents.get(V1 + "common_types.json"), "#/$defs/" + target)) {
                return "Unresolved $ref target: '" + ref + "'";
            }
            return null;
        }
        return "Disallowed $ref target: '" + ref + "'";
    }

    private static String protocolRefProblem(String ref, JsonNode document, Map<String, JsonNode> documents) {
        if (DIALECT.equals(ref)) {
            return null;
        }
        int hash = ref.indexOf('#');
        String file = hash < 0 ? ref : ref.substring(0, hash);
        String pointer = hash < 0 ? "#" : ref.substring(hash);
        JsonNode target = file.isEmpty() ? document : protocolDocument(file, documents);
        if (target == null) {
            return "Unresolved $ref target: '" + ref + "'";
        }
        if (!pointerExists(target, pointer)) {
            return "Unresolved $ref target: '" + ref + "'";
        }
        return null;
    }

    private static JsonNode protocolDocument(String file, Map<String, JsonNode> documents) {
        JsonNode sibling = documents.get(V1 + file);
        if (sibling != null) {
            return sibling;
        }
        if ("https://a2ui.org/specification/v1_0/catalog_definition.json".equals(file)) {
            return documents.get(V1 + "catalog_definition.json");
        }
        return null;
    }

    private static boolean pointerExists(JsonNode document, String pointer) {
        if (document == null) {
            return false;
        }
        if (pointer.isEmpty() || "#".equals(pointer)) {
            return true;
        }
        if (!pointer.startsWith("#/")) {
            return false;
        }
        return !document.at(pointer.substring(1)).isMissingNode();
    }

    private static List<String> vendoredSchemaResources() throws IOException, URISyntaxException {
        URL sample = A2UiVendoredSchemaRefTest.class.getClassLoader()
                .getResource(V1 + "agent_to_renderer.json");
        if (sample == null || !"file".equals(sample.getProtocol())) {
            throw new IllegalStateException("vendored schemas are not a directory: " + sample);
        }
        Path directory = Path.of(sample.toURI()).getParent();
        try (var files = Files.list(directory)) {
            return files
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .map(path -> V1 + path.getFileName())
                    .sorted()
                    .toList();
        }
    }

    private static JsonNode read(String resource) throws IOException {
        try (InputStream in = A2UiVendoredSchemaRefTest.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + resource);
            }
            return MAPPER.readTree(in);
        }
    }
}
