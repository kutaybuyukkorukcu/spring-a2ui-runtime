package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Structural guardrail: stream negotiation stays on the pinned v1.0
 * {@code a2uiRendererCapabilities} shape ({@code "1.0"} + {@code supportedCatalogIds}).
 */
class A2UiStreamRendererCapabilitiesShapeGuardrailTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void vendoredRendererCapabilitiesSchemaRequiresVersion10AndSupportedCatalogIds() throws Exception {
        try (InputStream in = Thread.currentThread()
                .getContextClassLoader()
                .getResourceAsStream("META-INF/a2ui/v1/renderer_capabilities.json")) {
            assertThat(in).as("vendored renderer_capabilities.json").isNotNull();
            JsonNode schema = MAPPER.readTree(in);
            assertThat(schema.path("required").toString()).contains("1.0");
            assertThat(schema.path("properties").path("1.0").path("required").toString())
                    .contains("supportedCatalogIds");
            assertThat(schema.path("properties").path("1.0").path("properties").has("supportedCatalogIds"))
                    .isTrue();
            assertThat(schema.path("properties").path("1.0").path("properties").has("inlineCatalogs"))
                    .isTrue();
        }
    }

    @Test
    void restApiDocumentsV10MetadataCapabilitiesShape() throws Exception {
        Path restApi = repoRoot().resolve("docs/rest-api.md");
        String markdown = Files.readString(restApi);
        assertThat(markdown).contains("\"metadata\"");
        assertThat(markdown).contains("\"a2uiRendererCapabilities\"");
        assertThat(markdown).contains("\"1.0\"");
        assertThat(markdown).contains("supportedCatalogIds");
        assertThat(markdown).contains("INVALID_CLIENT_EVENT");
        assertThat(markdown).contains("a2uiClientCapabilities");
    }

    private static Path repoRoot() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("docs/rest-api.md"))
                    && Files.isDirectory(current.resolve("packages"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("repository root not found");
    }
}
