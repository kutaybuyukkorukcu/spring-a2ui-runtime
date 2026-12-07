package com.kutaybuyukkorukcu.a2ui.runtime.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiPinnedV1EnvelopeSchema;
import com.networknt.schema.SchemaRegistry;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Simulates a Spring Boot 4 host that pulls Spring AI before a2ui-runtime-core: validator 3.x must
 * win on the classpath and core envelope validation must still run.
 */
class HostValidatorResolutionTest {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  @Test
  void resolvesNetworkntValidator3xAndValidatesEnvelope() throws Exception {
    assertThatCode(() -> Class.forName("com.networknt.schema.ValidationMessage"))
            .isInstanceOf(ClassNotFoundException.class);
    assertThatCode(() -> Class.forName("com.networknt.schema.Error")).doesNotThrowAnyException();
    String version = SchemaRegistry.class.getPackage().getImplementationVersion();
    if (version != null) {
      assertThat(version).as("networknt json-schema-validator version").startsWith("3.");
    }

    JsonNode envelope = MAPPER.valueToTree(
            Map.of(
                    "version",
                    "1.0",
                    "createSurface",
                    Map.of("surfaceId", "main", "catalogId", A2UiCatalogIds.BASIC_V1)));

    assertThat(A2UiPinnedV1EnvelopeSchema.validateEnvelope(envelope)).isEmpty();
  }
}