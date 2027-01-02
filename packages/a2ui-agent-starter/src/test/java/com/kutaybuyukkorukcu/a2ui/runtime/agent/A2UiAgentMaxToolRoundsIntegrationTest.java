package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;

@SpringBootTest(
        classes = A2UiAgentMaxToolRoundsIntegrationTest.MaxRoundsApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestPropertySource(properties = {
        "a2ui.agent.max-tool-rounds=1",
        "a2ui.agent.tools=lookupStock"
})
class A2UiAgentMaxToolRoundsIntegrationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private LookupStockTools lookupStockTools;

    @Test
    void exceedingMaxToolRoundsFailFastWithoutCompose() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(new A2UiSurfaceRequest("Show stock for sku A1", null, null))
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    assertThat(body).contains("event:error");
                    assertThat(body).contains("TRANSFORM_FAILED");
                    assertThat(body).contains("max tool rounds");
                    assertThat(body).doesNotContain("\"createSurface\"");
                    assertThat(body).contains("[DONE]");
                });

        assertThat(lookupStockTools.calls()).isEqualTo(1);
    }

    @Configuration
    @EnableAutoConfiguration
    static class MaxRoundsApp {

        @Bean
        ChatModel chatModel() {
            return new AlwaysCallLookupStockChatModel();
        }

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }

    static final class AlwaysCallLookupStockChatModel implements ChatModel {

        @Override
        public ChatOptions getOptions() {
            return ToolCallingChatOptions.builder().model("scripted-rounds").build();
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.error(new UnsupportedOperationException("streaming is not supported"));
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            List<String> tools = toolNames(prompt);
            if (tools.contains("lookupStock")) {
                return toolCallResponse("lookupStock");
            }
            throw new IllegalStateException("Compose ran after the facts hop should have failed: " + tools);
        }

        private static List<String> toolNames(Prompt prompt) {
            if (!(prompt.getOptions() instanceof ToolCallingChatOptions options)
                    || options.getToolCallbacks() == null) {
                return List.of();
            }
            List<String> names = new ArrayList<>();
            for (ToolCallback callback : options.getToolCallbacks()) {
                names.add(callback.getToolDefinition().name());
            }
            return names;
        }

        private static ChatResponse toolCallResponse(String name) {
            AssistantMessage.ToolCall toolCall =
                    new AssistantMessage.ToolCall("scripted-" + name, "function", name, "{}");
            AssistantMessage message = AssistantMessage.builder()
                    .content("")
                    .toolCalls(List.of(toolCall))
                    .build();
            return new ChatResponse(List.of(new Generation(message)));
        }
    }
}
