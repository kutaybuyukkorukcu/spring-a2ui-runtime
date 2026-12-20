package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiEnvelopeException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class A2UiActionsPostParserTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void envelopeWithoutMetadataHasNoRendererDataModel() throws Exception {
        A2UiActionsPost post = A2UiActionsPostParser.parse(mapper.readTree("""
                {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn","timestamp":"2026-01-01T00:00:00Z","context":{}}}
                """));

        assertThat(post.envelope().action().name()).isEqualTo("submit");
        assertThat(post.rendererDataModel()).isNull();
    }

    @Test
    void metadataCarriesRendererDataModelBesideTheEnvelope() throws Exception {
        A2UiActionsPost post = A2UiActionsPostParser.parse(mapper.readTree("""
                {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn","timestamp":"2026-01-01T00:00:00Z","context":{}},"metadata":{"a2uiRendererDataModel":{"version":"1.0","surfaces":{"main":{"qty":2}}}}}
                """));

        assertThat(post.envelope().action().name()).isEqualTo("submit");
        assertThat(post.rendererDataModel().surface("main")).containsEntry("qty", 2L);
    }

    @Test
    void metadataWithoutDataModelLeavesRendererDataModelAbsent() throws Exception {
        A2UiActionsPost post = A2UiActionsPostParser.parse(mapper.readTree("""
                {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn","timestamp":"2026-01-01T00:00:00Z","context":{}},"metadata":{"a2uiRendererCapabilities":{}}}
                """));

        assertThat(post.rendererDataModel()).isNull();
    }

    @Test
    void twoEnvelopeKeysBesideVersionStayInvalid() {
        assertThatThrownBy(() -> A2UiActionsPostParser.parse(mapper.readTree("""
                {"version":"1.0","action":{},"error":{}}
                """)))
                .isInstanceOf(A2UiEnvelopeException.class)
                .extracting(ex -> ((A2UiEnvelopeException) ex).code())
                .isEqualTo(A2UiErrorCode.INVALID_CLIENT_EVENT.code());
    }
}
