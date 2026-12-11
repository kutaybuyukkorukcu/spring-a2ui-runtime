package com.kutaybuyukkorukcu.a2ui.runtime.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiNetworkntSchemas;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Official v1.0 fixtures at pin 7a776e7a4 (A2UI v1.0, current/stable per a2ui.org
 * versions.json, as shipped in @a2ui/web_core / @a2ui/react 0.16.1), validated the way
 * the spec runner does:
 * {@code catalog.json} is an alias whose {@code $id} sits beside the protocol schemas.
 */
class A2UiV1ConformanceTest {

    private static final String PIN = "7a776e7a476b61215ec68c6511f3b8f1921d6e24";

    /**
     * json-schema-validator 3.x still does not finish this four-deep {@code FunctionCall} nest
     * ({@code and} → {@code or} → {@code not} → {@code regex}). It was still running after 120
     * seconds on 2026-11-28. The case stays in the vendored file. The three-deep button nest in
     * {@code button_checks.json} still runs.
     */
    private static final Set<String> EVALUATOR_UNBOUNDED =
            Set.of("TextField with complex logic checks (AND/OR/NOT)");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void vendoredBasicCatalogCopiesMatch() throws IOException {
        byte[] protocolCopy = resource("META-INF/a2ui/v1/catalog.json").readAllBytes();
        byte[] promptCopy = resource("META-INF/a2ui/catalogs/basic/catalog.json").readAllBytes();
        assertThat(promptCopy).isEqualTo(protocolCopy);
    }

    @Test
    void pinMatchesVendoredSpecCommit() throws IOException {
        try (InputStream in = resource("META-INF/a2ui/v1/PIN")) {
            String pin = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
            assertThat(pin).isEqualTo(PIN);
        }
    }

    @Test
    void officialCasesMatchTheirSchemas() throws Exception {
        assertCases("a2ui/v1/cases/renderer_messages.json", "renderer_to_agent.json", basicRegistry());
        assertCases("a2ui/v1/cases/function_response.json", "renderer_to_agent.json", basicRegistry());
        assertCases("a2ui/v1/cases/call_agent_function_message.json", "renderer_to_agent.json", testingRegistry());
        assertCases("a2ui/v1/cases/call_function_message.json", "agent_to_renderer.json", testingRegistry());
        assertCases("a2ui/v1/cases/checkable_components.json", "agent_to_renderer.json", basicRegistry());
        assertCases("a2ui/v1/cases/button_checks.json", "agent_to_renderer.json", basicRegistry());
        assertCases("a2ui/v1/cases/initial_state_validation.json", "agent_to_renderer.json", basicRegistry());
    }

