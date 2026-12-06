package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.advisor.DeterministicOptionsAdvisor;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.A2UiChatOptionsPolicyApplier;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.A2UiGenerationPolicyProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.A2UiGenerationPolicyService;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.A2UiProviderResolver;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.AnthropicChatOptionsCustomizer;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.GenericChatOptionsCustomizer;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.OpenAiChatOptionsCustomizer;
import com.kutaybuyukkorukcu.a2ui.runtime.surface.A2UiDynamicComponentNormalizer;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiMessageValidator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.DynamicA2UiPromptProvider;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.properties.A2UiWebProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.A2UiDynamicAssemblyService;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mock.env.MockEnvironment;
import reactor.core.Disposable;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ParallelTwoHopTest {

    private static final List<Map<String, Object>> COMPONENTS = List.of(
            Map.of("id", "root", "component", "Column", "children", List.of("title")),
            Map.of("id", "title", "component", "Text", "text", "Hello", "variant", "body"));

    private static final Map<String, Object> DATA = Map.of("heading", "Hello");

    @Test
    void overlappedPlannerMatchesTheDirectExecutorAndKeepsToolContextsApart() throws Exception {
        List<A2UiMessage> direct = render(A2UiComposeExecutor.inline(), false).messages();
        A2UiComposeExecutor pool = new A2UiComposeExecutor(2);
        try {
            HopObservation overlap = render(pool, true);
            assertThat(overlap.messages()).usingRecursiveComparison().isEqualTo(direct);
            assertThat(overlap.primaryContext()).isNotSameAs(overlap.plannerContext());
            assertThat(overlap.primaryContext().get(A2UiDynamicTools.SESSION_CONTEXT_KEY))
                    .isSameAs(overlap.plannerContext().get(A2UiDynamicTools.SESSION_CONTEXT_KEY))
                    .isNotNull();
            assertThat(overlap.plannerThread()).startsWith(A2UiComposeExecutor.THREAD_PREFIX);
            assertThat(overlap.primaryThread()).doesNotStartWith(A2UiComposeExecutor.THREAD_PREFIX);
        } finally {
            pool.close();
        }
        assertThat(pool.liveThreads()).isEmpty();
    }

    @Test
    void primaryFailureCancelsThePlannerBeforeItRenders() {
        HoldingExecutor executor = new HoldingExecutor();
        AtomicInteger plannerCalls = new AtomicInteger();
        SpringAiSurfaceRuntime runtime = failingRuntime(executor, plannerCalls, true);

        StepVerifier.create(runtime.stream(request(), "req-1", A2UiCatalogIds.BASIC_V1))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(SurfaceExecutionException.class);
                    assertThat(error).hasMessage("primary failed");
                })
                .verify(Duration.ofSeconds(5));

        assertThat(executor.heldTask().isCancelled()).isTrue();
        executor.heldTask().run();
        assertThat(plannerCalls.get()).isZero();
    }

    @Test
    void primaryReturnWithoutTheToolCancelsThePlanner() {
        HoldingExecutor executor = new HoldingExecutor();
        AtomicInteger plannerCalls = new AtomicInteger();
        SpringAiSurfaceRuntime runtime = failingRuntime(executor, plannerCalls, false);

        StepVerifier.create(runtime.stream(request(), "req-1", A2UiCatalogIds.BASIC_V1))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(SurfaceExecutionException.class);
                    assertThat(((SurfaceExecutionException) error).getErrorCode())
                            .isEqualTo(SurfaceErrorCodes.TRANSFORM_FAILED);
                })
                .verify(Duration.ofSeconds(5));

        assertThat(executor.heldTask().isCancelled()).isTrue();
        executor.heldTask().run();
        assertThat(plannerCalls.get()).isZero();
    }

    @Test
    void subscriberCancelCancelsTheHeldPlannerWhenLifecycleEventsAreOff() throws Exception {
        assertSubscriberCancel(false);
    }

    @Test
    void subscriberCancelCancelsTheHeldPlannerWhenLifecycleEventsAreOn() throws Exception {
        assertSubscriberCancel(true);
    }

    @Test
    void advisorBeforeDoesNotCrossOptionsAcrossThreads() throws Exception {
        DeterministicOptionsAdvisor advisor = advisor();
        AdvisorChain chain = mock(AdvisorChain.class);
        OpenAiChatOptions leftOptions = OpenAiChatOptions.builder().model("gpt-left").seed(11).build();
        OpenAiChatOptions rightOptions = OpenAiChatOptions.builder().model("gpt-right").seed(22).build();
        CountDownLatch inside = new CountDownLatch(2);
        AtomicReference<Integer> leftSeed = new AtomicReference<>();
        AtomicReference<Integer> rightSeed = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();

        Thread left = new Thread(
                () -> readSeed(advisor, chain, leftOptions, "left", inside, leftSeed, failure), "advisor-left");
        Thread right = new Thread(
                () -> readSeed(advisor, chain, rightOptions, "right", inside, rightSeed, failure), "advisor-right");
        left.start();
        right.start();
        left.join(5_000);
        right.join(5_000);

        assertThat(left.isAlive()).isFalse();
        assertThat(right.isAlive()).isFalse();
        assertThat(failure.get()).isNull();
        assertThat(leftSeed.get()).isEqualTo(11);
        assertThat(rightSeed.get()).isEqualTo(22);
        assertThat(leftOptions.getSeed()).isEqualTo(11);
        assertThat(rightOptions.getSeed()).isEqualTo(22);
    }

    private HopObservation render(Executor executor, boolean overlap) {
        Wired wired = wired(executor);
        CountDownLatch plannerEntered = new CountDownLatch(1);
        CountDownLatch primaryEntered = new CountDownLatch(1);
        AtomicReference<Map<String, Object>> primaryContext = new AtomicReference<>();
        AtomicReference<Map<String, Object>> plannerContext = new AtomicReference<>();
        AtomicReference<String> primaryThread = new AtomicReference<>();
        AtomicReference<String> plannerThread = new AtomicReference<>();
        captureContext(wired.clients().primarySpec(), primaryContext);
        captureContext(wired.clients().plannerSpec(), plannerContext);

        when(wired.clients().primarySpec().call()).thenAnswer(invocation -> {
            primaryThread.set(Thread.currentThread().getName());
            if (overlap) {
                primaryEntered.countDown();
                assertThat(plannerEntered.await(5, TimeUnit.SECONDS)).isTrue();
            }
            wired.tools().generateA2Ui(new ToolContext(primaryContext.get()));
            return wired.clients().callResponse();
        });
        when(wired.clients().plannerSpec().call()).thenAnswer(invocation -> {
            plannerThread.set(Thread.currentThread().getName());
            if (overlap) {
                plannerEntered.countDown();
                assertThat(primaryEntered.await(5, TimeUnit.SECONDS)).isTrue();
            }
            wired.tools().renderA2Ui(
                    "planner-surface", "root", COMPONENTS, DATA, new ToolContext(plannerContext.get()));
            return wired.clients().callResponse();
        });

        List<A2UiRuntimeEvent> events = wired.runtime()
                .stream(request(), "req-1", A2UiCatalogIds.BASIC_V1)
                .collectList()
                .block(Duration.ofSeconds(5));
        assertThat(events).isNotNull();
        List<A2UiMessage> messages = events.stream()
                .map(event -> ((A2UiRuntimeEvent.Surface) event).message())
                .toList();
        return new HopObservation(
                messages, primaryContext.get(), plannerContext.get(), primaryThread.get(), plannerThread.get());
    }

    private SpringAiSurfaceRuntime failingRuntime(
            HoldingExecutor executor, AtomicInteger plannerCalls, boolean primaryThrows) {
        Wired wired = wired(executor);
        when(wired.clients().plannerSpec().call()).thenAnswer(invocation -> {
            plannerCalls.incrementAndGet();
            return wired.clients().callResponse();
        });
        if (primaryThrows) {
            when(wired.clients().primarySpec().call()).thenThrow(new SurfaceExecutionException(
                    "primary failed", SurfaceErrorCodes.TRANSFORM_FAILED, null));
        } else {
            when(wired.clients().primarySpec().call()).thenReturn(wired.clients().callResponse());
        }
        return wired.runtime();
    }

    private void assertSubscriberCancel(boolean lifecycleEvents) throws Exception {
        HoldingExecutor executor = new HoldingExecutor();
        AtomicInteger plannerCalls = new AtomicInteger();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        A2UiWebProperties properties = new A2UiWebProperties();
        properties.getStream().setLifecycleEvents(lifecycleEvents);
        Wired wired = wired(executor, properties);
        when(wired.clients().plannerSpec().call()).thenAnswer(invocation -> {
            plannerCalls.incrementAndGet();
            return wired.clients().callResponse();
        });
        when(wired.clients().primarySpec().call()).thenAnswer(invocation -> {
            entered.countDown();
            try {
                if (!new CountDownLatch(1).await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("the primary hop was not cancelled");
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new SurfaceExecutionException(
                        "cancelled", SurfaceErrorCodes.TRANSFORM_FAILED, ex);
            } finally {
                finished.countDown();
            }
            return wired.clients().callResponse();
        });

        Disposable subscription = wired.runtime()
                .stream(request(), "req-1", A2UiCatalogIds.BASIC_V1)
                .subscribe();
        try {
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            subscription.dispose();
            assertThat(finished.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(executor.heldTask().isCancelled()).isTrue();
            executor.heldTask().run();
            assertThat(plannerCalls.get()).isZero();
        } finally {
            subscription.dispose();
        }
    }

    private static Wired wired(Executor executor) {
        return wired(executor, new A2UiWebProperties());
    }

    private static Wired wired(Executor executor, A2UiWebProperties properties) {
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        ChatClient primary = mock(ChatClient.class);
        ChatClient planner = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec primarySpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.ChatClientRequestSpec plannerSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callResponse = mock(ChatClient.CallResponseSpec.class);
        when(callResponse.content()).thenReturn("ok");

        A2UiProviderResolver resolver = openAiResolver();
        DynamicA2UiPromptProvider prompt = new DynamicA2UiPromptProvider();
        A2UiDynamicTools tools = new A2UiDynamicTools(
                builder,
                List.of(),
                prompt,
                new A2UiDynamicAssemblyService(
                        new A2UiDynamicComponentNormalizer(), new A2UiMessageValidator()),
                A2UiRuntimeMetrics.noop(),
                A2UiCatalogRegistry.shared(),
                resolver);
        when(builder.clone()).thenReturn(builder);
        when(builder.defaultAdvisors(any(Advisor.class))).thenReturn(builder);
        AtomicInteger builds = new AtomicInteger();
        when(builder.build()).thenAnswer(invocation -> builds.getAndIncrement() == 0 ? primary : planner);
        chain(primary, primarySpec);
        chain(planner, plannerSpec);

        SpringAiSurfaceRuntime runtime = new SpringAiSurfaceRuntime(
                builder,
                List.of(),
                new StandardEnvironment(),
                properties,
                new DynamicGenerationAdapter(prompt, tools, resolver, A2UiRuntimeMetrics.noop(), executor));
        return new Wired(
                runtime, tools, new Clients(primary, planner, primarySpec, plannerSpec, callResponse));
    }

    private static void chain(ChatClient client, ChatClient.ChatClientRequestSpec spec) {
        when(client.prompt()).thenReturn(spec);
        when(spec.system(anyString())).thenReturn(spec);
        when(spec.user(anyString())).thenReturn(spec);
        when(spec.toolCallbacks(any(ToolCallback.class))).thenReturn(spec);
        when(spec.toolCallbacks(any(ToolCallback[].class))).thenReturn(spec);
        when(spec.toolContext(any())).thenReturn(spec);
        when(spec.options(any())).thenReturn(spec);
    }

    private static void captureContext(
            ChatClient.ChatClientRequestSpec spec, AtomicReference<Map<String, Object>> context) {
        when(spec.toolContext(any())).thenAnswer(invocation -> {
            Map<String, Object> map = invocation.getArgument(0);
            context.set(map);
            return spec;
        });
    }

    private static void readSeed(
            DeterministicOptionsAdvisor advisor,
            AdvisorChain chain,
            OpenAiChatOptions options,
            String text,
            CountDownLatch inside,
            AtomicReference<Integer> seed,
            AtomicReference<Throwable> failure) {
        try {
            inside.countDown();
            if (!inside.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the other advisor thread did not arrive");
            }
            ChatClientRequest request = ChatClientRequest.builder()
                    .prompt(new Prompt(text, options))
                    .build();
            ChatClientRequest updated = advisor.before(request, chain);
            seed.set(((OpenAiChatOptions) updated.prompt().getOptions()).getSeed());
        } catch (Throwable ex) {
            failure.set(ex);
        }
    }

    private static DeterministicOptionsAdvisor advisor() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.ai.openai.chat.options.model", "gpt-4.1");
        A2UiProviderResolver resolver = new A2UiProviderResolver(environment);
        A2UiChatOptionsPolicyApplier applier = new A2UiChatOptionsPolicyApplier(
                new A2UiGenerationPolicyService(new A2UiGenerationPolicyProperties(), environment),
                resolver,
                List.of(
                        new OpenAiChatOptionsCustomizer(),
                        new AnthropicChatOptionsCustomizer(),
                        new GenericChatOptionsCustomizer()));
        return new DeterministicOptionsAdvisor(applier);
    }

    private static A2UiProviderResolver openAiResolver() {
        return new A2UiProviderResolver(new MockEnvironment()
                .withProperty("spring.ai.openai.chat.options.model", "gpt-4.1"));
    }

    private static A2UiSurfaceRequest request() {
        return new A2UiSurfaceRequest("show a card", null, null);
    }

    private record HopObservation(
            List<A2UiMessage> messages,
            Map<String, Object> primaryContext,
            Map<String, Object> plannerContext,
            String primaryThread,
            String plannerThread) {
    }

    private record Clients(
            ChatClient primary,
            ChatClient planner,
            ChatClient.ChatClientRequestSpec primarySpec,
            ChatClient.ChatClientRequestSpec plannerSpec,
            ChatClient.CallResponseSpec callResponse) {
    }

    private record Wired(SpringAiSurfaceRuntime runtime, A2UiDynamicTools tools, Clients clients) {
    }

    private static final class HoldingExecutor implements Executor {
        private final AtomicReference<Runnable> held = new AtomicReference<>();

        @Override
        public void execute(Runnable command) {
            assertThat(held.compareAndSet(null, command)).isTrue();
        }

        private FutureTask<?> heldTask() {
            return (FutureTask<?>) held.get();
        }
    }
}
