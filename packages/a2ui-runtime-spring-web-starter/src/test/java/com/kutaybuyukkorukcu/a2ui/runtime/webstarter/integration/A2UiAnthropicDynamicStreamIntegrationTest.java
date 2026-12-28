package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionHandler;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Dynamic compose against a mocked Anthropic Messages API. Each hop registers one tool. The
 * mock replies with that tool, and the stream endpoint emits a validated surface. The request
 * does not set a named {@code tool_choice}.
 */
@SpringBootTest(
        classes = A2UiAnthropicDynamicStreamIntegrationTest.AnthropicHttpConfiguration.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient(timeout = "PT30S")
@TestPropertySource(
        properties = {
            "a2ui.web.runtime.generation-mode=dynamic",
            "spring.ai.anthropic.chat.options.model=claude-sonnet-4-20250514"
        })
class A2UiAnthropicDynamicStreamIntegrationTest {

    private static final AnthropicDynamicComposeFixture ANTHROPIC = AnthropicDynamicComposeFixture.start();

    @Autowired
    private WebTestClient webTestClient;

    @AfterAll
    static void stopServer() {
        ANTHROPIC.close();
    }

    @Test
    void dynamicStreamWithAnthropicProducesASurface() {
        ANTHROPIC.omitData(false);
        ANTHROPIC.clearBodies();

        webTestClient
                .post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(new A2UiSurfaceRequest("show a kpi", null, null))
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .expectBody(String.class)
                .value(
                        body -> {
                            A2UiEmittedEnvelopeAssert.assertSse(body);
                            assertThat(body).contains("\"createSurface\"");
                            assertThat(body).contains("\"updateComponents\"");
                            assertThat(body).contains("\"updateDataModel\"");
                            assertThat(body).contains("KPI");
                            assertThat(body).contains("[DONE]");
                            assertThat(body).doesNotContain("event:error");
                            assertThat(body).doesNotContain("beginRendering");
                        });

        assertThat(ANTHROPIC.bodies()).hasSize(2);
        assertThat(ANTHROPIC.bodies())
                .extracting(AnthropicDynamicComposeFixture::registeredToolName)
                .containsExactlyInAnyOrder("generateA2Ui", "renderA2Ui");
    }

    @Test
    void omittedDataOnAnthropicDeltaStreamKeepsTheSurfaceInBufferedMode() {
        ANTHROPIC.omitData(true);
        ANTHROPIC.clearBodies();

        webTestClient
                .post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(new A2UiSurfaceRequest("show a kpi", null, null))
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .value(
                        body -> {
                            A2UiEmittedEnvelopeAssert.assertSse(body);
                            assertThat(body).contains("\"createSurface\"");
                            assertThat(body).contains("\"updateComponents\"");
                            assertThat(body).contains("KPI");
                            assertThat(body).contains("[DONE]");
                            assertThat(body).doesNotContain("\"updateDataModel\"");
                            assertThat(body).doesNotContain("event:error");
                        });

        assertThat(ANTHROPIC.bodies()).hasSize(2);
    }

    @Configuration
    @EnableAutoConfiguration
    static class AnthropicHttpConfiguration {

        @Bean
        ChatClient.Builder chatClientBuilder() {
            return ANTHROPIC.chatClientBuilder();
        }

        @Bean
        A2UiRuntimeMetrics a2UiRuntimeMetrics() {
            return A2UiRuntimeMetrics.noop();
        }

        @Bean
        List<A2UiActionHandler> actionHandlers() {
            return List.of();
        }
    }
}
