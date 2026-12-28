package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEvent;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionHandler;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiComposeExecutor;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.template.A2UiTemplateCustomizer;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.template.ExampleTextCardTemplate;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import reactor.core.publisher.Flux;

@SpringBootTest(
        classes = A2UiHostJacksonIsolationIntegrationTest.IsolationConfiguration.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@AutoConfigureWebTestClient
class A2UiHostJacksonIsolationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private RequestMappingHandlerAdapter handlerAdapter;

    @MockitoBean
    private A2UiSurfaceRuntime surfaceRuntime;

    @Test
    void streamAndHostEndpointsTolerateUnknownFieldsAndPreserveHostJacksonIsoDates() throws Exception {
        when(surfaceRuntime.stream(any(), anyString(), anyString()))
                .thenReturn(Flux.just(new A2UiRuntimeEvent.RunStarted("run-1", "req-1")));

        org.springframework.test.web.servlet.MvcResult started = mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                        "/a2ui/surface/stream")
                                .contentType(MediaType.APPLICATION_JSON)
                                .accept(MediaType.TEXT_EVENT_STREAM)
                                .content(
                                        """
                                                {"content":"hello","futureClientField":true}
                                                """))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request().asyncStarted())
                .andReturn();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch(started))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());

        mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/host/jackson-probe")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                                {"at":"2026-01-15T12:30:00Z","label":"probe","extra":1}
                                                """))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                                .json("{\"at\":\"2026-01-15T12:30:00Z\",\"label\":\"probe\"}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
    }

    @Test
    void bootJackson3HttpMessageConverterRemainsRegistered() {
        List<HttpMessageConverter<?>> converters = handlerAdapter.getMessageConverters();
        List<String> names =
                converters.stream().map(converter -> converter.getClass().getSimpleName()).toList();
        assertThat(names).contains("JacksonJsonHttpMessageConverter");
        assertThat(names.get(0)).isEqualTo("A2UiWireHttpMessageConverter");
    }

    @Test
    void doneFrameUsesExactEventAndDataLines() throws Exception {
        A2UiMessage create = new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1);
        when(surfaceRuntime.stream(any(), anyString(), anyString()))
                .thenReturn(Flux.just(new A2UiRuntimeEvent.Surface(create)));

        webTestClient
                .post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue("{\"content\":\"x\"}")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body).endsWith("event:done\ndata: [DONE]\n\n"));
    }

    @Configuration
    @EnableAutoConfiguration
    static class IsolationConfiguration {

        @RestController
        static class HostJacksonProbeController {

            private final tools.jackson.databind.json.JsonMapper jsonMapper;

            HostJacksonProbeController(tools.jackson.databind.json.JsonMapper jsonMapper) {
                this.jsonMapper = jsonMapper;
            }

            @JsonIgnoreProperties(ignoreUnknown = true)
            record InstantPayload(Instant at, String label) {}

            @PostMapping("/host/jackson-probe")
            InstantPayload echo(@RequestBody java.util.Map<String, Object> body) {
                return jsonMapper.convertValue(body, InstantPayload.class);
            }
        }

        @Bean
        ChatModel chatModel() {
            ChatModel mockChatModel = Mockito.mock(ChatModel.class);
            ChatResponse chatResponse = Mockito.mock(ChatResponse.class);
            when(mockChatModel.call(Mockito.any(Prompt.class))).thenReturn(chatResponse);
            return mockChatModel;
        }

        @Bean
        ChatClient.Builder chatClientBuilder() {
            ChatClient.Builder builder = Mockito.mock(ChatClient.Builder.class);
            when(builder.clone()).thenReturn(builder);
            when(builder.defaultAdvisors(Mockito.any(Advisor.class))).thenReturn(builder);
            when(builder.build()).thenReturn(Mockito.mock(ChatClient.class));
            return builder;
        }

        @Bean
        A2UiRuntimeMetrics a2UiRuntimeMetrics() {
            return new A2UiRuntimeMetrics(() -> new SimpleMeterRegistry());
        }

        @Bean
        A2UiComposeExecutor a2UiComposeExecutor() {
            return A2UiComposeExecutor.inline();
        }

        @Bean
        List<A2UiActionHandler> actionHandlers() {
            return List.of();
        }

        @Bean
        A2UiTemplateCustomizer exampleTextCardTemplateCustomizer() {
            return builder -> builder.register(ExampleTextCardTemplate.definition());
        }
    }
}