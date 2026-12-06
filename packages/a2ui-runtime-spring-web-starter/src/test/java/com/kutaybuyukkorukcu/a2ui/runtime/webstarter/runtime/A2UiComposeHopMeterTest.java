package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.A2UiProviderResolver;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiMessageValidator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.DynamicA2UiPromptProvider;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.properties.A2UiWebProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiComposeHop;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.A2UiDynamicAssemblyService;
import com.kutaybuyukkorukcu.a2ui.runtime.surface.A2UiDynamicComponentNormalizer;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.DynamicRenderSession;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class A2UiComposeHopMeterTest {

    private SimpleMeterRegistry registry;
    private A2UiRuntimeMetrics metrics;
    private ChatClient.Builder builder;
    private ChatClient.ChatClientRequestSpec requestSpec;
    private ChatClient.CallResponseSpec callResponseSpec;
    private A2UiDynamicTools dynamicTools;
    private SpringAiSurfaceRuntime runtime;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new A2UiRuntimeMetrics(() -> registry);
        builder = mock(ChatClient.Builder.class);
        ChatClient chatClient = mock(ChatClient.class);
        requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        callResponseSpec = mock(ChatClient.CallResponseSpec.class);

        A2UiProviderResolver resolver = new A2UiProviderResolver(new MockEnvironment()
                .withProperty("spring.ai.openai.chat.options.model", "gpt-4.1"));
        DynamicA2UiPromptProvider promptProvider = new DynamicA2UiPromptProvider();
        dynamicTools = new A2UiDynamicTools(
                builder,
                List.of(),
                promptProvider,
                new A2UiDynamicAssemblyService(
                        new A2UiDynamicComponentNormalizer(), new A2UiMessageValidator()),
                metrics,
                A2UiCatalogRegistry.shared(),
                resolver);
        runtime = new SpringAiSurfaceRuntime(
                builder,
                List.of(),
                new StandardEnvironment(),
                new A2UiWebProperties(),
                new DynamicGenerationAdapter(promptProvider, dynamicTools, resolver, metrics));

        when(builder.clone()).thenReturn(builder);
        when(builder.defaultAdvisors(any(org.springframework.ai.chat.client.advisor.api.Advisor.class)))
                .thenReturn(builder);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.toolCallbacks(any(ToolCallback.class))).thenReturn(requestSpec);
        when(requestSpec.toolCallbacks(any(ToolCallback[].class))).thenReturn(requestSpec);
        when(requestSpec.toolContext(any())).thenReturn(requestSpec);
        when(requestSpec.options(any())).thenReturn(requestSpec);
        when(callResponseSpec.content()).thenReturn("ok");
        when(requestSpec.call()).thenReturn(callResponseSpec);
    }

    @Test
    void primaryCallRecordsPrimaryHop() {
        try {
            runtime.stream(new A2UiSurfaceRequest("show a dashboard", null, null), "req-1", A2UiCatalogIds.BASIC_V1)
                    .blockLast();
        } catch (RuntimeException ex) {
            // The stub call returns no surface. The hop timer is recorded around the call anyway.
        }

        assertHopRecorded(A2UiComposeHop.PRIMARY);
    }

    @Test
    void plannerCallRecordsPlannerHop() {
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        when(requestSpec.call()).thenAnswer(invocation -> {
            dynamicTools.renderA2Ui(
                    "planner-surface",
                    "root",
                    List.of(
                            Map.of("id", "root", "component", "Column", "children", List.of("title")),
                            Map.of("id", "title", "component", "Text", "text", "Hello")),
                    null,
                    new ToolContext(toolContextRef.get()));
            return callResponseSpec;
        });

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show a dashboard", null, A2UiRuntimeEventCollector.DISABLED);
        dynamicTools.generateA2Ui(new ToolContext(Map.of(A2UiDynamicTools.SESSION_CONTEXT_KEY, session)));

        assertHopRecorded(A2UiComposeHop.PLANNER);
    }

    private void assertHopRecorded(A2UiComposeHop hop) {
        Timer timer = registry.find("a2ui.dynamic.hop").tag("hop", hop.tag()).timer();
        assertThat(timer).as("a2ui.dynamic.hop hop=%s", hop.tag()).isNotNull();
        assertThat(timer.count()).isEqualTo(1);
    }
}
