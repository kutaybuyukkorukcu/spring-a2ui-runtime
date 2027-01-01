package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiFactsHop;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiHostToolCatalog;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.properties.A2UiWebProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.A2UiPromptContext;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiComposeExecutor;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEventCollector;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.GeneratedSurface;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.GenerationModeAdapter;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.SpringAiSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.security.A2UiSecurityContextPropagator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Lifecycle compose subscribes after the facts-hop stream() call returns. That
 * later hop must still see the signed-in user. MockMvc can hide the miss because
 * the test thread still holds the principal.
 */
class A2UiAgentSecurityContextLifecycleTest {

    private final A2UiComposeExecutor plannerPool = new A2UiComposeExecutor(1);

    @AfterEach
    void closePool() {
        plannerPool.close();
        SecurityContextHolder.clearContext();
    }

    @Test
    void lifecycleComposeAndPlannerSeeTheSignedInUserThenClear() throws Exception {
        A2UiSecurityContextPropagator propagator = new A2UiSecurityContextPropagator();
        plannerPool.setRequestContextPropagator(propagator);

        A2UiWebProperties properties = new A2UiWebProperties();
        properties.getStream().setLifecycleEvents(true);

        AtomicReference<Authentication> composeSeen = new AtomicReference<>();
        AtomicReference<Authentication> plannerSeen = new AtomicReference<>();
        AtomicReference<String> plannerThread = new AtomicReference<>();

        GenerationModeAdapter adapter = new GenerationModeAdapter() {
            @Override
            public GeneratedSurface generate(
                    ChatClient chatClient,
                    A2UiPromptContext promptContext,
                    A2UiRuntimeEventCollector collector) {
                composeSeen.set(SecurityContextHolder.getContext().getAuthentication());
                CountDownLatch planned = new CountDownLatch(1);
                plannerPool.execute(() -> {
                    plannerSeen.set(SecurityContextHolder.getContext().getAuthentication());
                    plannerThread.set(Thread.currentThread().getName());
                    planned.countDown();
                });
                try {
                    if (!planned.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("planner pool did not run");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
                return new GeneratedSurface(List.of(), true);
            }

            @Override
            public String missingSurfaceMessage() {
                return "none";
            }
        };

        ChatModel chatModel = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new UnsupportedOperationException();
            }
        };
        ChatClient.Builder chatClientBuilder = ChatClient.builder(chatModel);
        A2UiSurfaceRuntime compose = new SpringAiSurfaceRuntime(
                chatClientBuilder, List.of(), null, properties, adapter, propagator);

        try (GenericApplicationContext toolContext = new GenericApplicationContext()) {
            toolContext.refresh();
            A2UiSurfaceRuntime runtime = new A2UiAgentFactsSurfaceRuntime(
                    compose,
                    new A2UiFactsHop(chatClientBuilder, new A2UiHostToolCatalog(toolContext), 3),
                    properties,
                    propagator);

            stream(propagator, runtime, "alice");
            assertThat(composeSeen.get())
                    .as("lifecycle compose after the facts hop must see the signed-in Authentication")
                    .isNotNull();
            assertThat(composeSeen.get().getName()).isEqualTo("alice");
            assertThat(plannerThread.get())
                    .as("planner prompt work must run on the compose pool")
                    .startsWith(A2UiComposeExecutor.THREAD_PREFIX);
            assertThat(plannerSeen.get())
                    .as("lifecycle planner pool after the facts hop must see the signed-in Authentication")
                    .isNotNull();
            assertThat(plannerSeen.get().getName()).isEqualTo("alice");

            composeSeen.set(null);
            plannerSeen.set(null);
            plannerThread.set(null);

            stream(propagator, runtime, null);
            assertThat(composeSeen.get())
                    .as("a later unauthenticated lifecycle stream must not leak the previous principal")
                    .isNull();
            assertThat(plannerSeen.get())
                    .as("compose planner pool must not leak the previous principal on the lifecycle path")
                    .isNull();
        }
    }

    private static void stream(
            A2UiSecurityContextPropagator propagator,
            A2UiSurfaceRuntime runtime,
            String username) throws InterruptedException {
        if (username != null) {
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(username, "n/a", List.of()));
        } else {
            SecurityContextHolder.clearContext();
        }
        CountDownLatch done = new CountDownLatch(1);
        propagator.propagate(runtime.stream(new A2UiSurfaceRequest("Who is signed in?", null, null), "req-1", "cat"))
                .doFinally(signal -> done.countDown())
                .subscribe(event -> {}, error -> done.countDown());
        // SecurityContextHolderFilter clears the request thread after the controller returns.
        SecurityContextHolder.clearContext();
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
    }
}
