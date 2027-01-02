package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Advisors on the host {@code ChatClient.Builder} stay on that builder. The
 * facts hop runs a host advisor only when the host registers it for the hop.
 */
@SpringBootTest(
        classes = A2UiAgentFactsHopAdvisorIsolationTest.AdvisorApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestPropertySource(properties = "a2ui.agent.tools=lookupStock")
class A2UiAgentFactsHopAdvisorIsolationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private CountingAdvisor hostBuilderAdvisor;

    @Autowired
    @Qualifier("a2UiFactsHopAdvisor")
    private CountingAdvisor factsHopAdvisor;

    @Test
    void hostBuilderAdvisorDoesNotRunOnTheFactsHop() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(new A2UiSurfaceRequest("Show stock for sku A1", null, null))
                .exchange()
                .expectStatus().isOk();

        assertThat(hostBuilderAdvisor.factsHopCalls()).isZero();
        assertThat(factsHopAdvisor.factsHopCalls()).isGreaterThan(0);
    }

    @Configuration
    @EnableAutoConfiguration
    static class AdvisorApp {

        @Bean
        FactsThenComposeChatModel chatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        CountingAdvisor hostBuilderAdvisor() {
            return new CountingAdvisor("host-builder");
        }

        @Bean
        @Qualifier("a2UiFactsHopAdvisor")
        CountingAdvisor factsHopAdvisor() {
            return new CountingAdvisor("facts-hop");
        }

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel, CountingAdvisor hostBuilderAdvisor) {
            return ChatClient.builder(chatModel).defaultAdvisors(hostBuilderAdvisor);
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }

    static final class CountingAdvisor implements CallAdvisor {

        private final String name;
        private final AtomicInteger calls = new AtomicInteger();

        CountingAdvisor(String name) {
            this.name = name;
        }

        int factsHopCalls() {
            return calls.get();
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public int getOrder() {
            return 0;
        }

        @Override
        public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
            if (offersLookupStock(request.prompt())) {
                calls.incrementAndGet();
            }
            return chain.nextCall(request);
        }

        private static boolean offersLookupStock(Prompt prompt) {
            if (!(prompt.getOptions() instanceof ToolCallingChatOptions options)
                    || options.getToolCallbacks() == null) {
                return false;
            }
            for (ToolCallback callback : options.getToolCallbacks()) {
                if ("lookupStock".equals(callback.getToolDefinition().name())) {
                    return true;
                }
            }
            return false;
        }
    }
}
