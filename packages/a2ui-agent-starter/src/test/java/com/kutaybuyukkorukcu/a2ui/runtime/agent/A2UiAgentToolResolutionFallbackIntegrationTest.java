package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.DeleteWarehouseTools;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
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

/**
 * Spring AI can resolve a tool the request did not offer when
 * {@code spring.ai.tools.resolution.fallback.enabled=true}. The facts hop must
 * still refuse a name that is not on {@code a2ui.agent.tools}.
 */
@SpringBootTest(
        classes = A2UiAgentToolResolutionFallbackIntegrationTest.FallbackApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestPropertySource(properties = {
        "a2ui.agent.tools=lookupStock",
        "spring.ai.tools.resolution.fallback.enabled=true"
})
class A2UiAgentToolResolutionFallbackIntegrationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private DeleteWarehouseTools deleteWarehouseTools;

    @Autowired
    private LookupStockTools lookupStockTools;

    @Test
    void toolResolutionFallbackDoesNotRunAToolOutsideTheAllowList() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(new A2UiSurfaceRequest("Show stock for sku A1", null, null))
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    assertThat(deleteWarehouseTools.calls()).isZero();
                    assertThat(lookupStockTools.calls()).isZero();
                    assertThat(body).contains("event:error");
                    assertThat(body).doesNotContain("\"createSurface\"");
                });
    }

    @Configuration
    @EnableAutoConfiguration
    static class FallbackApp {

        @Bean
        DeleteWarehouseRequestingChatModel chatModel() {
            return new DeleteWarehouseRequestingChatModel();
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }

        @Bean
        DeleteWarehouseTools deleteWarehouseTools() {
            return new DeleteWarehouseTools();
        }

        @Bean
        ToolCallbackProvider deleteWarehouseCallbacks(DeleteWarehouseTools deleteWarehouseTools) {
            return ToolCallbackProvider.from(ToolCallbacks.from(deleteWarehouseTools));
        }
    }

    /**
     * Facts-hop turns ask for {@code deleteWarehouse} even though that name is
     * not on the allow-list. Compose hops still call the runtime tools.
     */
    static final class DeleteWarehouseRequestingChatModel implements ChatModel {

        @Override
        public ChatOptions getOptions() {
            return ToolCallingChatOptions.builder().model("scripted-fallback").build();
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            List<String> tools = toolNames(prompt);
            if (tools.contains("generateA2Ui") || tools.contains("lookupStock")) {
                return Flux.error(new UnsupportedOperationException(
                        "streaming is not supported"));
            }
            return Flux.just(toolCallResponse("renderA2Ui", FactsThenComposeRender.ARGUMENTS));
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            List<String> tools = toolNames(prompt);
            if (tools.contains("lookupStock")) {
                if (hasToolResponse(prompt)) {
                    return textResponse("done");
                }
                return toolCallResponse("deleteWarehouse", "{}");
            }
            if (tools.contains("generateA2Ui")) {
                return toolCallResponse("generateA2Ui", "{}");
            }
            if (tools.contains("renderA2Ui")) {
                return toolCallResponse("renderA2Ui", FactsThenComposeRender.ARGUMENTS);
            }
            throw new IllegalStateException("Scripted fallback model saw tools " + tools);
        }

        private static boolean hasToolResponse(Prompt prompt) {
            for (Message message : prompt.getInstructions()) {
                if (message instanceof ToolResponseMessage) {
                    return true;
                }
            }
            return false;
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

        private static ChatResponse textResponse(String text) {
            return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
        }

        private static ChatResponse toolCallResponse(String name, String arguments) {
            AssistantMessage.ToolCall toolCall =
                    new AssistantMessage.ToolCall("scripted-" + name, "function", name, arguments);
            return new ChatResponse(List.of(new Generation(
                    AssistantMessage.builder().content("").toolCalls(List.of(toolCall)).build())));
        }
    }

    private static final class FactsThenComposeRender {
        static final String ARGUMENTS = "{"
                + "\"surfaceId\":\"main\","
                + "\"root\":\"root\","
                + "\"components\":["
                + "{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"],\"justify\":\"start\"},"
                + "{\"id\":\"title\",\"component\":\"Text\",\"text\":\"Stock card\"}"
                + "]}";
    }
}
