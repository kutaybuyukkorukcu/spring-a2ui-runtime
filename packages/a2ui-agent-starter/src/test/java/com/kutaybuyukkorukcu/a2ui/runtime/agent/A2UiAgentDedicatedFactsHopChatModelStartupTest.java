package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * A host with two {@code ChatModel} beans can declare
 * {@code a2UiFactsHopChatModel} instead of setting {@code a2ui.agent.chat-model}.
 */
@SpringBootTest(
        classes = A2UiAgentDedicatedFactsHopChatModelStartupTest.DedicatedModelApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestPropertySource(properties = "a2ui.agent.tools=lookupStock")
class A2UiAgentDedicatedFactsHopChatModelStartupTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    @Qualifier("a2UiFactsHopChatModel")
    private FactsThenComposeChatModel factsHopModel;

    @Autowired
    @Qualifier("openAiChatModel")
    private FactsThenComposeChatModel composeModel;

    @Autowired
    private LookupStockTools lookupStockTools;

    @Test
    void dedicatedFactsHopChatModelStartsAndWrapsCompose() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(DedicatedModelApp.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "a2ui.agent.tools=lookupStock",
                        "server.port=0")
                .run()) {
            assertThat(context.isActive()).isTrue();
            assertThat(context.getBean(A2UiSurfaceRuntime.class))
                    .isInstanceOf(A2UiAgentFactsSurfaceRuntime.class);
        }
    }

    @Test
    void unknownChatModelBeanNameFailsStartupAndListsCandidates() {
        assertThatThrownBy(() -> {
                    try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(DedicatedModelApp.class)
                            .web(WebApplicationType.SERVLET)
                            .properties(
                                    "a2ui.agent.tools=lookupStock",
                                    "a2ui.agent.chat-model=missingChatModel",
                                    "server.port=0")
                            .run()) {
                        // Context must not start.
                    }
                })
                .hasStackTraceContaining("missingChatModel")
                .hasStackTraceContaining("openAiChatModel");
    }

    @Test
    void factsHopUsesTheDedicatedChatModel() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(new A2UiSurfaceRequest("Show stock for sku A1", null, null))
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    assertThat(body).contains("\"createSurface\"");
                    assertThat(body).contains("[DONE]");
                    assertThat(body).doesNotContain("event:error");
                });

        assertThat(lookupStockTools.calls()).isEqualTo(1);
        assertThat(factsHopModel.toolNamesSeenOnFactsHop()).contains("lookupStock");
        assertThat(composeModel.toolNamesSeenOnFactsHop()).isEmpty();
    }

    @Configuration
    @EnableAutoConfiguration
    static class DedicatedModelApp {

        @Bean
        FactsThenComposeChatModel openAiChatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        FactsThenComposeChatModel a2UiFactsHopChatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        ChatClient.Builder chatClientBuilder(@Qualifier("openAiChatModel") ChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }
}
