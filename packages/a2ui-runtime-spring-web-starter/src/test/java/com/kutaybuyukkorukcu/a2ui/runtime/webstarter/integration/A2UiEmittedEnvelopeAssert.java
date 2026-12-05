package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiJacksonModule;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import com.networknt.schema.regex.JoniRegularExpressionFactory;
import com.networknt.schema.resource.ClasspathSchemaLoader;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Validates envelopes an integration test receives from {@code /a2ui/surface/stream}
 * or {@code POST /a2ui/actions} against the vendored
 * {@code META-INF/a2ui/v1/agent_to_renderer.json}.
 *
 * <p>{@code catalog.json} is aliased to the vendored basic catalog, the same
 * substitution the A2UI v1.0 spec runner makes so the envelope schema can refer
 * to {@code catalog.json}. Runtime SSE events ({@code error}, {@code done},
 * lifecycle) are not envelopes. An action error object is not an envelope.
 *
 * <p>A {@code callRendererFunction} whose {@code catalogId} is not the basic
 * catalog cannot satisfy {@code anyFunction} in that alias. The frame is checked
 * for the keys {@code CallRendererFunctionMessage} requires, and its function
 * body is not matched to the basic catalog.
 */
public final class A2UiEmittedEnvelopeAssert {

    private static final Set<String> ENVELOPE_EVENTS = Set.of(
            "createSurface",
            "updateComponents",
            "updateDataModel",
            "deleteSurface",
            "callRendererFunction",
            "agentFunctionResponse");

    private static final String CATALOG_ALIAS = "https://a2ui.org/specification/v1_0/catalog.json";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final SchemaValidatorsConfig CONFIG = SchemaValidatorsConfig.builder()
            .regularExpressionFactory(JoniRegularExpressionFactory.getInstance())
            .build();

    private A2UiEmittedEnvelopeAssert() {
    }

    /**
     * Serializes composed messages the way the stream does and checks each
     * envelope with {@link #assertSse}.
     */
    public static String assertMessages(List<A2UiMessage> messages) {
        assertThat(messages).as("emitted envelopes").isNotEmpty();
        ObjectMapper mapper = new ObjectMapper().registerModule(new A2UiJacksonModule());
        StringBuilder body = new StringBuilder();
        for (A2UiMessage message : messages) {
            String json = writeJson(mapper, message);
            JsonNode node = readJson(json, message.getClass().getSimpleName());
            String event = null;
            for (String candidate : ENVELOPE_EVENTS) {
                if (node.has(candidate)) {
                    event = candidate;
                    break;
                }
            }
            assertThat(event).as("envelope key in %s", json).isNotNull();
            body.append("event: ").append(event).append('\n');
            body.append("data: ").append(json).append("\n\n");
        }
        String sse = body.toString();
        assertSse(sse);
        return sse;
    }

    public static void assertSse(String body) {
        assertThat(body).isNotNull();
        for (SseFrame frame : parseSse(body)) {
            if (frame.event() == null || !ENVELOPE_EVENTS.contains(frame.event())) {
                continue;
            }
            assertThat(frame.data()).as("SSE event %s data", frame.event()).isNotBlank();
            JsonNode node = readJson(frame.data(), "SSE event " + frame.event());
            assertEnvelope(node, "SSE event " + frame.event());
        }
    }

    static void assertActionBody(String body) {
        assertThat(body).as("POST /a2ui/actions body").isNotBlank();
        JsonNode node = readJson(body, "POST /a2ui/actions body");
        if (node.isArray()) {
            int index = 0;
            for (JsonNode element : node) {
                assertEnvelope(element, "POST /a2ui/actions[" + index + "]");
                index++;
            }
            return;
        }
        if (isRuntimeError(node)) {
            return;
        }
        fail("POST /a2ui/actions body is neither an envelope array nor an error object: %s", node);
    }

    private static void assertEnvelope(JsonNode node, String where) {
        if (isHostCatalogCall(node)) {
            assertHostCatalogCallShape(node, where);
            return;
        }
        Set<ValidationMessage> messages = schema().validate(node);
        assertThat(messages)
                .as("%s is not a valid agent_to_renderer envelope:%n%s", where, node)
                .isEmpty();
    }

    private static boolean isHostCatalogCall(JsonNode node) {
        JsonNode catalogId = node.path("callRendererFunction").path("callFunction").path("catalogId");
        return catalogId.isTextual() && !A2UiCatalogIds.BASIC_V1.equals(catalogId.asText());
    }

