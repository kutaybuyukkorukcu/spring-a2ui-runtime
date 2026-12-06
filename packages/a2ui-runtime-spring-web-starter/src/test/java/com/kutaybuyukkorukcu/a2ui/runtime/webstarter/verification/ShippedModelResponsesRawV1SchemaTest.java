package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.verification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiPinnedV1EnvelopeSchema;
import com.networknt.schema.ValidationMessage;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Accepted stored model-response renders must already be v1.0 component shapes before
 * normalization. Legacy-input replay fixtures are listed explicitly and skipped.
 */
class ShippedModelResponsesRawV1SchemaTest {

    /**
     * Fixtures that deliberately embed legacy planner output to exercise retry/replay paths.
     * Only the final accepted render is checked when {@code expect} is {@code accepted}.
     */
    private static final Set<String> LEGACY_PARTIAL_SEQUENCE_FIXTURES = Set.of("retry-then-valid");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void acceptedModelResponsesValidateBeforeNormalization() throws Exception {
        for (ModelResponseFixture fixture : ModelResponseFixtureSupport.loadAll()) {
            if (!"accepted".equals(fixture.expect())) {
                continue;
            }
            List<ModelResponseFixture.RenderPayload> renders = fixture.renderSequence();
            if (LEGACY_PARTIAL_SEQUENCE_FIXTURES.contains(fixture.id())) {
                assertThat(renders).as(fixture.id()).hasSizeGreaterThan(1);
                assertRenderPayload(renders.get(renders.size() - 1), fixture.id() + " (accepted render)");
                continue;
            }
            for (int i = 0; i < renders.size(); i++) {
                assertRenderPayload(renders.get(i), fixture.id() + " render[" + i + "]");
            }
        }
    }

    private static void assertRenderPayload(ModelResponseFixture.RenderPayload payload, String where) throws Exception {
        JsonNode components = MAPPER.valueToTree(payload.components());
        JsonNode envelope = A2UiPinnedV1EnvelopeSchema.updateComponentsEnvelope(payload.surfaceId(), components);
        Set<ValidationMessage> errors = A2UiPinnedV1EnvelopeSchema.validateEnvelope(envelope);
        assertThat(errors).as("raw v1.0 schema (%s):%n%s", where, envelope).isEmpty();
    }
}