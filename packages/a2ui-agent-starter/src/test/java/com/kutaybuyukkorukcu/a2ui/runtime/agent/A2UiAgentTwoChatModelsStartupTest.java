package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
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
import reactor.core.publisher.Flux;

/**
 * A host with two {@code ChatModel} beans and its own {@code ChatClient.Builder}
 * must start. The facts hop uses the model bound to that builder.
 */
@SpringBootTest(
        classes = A2UiAgentTwoChatModelsStartupTest.TwoChatModelsApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestPropertySource(properties = "a2ui.agent.tools=lookupStock")
class A2UiAgentTwoChatModelsStartupTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    @Qualifier("openAiChatModel")
    private FactsThenComposeChatModel openAiChatModel;

    @Autowired
    private LookupStockTools lookupStockTools;

    @Test
    void twoChatModelsWithHostBuilderStartsAndWrapsCompose() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(TwoChatModelsApp.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "a2ui.agent.tools=lookupStock",
                        "server.port=0")
                .run()) {
            assertThat(context.isActive()).isTrue();
            assertThat(context.getBean(A2UiSurfaceRuntime.class))
                    .isInstanceOf(A2UiAgentFactsSurfaceRuntime.class);
            assertThat(context.getBeansOfType(ChatModel.class)).hasSize(2);
        }
    }

    @Test
    void factsHopUsesTheChatModelBoundToTheHostBuilder() {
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
        assertThat(openAiChatModel.toolNamesSeenOnFactsHop()).contains("lookupStock");
    }

    @Configuration
    @EnableAutoConfiguration
    static class TwoChatModelsApp {

        @Bean
        FactsThenComposeChatModel openAiChatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        ChatModel anthropicChatModel() {
            return new UnusedChatModel();
        }

        @Bean
        ChatClient.Builder chatClientBuilder(
                @Qualifier("openAiChatModel") ChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }

    static final class UnusedChatModel implements ChatModel {

        @Override
        public ChatResponse call(Prompt prompt) {
            throw new IllegalStateException("facts hop must use the ChatModel bound to ChatClient.Builder");
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            throw new IllegalStateException("facts hop must use the ChatModel bound to ChatClient.Builder");
        }
    }
}
