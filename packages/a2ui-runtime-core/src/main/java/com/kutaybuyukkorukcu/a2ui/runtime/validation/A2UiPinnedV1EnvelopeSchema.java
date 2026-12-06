package com.kutaybuyukkorukcu.a2ui.runtime.validation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import com.networknt.schema.regex.JoniRegularExpressionFactory;
import com.networknt.schema.resource.ClasspathSchemaLoader;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;

/**
 * Validates JSON envelopes against the vendored A2UI v1.0 {@code agent_to_renderer.json}
 * at pin {@code 7a776e7a4}, with {@code catalog.json} aliased to the basic catalog
 * (same substitution as the upstream spec runner).
 */
public final class A2UiPinnedV1EnvelopeSchema {

    private static final String CATALOG_ALIAS = "https://a2ui.org/specification/v1_0/catalog.json";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final SchemaValidatorsConfig CONFIG = SchemaValidatorsConfig.builder()
            .regularExpressionFactory(JoniRegularExpressionFactory.getInstance())
            .build();
    private static final JsonSchema SCHEMA = loadSchema();

    private A2UiPinnedV1EnvelopeSchema() {
    }

    /** Validate a full wire envelope ({@code version} + one lifecycle key). */
    public static Set<ValidationMessage> validateEnvelope(JsonNode envelope) {
        return SCHEMA.validate(envelope);
    }

    /**
     * Wrap a raw planner/components array as an {@code updateComponents} envelope for schema
     * checks without running {@link com.kutaybuyukkorukcu.a2ui.runtime.surface.A2UiDynamicComponentNormalizer}.
     */
    public static JsonNode updateComponentsEnvelope(String surfaceId, JsonNode components) {
        ObjectNode envelope = MAPPER.createObjectNode();
        envelope.put("version", "1.0");
        ObjectNode update = envelope.putObject("updateComponents");
        update.put("surfaceId", surfaceId);
        if (components instanceof ArrayNode array) {
            update.set("components", array);
        } else {
            update.set("components", components);
        }
        return envelope;
    }

    private static JsonSchema loadSchema() {
        try {
            ObjectNode catalog = (ObjectNode) MAPPER.readTree(resource("META-INF/a2ui/v1/catalog.json"));
            catalog.put("$id", CATALOG_ALIAS);
            String catalogJson = MAPPER.writeValueAsString(catalog);
            JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012, builder -> builder
                    .schemaMappers(mappers -> mappers.mappings(
                            iri -> iri.startsWith("https://a2ui.org/specification/v1_0/")
                                    && !iri.contains("catalog.json"),
                            iri -> "classpath:META-INF/a2ui/v1/"
                                    + iri.substring("https://a2ui.org/specification/v1_0/".length())))
                    .schemaLoaders(loaders -> loaders
                            .add(new ClasspathSchemaLoader())
                            .schemas(Map.of(CATALOG_ALIAS, catalogJson))));
            return factory.getSchema(MAPPER.readTree(resource("META-INF/a2ui/v1/agent_to_renderer.json")), CONFIG);
        } catch (IOException ex) {
            throw new IllegalStateException("failed to load pinned v1.0 agent_to_renderer schema", ex);
        }
    }

    private static InputStream resource(String path) {
        InputStream in = A2UiPinnedV1EnvelopeSchema.class.getClassLoader().getResourceAsStream(path);
        if (in == null) {
            throw new IllegalStateException("missing resource " + path);
        }
        return in;
    }
}