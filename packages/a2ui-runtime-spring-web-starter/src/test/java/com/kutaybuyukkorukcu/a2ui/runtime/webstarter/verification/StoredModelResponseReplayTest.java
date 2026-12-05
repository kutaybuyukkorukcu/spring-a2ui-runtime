package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.verification;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration.A2UiEmittedEnvelopeAssert;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.verification.ModelResponseFixtureSupport.ReplayOutcome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Replays the PR #32 OpenAI {@code renderA2Ui} corpus through the real compose
 * path. Component trees are the recorded arguments. The catalog id is the v1.0
 * basic catalog. No provider is called.
 */
class StoredModelResponseReplayTest {

    private static List<ModelResponseFixture> fixtures;
    private static A2UiDynamicTools tools;

    @BeforeAll
    static void loadFixtures() throws IOException {
        fixtures = ModelResponseFixtureSupport.loadAll();
        tools = ModelResponseFixtureSupport.offlineTools();
    }

    static Stream<ModelResponseFixture> fixtures() {
        return fixtures.stream();
    }

    @Test
    void shouldLoadOnlyThePortedCases() {
        assertThat(fixtures.stream().map(ModelResponseFixture::id))
                .containsExactly(
                        "empty-components",
                        "flat-adjacency",
                        "host-type-on-basic",
                        "missing-prop",
                        "retry-then-valid",
                        "unknown-component",
                        "with-action");
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    void shouldReplayStoredRenderThroughRealCompose(ModelResponseFixture fixture) {
        assertThat(fixture.catalogId()).isEqualTo(A2UiCatalogIds.BASIC_V1);
        switch (fixture.id()) {
            case "empty-components" -> assertEmptyComponents(fixture);
            case "flat-adjacency" -> assertAccepted(fixture, "Line one", "Line two");
            case "host-type-on-basic" -> assertUnknownType(fixture, "StatusBadge");
            case "missing-prop" -> assertMissingProp(fixture);
            case "retry-then-valid" -> assertRetryThenValid(fixture);
            case "unknown-component" -> assertUnknownType(fixture, "QuxWidget");
            case "with-action" -> assertAccepted(fixture, "submit", "Submit");
            default -> fail("no outcome assertion for %s", fixture.id());
        }
    }

    private static void assertEmptyComponents(ModelResponseFixture fixture) {
        ReplayOutcome outcome = replayFirst(fixture);
        assertThat(outcome.accepted()).isFalse();
        assertThat(outcome.messages()).isEmpty();
        assertThat(outcome.errorCode()).isEqualTo(A2UiErrorCode.TRANSFORM_FAILED.code());
    }

    private static void assertMissingProp(ModelResponseFixture fixture) {
        ReplayOutcome outcome = replayFirst(fixture);
        assertThat(outcome.accepted()).isFalse();
        assertThat(outcome.messages()).isEmpty();
        assertThat(outcome.errorCode()).isEqualTo(A2UiErrorCode.A2UI_VALIDATION_FAILED.code());
        assertThat(outcome.diagnosticCodes()).contains(A2UiErrorCode.MISSING_REQUIRED_PROP.code());
    }

    private static void assertUnknownType(ModelResponseFixture fixture, String typeName) {
        ReplayOutcome outcome = replayFirst(fixture);
        assertThat(outcome.accepted()).isFalse();
        assertThat(outcome.messages()).isEmpty();
        assertThat(outcome.errorCode()).isEqualTo(A2UiErrorCode.A2UI_VALIDATION_FAILED.code());
        assertThat(outcome.diagnosticCodes()).contains(A2UiErrorCode.UNKNOWN_COMPONENT_TYPE.code());
        assertThat(outcome.diagnostics()).anyMatch(diagnostic ->
                diagnostic.details() != null && typeName.equals(String.valueOf(diagnostic.details().get("componentType"))));
    }

    private static void assertAccepted(ModelResponseFixture fixture, String... wireSnippets) {
        ReplayOutcome outcome = replayFirst(fixture);
        assertThat(outcome.accepted()).isTrue();
        assertEmittedSurface(outcome.messages(), wireSnippets);
    }

    private static void assertRetryThenValid(ModelResponseFixture fixture) {
        List<ModelResponseFixture.RenderPayload> sequence = fixture.renderSequence();
        assertThat(sequence).hasSize(2);

        ReplayOutcome first = ModelResponseFixtureSupport.replayRender(tools, sequence.get(0), fixture.catalogId());
        assertThat(first.accepted()).isFalse();
        assertThat(first.messages()).isEmpty();
        assertThat(first.errorCode()).isEqualTo(A2UiErrorCode.A2UI_VALIDATION_FAILED.code());

        ReplayOutcome second = ModelResponseFixtureSupport.replayRender(tools, sequence.get(1), fixture.catalogId());
        assertThat(second.accepted()).isTrue();
        assertEmittedSurface(second.messages(), "Submit");
    }

    private static ReplayOutcome replayFirst(ModelResponseFixture fixture) {
        return ModelResponseFixtureSupport.replayRender(
                tools, fixture.renderSequence().get(0), fixture.catalogId());
    }

    private static void assertEmittedSurface(List<A2UiMessage> messages, String... wireSnippets) {
        assertThat(messages.get(0)).isInstanceOf(A2UiMessage.CreateSurface.class);
        A2UiMessage.CreateSurface created = (A2UiMessage.CreateSurface) messages.get(0);
        assertThat(created.surfaceId()).isEqualTo(ModelResponseFixtureSupport.NEGOTIATED_SURFACE_ID);
        assertThat(created.catalogId()).isEqualTo(A2UiCatalogIds.BASIC_V1);
        assertThat(messages).anyMatch(A2UiMessage.UpdateComponents.class::isInstance);
        String wire = A2UiEmittedEnvelopeAssert.assertMessages(messages);
        for (String snippet : wireSnippets) {
            assertThat(wire).contains(snippet);
        }
    }
}
