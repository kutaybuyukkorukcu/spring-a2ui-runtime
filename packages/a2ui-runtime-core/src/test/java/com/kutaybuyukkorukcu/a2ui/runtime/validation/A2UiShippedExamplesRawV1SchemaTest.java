package com.kutaybuyukkorukcu.a2ui.runtime.validation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Build-enforced guardrail: shipped example JSON must already match the pinned v1.0
 * schemas before the dynamic normalizer rewrites legacy shapes.
 */
class A2UiShippedExamplesRawV1SchemaTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final List<String> MESSAGE_FIXTURES = List.of(
            "META-INF/a2ui/fixtures/login-form.json",
            "META-INF/a2ui/fixtures/scaffold-simple-text.json");

    @Test
    void metaInfMessageFixturesValidateAsRawEnvelopes() throws Exception {
        for (String path : MESSAGE_FIXTURES) {
            JsonNode root = readClasspathJson(path);
            JsonNode messages = root.path("messages");
            assertThat(messages.isArray()).as("%s messages", path).isTrue();
            int index = 0;
            for (JsonNode message : messages) {
                assertRawEnvelopeValid(message, path + " messages[" + index + "]");
                index++;
            }
        }
    }

    @Test
    void contactFormExampleTestFixtureValidatesAsRawEnvelopes() throws Exception {
        JsonNode suite = readClasspathJson("META-INF/a2ui/fixtures/contact_form_example_test.json");
        for (JsonNode test : suite.path("tests")) {
            if (!test.path("valid").asBoolean()) {
                continue;
            }
            String description = test.path("description").asText();
            assertRawEnvelopeValid(test.get("data"), "contact_form_example_test: " + description);
        }
    }

    private static void assertRawEnvelopeValid(JsonNode envelope, String where) {
        Set<ValidationMessage> errors = A2UiPinnedV1EnvelopeSchema.validateEnvelope(envelope);
        assertThat(errors).as("raw v1.0 schema (%s):%n%s", where, envelope).isEmpty();
    }

    private static JsonNode readClasspathJson(String classpathLocation) throws IOException {
        try (InputStream in = resource(classpathLocation)) {
            return MAPPER.readTree(in);
        }
    }

    private static InputStream resource(String classpathLocation) throws IOException {
        InputStream in = A2UiShippedExamplesRawV1SchemaTest.class.getClassLoader().getResourceAsStream(classpathLocation);
        if (in == null) {
            throw new IOException("missing " + classpathLocation);
        }
        return in;
    }
}