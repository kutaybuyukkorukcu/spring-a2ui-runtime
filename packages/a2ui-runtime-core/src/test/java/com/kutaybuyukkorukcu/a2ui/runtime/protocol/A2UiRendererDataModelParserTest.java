package com.kutaybuyukkorukcu.a2ui.runtime.protocol;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class A2UiRendererDataModelParserTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesVersionAndSurfaces() throws Exception {
        A2UiRendererDataModel model = A2UiRendererDataModelParser.parse(mapper.readTree("""
                {"version":"1.0","surfaces":{"main":{"email":"a@example.com"}}}
                """));

        assertThat(model.version()).isEqualTo("1.0");
        assertThat(model.surface("main")).containsEntry("email", "a@example.com");
        assertThat(model.surface("other")).isEmpty();
    }

    @Test
    void rejectsMissingSurfaces() {
        assertThatThrownBy(() -> A2UiRendererDataModelParser.parse(mapper.readTree("""
                {"version":"1.0"}
                """)))
                .isInstanceOf(A2UiEnvelopeException.class)
                .extracting(ex -> ((A2UiEnvelopeException) ex).code())
                .isEqualTo(A2UiErrorCode.INVALID_CLIENT_EVENT.code());
    }

    @Test
    void rejectsWrongVersion() {
        assertThatThrownBy(() -> A2UiRendererDataModelParser.parse(mapper.readTree("""
                {"version":"v0.9.1","surfaces":{}}
                """)))
                .isInstanceOf(A2UiEnvelopeException.class)
                .extracting(ex -> ((A2UiEnvelopeException) ex).code())
                .isEqualTo(A2UiErrorCode.INVALID_CLIENT_EVENT.code());
    }

    @Test
    void rejectsUnknownKey() {
        assertThatThrownBy(() -> A2UiRendererDataModelParser.parse(mapper.readTree("""
                {"version":"1.0","surfaces":{},"extra":true}
                """)))
                .isInstanceOf(A2UiEnvelopeException.class)
                .extracting(ex -> ((A2UiEnvelopeException) ex).code())
                .isEqualTo(A2UiErrorCode.INVALID_CLIENT_EVENT.code());
    }

    @Test
    void parsesIntegralValuesLargerThanLong() throws Exception {
        A2UiRendererDataModel model = A2UiRendererDataModelParser.parse(mapper.readTree("""
                {"version":"1.0","surfaces":{"main":{"n":12345678901234567890}}}
                """));

        assertThat(model.surface("main").get("n")).isEqualTo(new java.math.BigInteger("12345678901234567890"));
    }

    @Test
    void parsesNullFieldValuesInASurfaceModel() throws Exception {
        A2UiRendererDataModel model = A2UiRendererDataModelParser.parse(mapper.readTree("""
                {"version":"1.0","surfaces":{"main":{"email":null,"qty":2}}}
                """));

        assertThat(model.surface("main")).containsEntry("email", null);
        assertThat(model.surface("main")).containsEntry("qty", 2L);
    }

    @Test
    void rejectsNonObjectSurface() {
        assertThatThrownBy(() -> A2UiRendererDataModelParser.parse(mapper.readTree("""
                {"version":"1.0","surfaces":{"main":"nope"}}
                """)))
                .isInstanceOf(A2UiEnvelopeException.class)
                .extracting(ex -> ((A2UiEnvelopeException) ex).code())
                .isEqualTo(A2UiErrorCode.INVALID_CLIENT_EVENT.code());
    }
}
