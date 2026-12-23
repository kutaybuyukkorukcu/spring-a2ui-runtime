package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEvent;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;

@SpringBootTest(classes = A2UiTestConfiguration.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class A2UiStreamRendererCapabilitiesIngressTest {

    private static final String UNKNOWN_CATALOG = "https://example.com/unknown-catalog";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private A2UiSurfaceRuntime surfaceRuntime;

    @BeforeEach
    void stubSuccessfulStream() {
        A2UiMessage createSurface = new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1);
        A2UiMessage updateComponents = new A2UiMessage.UpdateComponents(
                "main",
                List.of(new A2UiMessage.ComponentDefinition("root", "Text", Map.of("text", "Hello"))));
        when(surfaceRuntime.stream(any(), anyString(), anyString()))
                .thenReturn(Flux.just(
                        new A2UiRuntimeEvent.Surface(createSurface),
                        new A2UiRuntimeEvent.Surface(updateComponents)));
    }

    @Test
    void v10MetadataCapabilitiesOnlyNegotiatesTheAdvertisedCatalog() {
        String body = """
                {"content":"show a card","metadata":{"a2uiRendererCapabilities":{"1.0":{"supportedCatalogIds":["%s"]}}}}
                """.formatted(A2UiCatalogIds.BASIC_V1);

        String sse = postStream(body);

        assertThat(sse).contains("\"createSurface\"");
        assertThat(sse).contains("[DONE]");
        assertThat(sse).doesNotContain("event:error");
    }

    @Test
    void v10MetadataUnknownCatalogIsNoCompatibleCatalog() {
        String body = """
                {"content":"show a card","metadata":{"a2uiRendererCapabilities":{"1.0":{"supportedCatalogIds":["%s"]}}}}
                """.formatted(UNKNOWN_CATALOG);

        String sse = postStream(body);

        assertThat(sse).contains("event:error");
        assertThat(sse).contains(SurfaceErrorCodes.NO_COMPATIBLE_CATALOG);
        assertThat(sse).contains("event:done");
    }

    @Test
    void legacyClientCapabilitiesOnlyStillNegotiates() {
        String body = """
                {"content":"show a card","a2uiClientCapabilities":{"supportedCatalogIds":["%s"]}}
                """.formatted(A2UiCatalogIds.BASIC_V1);

        String sse = postStream(body);

        assertThat(sse).contains("\"createSurface\"");
        assertThat(sse).doesNotContain("event:error");
    }

    @Test
    void v10MetadataWinsWhenBothCapabilityKeysArePresent() {
        String body = """
                {"content":"show a card","a2uiClientCapabilities":{"supportedCatalogIds":["%s"]},"metadata":{"a2uiRendererCapabilities":{"1.0":{"supportedCatalogIds":["%s"]}}}}
                """.formatted(A2UiCatalogIds.BASIC_V1, UNKNOWN_CATALOG);

        String sse = postStream(body);

        assertThat(sse).contains("event:error");
        assertThat(sse).contains(SurfaceErrorCodes.NO_COMPATIBLE_CATALOG);
    }

    @Test
    void v10MetadataWinsAndSucceedsWhenLegacyCatalogsWouldFail() {
        String body = """
                {"content":"show a card","a2uiClientCapabilities":{"supportedCatalogIds":["%s"]},"metadata":{"a2uiRendererCapabilities":{"1.0":{"supportedCatalogIds":["%s"]}}}}
                """.formatted(UNKNOWN_CATALOG, A2UiCatalogIds.BASIC_V1);

        String sse = postStream(body);

        assertThat(sse).contains("\"createSurface\"");
        assertThat(sse).doesNotContain("event:error");
    }

    @Test
    void metadataThatIsNotAnObjectIsInvalidClientEvent() {
        String sse = postStream("""
                {"content":"show a card","metadata":"nope"}
                """);

        assertThat(sse).contains("event:error");
        assertThat(sse).contains("INVALID_CLIENT_EVENT");
        assertThat(sse).contains("event:done");
    }

    @Test
    void rendererCapabilitiesMissingVersionEntryIsInvalidClientEvent() {
        String sse = postStream("""
                {"content":"show a card","metadata":{"a2uiRendererCapabilities":{"v0.9.1":{"supportedCatalogIds":["%s"]}}}}
                """.formatted(A2UiCatalogIds.BASIC_V1));

        assertThat(sse).contains("event:error");
        assertThat(sse).contains("INVALID_CLIENT_EVENT");
    }

    @Test
    void rendererCapabilitiesThatIsNotAnObjectIsInvalidClientEvent() {
        String sse = postStream("""
                {"content":"show a card","metadata":{"a2uiRendererCapabilities":["%s"]}}
                """.formatted(A2UiCatalogIds.BASIC_V1));

        assertThat(sse).contains("event:error");
        assertThat(sse).contains("INVALID_CLIENT_EVENT");
    }

    private String postStream(String body) {
        try {
            Map<String, Object> payload = MAPPER.readValue(body, MAP_TYPE);
            return webTestClient.post()
                    .uri("/a2ui/surface/stream")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .bodyValue(payload)
                    .exchange()
                    .expectStatus().isOk()
                    .expectBody(String.class)
                    .returnResult()
                    .getResponseBody();
        } catch (Exception ex) {
            throw new IllegalStateException("stream request JSON must parse", ex);
        }
    }
}