    /**
     * Required keys of {@code CallRendererFunctionMessage} when the function
     * belongs to a catalog other than the basic catalog aliased into the schema.
     */
    private static void assertHostCatalogCallShape(JsonNode node, String where) {
        assertThat(fieldNames(node))
                .as("%s keys", where)
                .containsExactlyInAnyOrder("version", "callRendererFunction");
        assertThat(node.path("version").asText()).as("%s version", where).isEqualTo("1.0");
        JsonNode call = node.path("callRendererFunction");
        assertThat(call.isObject()).as("%s callRendererFunction", where).isTrue();
        assertThat(fieldNames(call))
                .as("%s callRendererFunction keys", where)
                .isSubsetOf("surfaceId", "functionCallId", "callFunction");
        assertThat(fieldNames(call)).as("%s callRendererFunction keys", where).contains("functionCallId", "callFunction");
        assertThat(call.path("functionCallId").isTextual()).as("%s functionCallId", where).isTrue();
        if (call.has("surfaceId")) {
            assertThat(call.path("surfaceId").isTextual()).as("%s surfaceId", where).isTrue();
        }
        JsonNode function = call.path("callFunction");
        assertThat(function.isObject()).as("%s callFunction", where).isTrue();
        assertThat(fieldNames(function))
                .as("%s callFunction keys", where)
                .isSubsetOf("@call", "catalogId", "args");
        assertThat(fieldNames(function)).as("%s callFunction keys", where).contains("@call", "catalogId");
        assertThat(function.path("@call").isTextual()).as("%s @call", where).isTrue();
        assertThat(function.path("catalogId").asText()).as("%s catalogId", where).isNotEqualTo(A2UiCatalogIds.BASIC_V1);
        if (function.has("args")) {
            assertThat(function.path("args").isObject()).as("%s args", where).isTrue();
        }
    }

    private static boolean isRuntimeError(JsonNode node) {
        if (!node.isObject() || !node.path("code").isTextual()) {
            return false;
        }
        for (String event : ENVELOPE_EVENTS) {
            if (node.has(event)) {
                return false;
            }
        }
        return true;
    }

    private static String writeJson(ObjectMapper mapper, A2UiMessage message) {
        try {
            return mapper.writeValueAsString(message);
        } catch (JsonProcessingException ex) {
            fail("could not serialize %s: %s", message.getClass().getSimpleName(), ex.getOriginalMessage());
            return "";
        }
    }

    private static JsonNode readJson(String json, String where) {
        try {
            return MAPPER.readTree(json);
        } catch (JsonProcessingException ex) {
            fail("%s is not JSON: %s (%s)", where, json, ex.getOriginalMessage());
            return null;
        }
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static List<SseFrame> parseSse(String body) {
        List<SseFrame> frames = new ArrayList<>();
        String event = null;
        StringBuilder data = new StringBuilder();
        boolean dataSeen = false;
        for (String raw : body.split("\n", -1)) {
            String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            if (line.isEmpty()) {
                if (event != null || dataSeen) {
                    frames.add(new SseFrame(event, data.toString()));
                }
                event = null;
                data = new StringBuilder();
                dataSeen = false;
                continue;
            }
            if (line.startsWith(":")) {
                continue;
            }
            int colon = line.indexOf(':');
            String field = colon < 0 ? line : line.substring(0, colon);
            String value = colon < 0 ? "" : line.substring(colon + 1);
            if (value.startsWith(" ")) {
                value = value.substring(1);
            }
            switch (field) {
                case "event" -> event = value;
                case "data" -> {
                    if (dataSeen) {
                        data.append('\n');
                    }
                    data.append(value);
                    dataSeen = true;
                }
                default -> {
                }
            }
        }
        if (event != null || dataSeen) {
            frames.add(new SseFrame(event, data.toString()));
        }
        return frames;
    }

    private static JsonSchema schema() {
        return SchemaHolder.SCHEMA;
    }

    private record SseFrame(String event, String data) {
    }

    private static final class SchemaHolder {
        private static final JsonSchema SCHEMA = load();

        private static JsonSchema load() {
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
                throw new IllegalStateException("failed to load agent_to_renderer.json", ex);
            }
        }

        private static InputStream resource(String path) {
            InputStream in = A2UiEmittedEnvelopeAssert.class.getClassLoader().getResourceAsStream(path);
            if (in == null) {
                throw new IllegalStateException("missing resource " + path);
            }
            return in;
        }
    }
}
