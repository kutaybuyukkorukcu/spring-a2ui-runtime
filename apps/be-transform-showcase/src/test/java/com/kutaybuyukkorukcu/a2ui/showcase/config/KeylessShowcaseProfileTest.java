package com.kutaybuyukkorukcu.a2ui.showcase.config;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The keyless profile streams one fixed intake surface. It does not call a provider.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@ActiveProfiles("keyless")
class KeylessShowcaseProfileTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void streamsOneFixedSurfaceWithoutAProviderKey() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(Map.of(
                        "content", "Show the keyless surface",
                        "a2uiClientCapabilities",
                        Map.of("supportedCatalogIds", List.of(A2UiCatalogIds.BASIC_V1))))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .expectBody(String.class)
                .value(body -> {
                    assertThat(body).contains("\"createSurface\"");
                    assertThat(body).contains("\"updateComponents\"");
                    assertThat(body).contains("Keyless showcase");
                    assertThat(body).contains("[DONE]");
                    assertThat(body).doesNotContain("event:error");
                });
    }

    @Test
    void streamsWalkthroughIntakeSoTheDemoCanSubmit() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(Map.of(
                        "content", "Show the keyless surface",
                        "a2uiClientCapabilities",
                        Map.of("supportedCatalogIds", List.of(A2UiCatalogIds.BASIC_V1))))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .expectBody(String.class)
                .value(body -> {
                    assertThat(body).contains("Keyless showcase");
                    assertThat(body).contains("submit_change");
                    assertThat(body).contains("Submit for review");
                    assertThat(body).contains("/notes");
                    assertThat(body).contains("/rollback");
                    assertThat(body).contains("/risk");
                    assertThat(body).doesNotContain("event:error");
                });
    }
}
