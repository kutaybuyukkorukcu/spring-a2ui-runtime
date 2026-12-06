package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage.ComponentDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Guardrail: surface envelope SSE bodies stay byte-for-byte stable across dependency upgrades
 * as long as {@link com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiJacksonModule} is unchanged.
 */
class A2UiSseStreamJsonGoldenTest {

    @Test
    void templateStyleSurfaceEnvelopesMatchGoldenSse() throws Exception {
        Map<String, Object> columnProps = new LinkedHashMap<>();
        columnProps.put("children", List.of("title"));
        columnProps.put("justify", "start");
        ComponentDefinition root = new ComponentDefinition("root", "Column", columnProps);
        Map<String, Object> textProps = new LinkedHashMap<>();
        textProps.put("variant", "body");
        textProps.put("text", Map.of("@path", "/title"));
        ComponentDefinition title = new ComponentDefinition("title", "Text", textProps);

        List<A2UiMessage> messages =
                List.of(
                        new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1),
                        new A2UiMessage.UpdateComponents("main", List.of(root, title)),
                        new A2UiMessage.UpdateDataModel("main", "/", Map.of("title", "Weather Update")));

        String actual = A2UiEmittedEnvelopeAssert.assertMessages(messages);
        assertThat(actual).isEqualTo(readGolden("/golden/v1-surface-envelopes.sse"));
    }

    private static String readGolden(String resource) throws IOException {
        try (InputStream stream = A2UiSseStreamJsonGoldenTest.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new AssertionError("Missing golden resource " + resource);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}