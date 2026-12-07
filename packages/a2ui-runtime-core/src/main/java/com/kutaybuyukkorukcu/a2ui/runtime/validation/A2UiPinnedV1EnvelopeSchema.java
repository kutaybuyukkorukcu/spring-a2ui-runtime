package com.kutaybuyukkorukcu.a2ui.runtime.validation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Validates JSON envelopes against the vendored A2UI v1.0 {@code agent_to_renderer.json}
 * at pin {@code 7a776e7a4}, with {@code catalog.json} aliased to the basic catalog
 * (same substitution as the upstream spec runner).
 */
public final class A2UiPinnedV1EnvelopeSchema {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Schema SCHEMA = loadSchema();

    private A2UiPinnedV1EnvelopeSchema() {}

    /** Validate a full wire envelope ({@code version} + one lifecycle key). */
    public static List<Error> validateEnvelope(JsonNode envelope) {
        try {
            return A2UiNetworkntSchemas.validate(SCHEMA, envelope);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("failed to validate envelope", ex);
        }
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

    private static Schema loadSchema() {
        try {
            ObjectNode catalog = (ObjectNode) MAPPER.readTree(resource("META-INF/a2ui/v1/catalog.json"));
            catalog.put("$id", A2UiNetworkntSchemas.catalogAlias());
            String catalogJson = MAPPER.writeValueAsString(catalog);
            SchemaRegistry registry = A2UiNetworkntSchemas.draft202012Registry(catalogJson);
            JsonNode root = MAPPER.readTree(resource("META-INF/a2ui/v1/agent_to_renderer.json"));
            return A2UiNetworkntSchemas.pinnedAgentToRendererSchema(registry, root);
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