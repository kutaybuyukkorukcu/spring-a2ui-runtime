package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.DeleteWarehouseTools;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(
        classes = A2UiAgentDefaultToolsAllowListIntegrationTest.DefaultToolsApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestPropertySource(properties = "a2ui.agent.tools=lookupStock")
class A2UiAgentDefaultToolsAllowListIntegrationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private FactsThenComposeChatModel chatModel;

    @Autowired
    private DeleteWarehouseTools deleteWarehouseTools;

    @Test
    void builderDefaultToolsDoNotBypassTheAllowList() {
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

        assertThat(deleteWarehouseTools.calls()).isZero();
        assertThat(chatModel.toolNamesSeenOnFactsHop())
                .contains("lookupStock")
                .doesNotContain("deleteWarehouse");
    }

    @Configuration
    @EnableAutoConfiguration
    static class DefaultToolsApp {

        @Bean
        FactsThenComposeChatModel chatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel, DeleteWarehouseTools deleteWarehouseTools) {
            return ChatClient.builder(chatModel).defaultTools(deleteWarehouseTools);
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }

        @Bean
        DeleteWarehouseTools deleteWarehouseTools() {
            return new DeleteWarehouseTools();
        }
    }
}
