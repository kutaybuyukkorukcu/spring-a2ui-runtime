package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.DeleteWarehouseTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.DefaultChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

class A2UiFactsHopTest {

    @Test
    void factsAppendToExistingInstructions() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "Show stock",
                new A2UiSurfaceRequest.Context("inventory", List.of("Text"), "Keep it short."),
                null);

        A2UiSurfaceRequest enriched = A2UiFactsHop.withInstructions(
                request, "World facts:\nlookupStock: sku=A1 qty=4");

        assertThat(enriched.context().intent()).isEqualTo("inventory");
        assertThat(enriched.context().preferredComponents()).containsExactly("Text");
        assertThat(enriched.context().instructions())
                .isEqualTo("Keep it short.\nWorld facts:\nlookupStock: sku=A1 qty=4");
        assertThat(enriched.content()).isEqualTo("Show stock");
    }

    @Test
    void factsHopKeepsRendererCapabilitiesMetadata() {
        Map<String, Object> metadata = Map.of(
                "a2uiRendererCapabilities",
                Map.of("1.0", Map.of("supportedCatalogIds", List.of("https://example.com/catalog"))));
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "Show stock",
                new A2UiSurfaceRequest.Context("inventory", List.of("Text"), "Keep it short."),
                null,
                metadata);

        A2UiSurfaceRequest enriched = A2UiFactsHop.withInstructions(
                request, "World facts:\nlookupStock: sku=A1 qty=4");

        assertThat(enriched.metadata()).isEqualTo(metadata);
        assertThat(enriched.context().instructions())
                .isEqualTo("Keep it short.\nWorld facts:\nlookupStock: sku=A1 qty=4");
    }

    @Test
    void stripDefaultToolsRemovesBuilderDefaultToolsFromThePrompt() {
        ChatModel chatModel = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new UnsupportedOperationException();
            }
        };
        ChatClient client = ChatClient.builder(chatModel)
                .defaultTools(new DeleteWarehouseTools())
                .build();
        ChatClient.ChatClientRequestSpec prompt = client.prompt();
        DefaultChatClient.DefaultChatClientRequestSpec spec =
                (DefaultChatClient.DefaultChatClientRequestSpec) prompt;

        assertThat(spec.getToolCallbacks())
                .extracting(callback -> callback.getToolDefinition().name())
                .contains("deleteWarehouse");

        A2UiFactsHop.bindAllowListedTools(prompt, Set.of("lookupStock"), null, null);

        assertThat(spec.getToolCallbacks()).isEmpty();
        assertThat(spec.getToolCallbackProviders()).isEmpty();
    }
}