    @Test
    void contactFormExampleValidates() throws Exception {
        Schema schema = agentSchema(basicRegistry());
        try (InputStream in = resource("a2ui/v1/cases/contact_form_example.jsonl")) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            int lineNo = 0;
            for (String line : text.split("\n")) {
                lineNo++;
                if (line.isBlank()) {
                    continue;
                }
                List<Error> messages = A2UiNetworkntSchemas.validate(schema, MAPPER.readTree(line));
                assertThat(messages).as("contact_form_example.jsonl line %s", lineNo).isEmpty();
            }
        }
    }

    @Test
    void emittedFunctionEnvelopesValidateAgainstAgentToRenderer() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new A2UiJacksonModule());
        Schema schema = agentSchema(basicRegistry());
        List<A2UiMessage> emitted =
                List.of(
                        new A2UiMessage.CallRendererFunction(
                                "main",
                                "call-1",
                                A2UiCatalogIds.BASIC_V1,
                                "formatDate",
                                Map.of("value", "2026-01-01T00:00:00Z", "format", "yyyy")),
                        A2UiMessage.AgentFunctionResponse.ok("call-1", "ok"),
                        A2UiMessage.AgentFunctionResponse.error("call-2", "UNKNOWN_FUNCTION", "Unknown function"));
        for (A2UiMessage message : emitted) {
            JsonNode node = mapper.readTree(mapper.writeValueAsString(message));
            assertThat(A2UiNetworkntSchemas.validate(schema, node)).as(node.toString()).isEmpty();
        }
    }

    @Test
    void assembledSurfaceValidatesAgainstAgentToRenderer() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new A2UiJacksonModule());
        Schema schema = agentSchema(basicRegistry());
        List<A2UiMessage> surface =
                List.of(
                        new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1),
                        new A2UiMessage.UpdateComponents(
                                "main",
                                List.of(new A2UiMessage.ComponentDefinition(
                                        "root", "Text", Map.of("text", "Hello", "variant", "body")))));
        for (A2UiMessage message : surface) {
            JsonNode node = mapper.readTree(mapper.writeValueAsString(message));
            assertThat(A2UiNetworkntSchemas.validate(schema, node)).as(node.toString()).isEmpty();
        }
    }

    @Test
    void negativeFixturesFailTheV1Schemas() throws Exception {
        Schema renderer = rendererSchema(basicRegistry());
        Schema agent = agentSchema(basicRegistry());

        assertThat(renderer.validate(A2UiNetworkntSchemas.toNetworkntNode(MAPPER.readTree(
                                """
                        {"version":"v0.9.1","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn","timestamp":"2026-01-01T00:00:00Z","context":{}}}
                        """))))
                .isNotEmpty();
        assertThat(renderer.validate(A2UiNetworkntSchemas.toNetworkntNode(MAPPER.readTree(
                                """
                        {"version":"1.0","userAction":{"name":"submit","surfaceId":"main","sourceComponentId":"btn","timestamp":"2026-01-01T00:00:00Z","context":{}}}
                        """))))
                .isNotEmpty();
        assertThat(agent.validate(A2UiNetworkntSchemas.toNetworkntNode(MAPPER.readTree(
                                """
                        {"version":"1.0","surfaceUpdate":{"surfaceId":"main","components":[]}}
                        """))))
                .isNotEmpty();
        assertThat(renderer.validate(A2UiNetworkntSchemas.toNetworkntNode(MAPPER.readTree(
                                """
                        {"version":"1.0","callAgentFunction":{"surfaceId":"main","functionCallId":"c1","callFunction":{"call":"openUrl","args":{"url":"https://example.com"}}}}
                        """))))
                .isNotEmpty();
    }

    private static void assertCases(String resource, String schemaFile, SchemaRegistry registry) throws Exception {
        JsonNode suite = MAPPER.readTree(resource(resource));
        Schema schema = loadSchema(registry, schemaFile);
        for (JsonNode test : suite.get("tests")) {
            String description = test.get("description").asText();
            if (EVALUATOR_UNBOUNDED.contains(description)) {
                continue;
            }
            List<Error> messages;
            try {
                messages = A2UiNetworkntSchemas.validate(schema, test.get("data"));
            } catch (Exception ex) {
                throw new IOException("failed to validate case " + description, ex);
            }
            boolean valid = test.get("valid").asBoolean();
            if (valid) {
                assertThat(messages).as(test.get("description").asText()).isEmpty();
            } else {
                assertThat(messages).as(test.get("description").asText()).isNotEmpty();
            }
        }
    }

    private static SchemaRegistry basicRegistry() throws IOException {
        return registryForCatalog(resource("META-INF/a2ui/v1/catalog.json"));
    }

    private static SchemaRegistry testingRegistry() throws IOException {
        return registryForCatalog(resource("a2ui/v1/cases/testing_catalog.json"));
    }

    private static SchemaRegistry registryForCatalog(InputStream catalogStream) throws IOException {
        ObjectNode catalog = (ObjectNode) MAPPER.readTree(catalogStream);
        catalog.put("$id", A2UiNetworkntSchemas.catalogAlias());
        return A2UiNetworkntSchemas.draft202012Registry(MAPPER.writeValueAsString(catalog));
    }

    private static Schema agentSchema(SchemaRegistry registry) throws Exception {
        return loadSchema(registry, "agent_to_renderer.json");
    }

    private static Schema rendererSchema(SchemaRegistry registry) throws Exception {
        return loadSchema(registry, "renderer_to_agent.json");
    }

    private static Schema loadSchema(SchemaRegistry registry, String file) throws Exception {
        JsonNode root = MAPPER.readTree(resource("META-INF/a2ui/v1/" + file));
        return A2UiNetworkntSchemas.pinnedAgentToRendererSchema(registry, root);
    }

    private static InputStream resource(String path) {
        InputStream in = A2UiV1ConformanceTest.class.getClassLoader().getResourceAsStream(path);
        if (in == null) {
            throw new IllegalStateException("missing resource " + path);
        }
        return in;
    }
}