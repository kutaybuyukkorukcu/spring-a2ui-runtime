package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.A2UiPromptContext;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.properties.A2UiWebProperties;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.env.StandardEnvironment;
import reactor.core.Disposable;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LiveComposeEventsTest {

    @Test
    void progressIsVisibleWhileGenerationIsBlockedAndSurfacesFollow() {
        A2UiWebProperties properties = new A2UiWebProperties();
        properties.getStream().setLifecycleEvents(true);
        GatedAdapter adapter = new GatedAdapter();
        SpringAiSurfaceRuntime runtime = runtime(properties, adapter);

        StepVerifier.create(runtime.stream(request(), "req-1", A2UiCatalogIds.BASIC_V1))
                .assertNext(event -> {
                    assertThat(event).isInstanceOf(A2UiRuntimeEvent.ToolProgress.class);
                    A2UiRuntimeEvent.ToolProgress progress = (A2UiRuntimeEvent.ToolProgress) event;
                    assertThat(progress.toolName()).isEqualTo("generateA2Ui");
                    assertThat(progress.phase()).isEqualTo(A2UiRuntimeEvent.ToolProgress.PHASE_START);
                })
                .then(adapter.release::countDown)
                .assertNext(event -> {
                    assertThat(event).isInstanceOf(A2UiRuntimeEvent.ToolProgress.class);
                    assertThat(((A2UiRuntimeEvent.ToolProgress) event).phase())
                            .isEqualTo(A2UiRuntimeEvent.ToolProgress.PHASE_END);
                })
                .assertNext(event -> assertThat(event).isInstanceOf(A2UiRuntimeEvent.Surface.class))
                .expectComplete()
                .verify(Duration.ofSeconds(5));
    }

    @Test
    void progressAlreadySentStaysWhenGenerationFails() {
        A2UiWebProperties properties = new A2UiWebProperties();
        properties.getStream().setLifecycleEvents(true);
        SpringAiSurfaceRuntime runtime = runtime(properties, new FailingAdapter());

        StepVerifier.create(runtime.stream(request(), "req-1", A2UiCatalogIds.BASIC_V1))
                .assertNext(event -> assertThat(event).isInstanceOf(A2UiRuntimeEvent.ToolProgress.class))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(SurfaceExecutionException.class);
                    assertThat(error).hasMessage("primary failed");
                })
                .verify(Duration.ofSeconds(5));
    }

    @Test
    void lifecycleOffStillFailsWithNoPriorEvent() {
        SpringAiSurfaceRuntime runtime = runtime(new A2UiWebProperties(), new FailingAdapter());

        StepVerifier.create(runtime.stream(request(), "req-1", A2UiCatalogIds.BASIC_V1))
                .expectError(SurfaceExecutionException.class)
                .verify(Duration.ofSeconds(5));
    }

    @Test
    void subscriberCancelInterruptsTheWorkerAndRunsTheHook() throws Exception {
        assertSubscriberCancel(false);
        assertSubscriberCancel(true);
    }

    @Test
    void liveDeliveryDoesNotLeaveEventsForDrain() {
        A2UiRuntimeEventCollector collector = new A2UiRuntimeEventCollector("req-1", true);
        List<A2UiRuntimeEvent> seen = new ArrayList<>();
        collector.sendLive(seen::add);
        collector.toolStart("renderA2Ui");
        collector.assistantText("hello");
        assertThat(seen).hasSize(2);
        assertThat(collector.drain()).isEmpty();
    }

    @Test
    void cancelBeforeTheHookStillRunsIt() {
        A2UiRuntimeEventCollector collector = new A2UiRuntimeEventCollector("req-1", false);
        collector.cancel();
        AtomicBoolean ran = new AtomicBoolean();
        collector.onCancel(() -> ran.set(true));
        assertThat(ran).isTrue();
    }

    @Test
    void disabledSingletonDropsHooksAndEvents() {
        AtomicBoolean ran = new AtomicBoolean();
        A2UiRuntimeEventCollector.DISABLED.onCancel(() -> ran.set(true));
        A2UiRuntimeEventCollector.DISABLED.cancel();
        A2UiRuntimeEventCollector.DISABLED.sendLive(event -> ran.set(true));
        A2UiRuntimeEventCollector.DISABLED.toolStart("generateA2Ui");
        assertThat(ran).isFalse();
        assertThat(A2UiRuntimeEventCollector.DISABLED.drain()).isEmpty();
    }

    private static void assertSubscriberCancel(boolean lifecycleEvents) throws Exception {
        A2UiWebProperties properties = new A2UiWebProperties();
        properties.getStream().setLifecycleEvents(lifecycleEvents);
        GatedAdapter adapter = new GatedAdapter();
        SpringAiSurfaceRuntime runtime = runtime(properties, adapter);
        Disposable subscription = runtime.stream(request(), "req-1", A2UiCatalogIds.BASIC_V1)
                .subscribe(event -> { }, error -> { });
        try {
            assertThat(adapter.entered.await(5, TimeUnit.SECONDS)).isTrue();
            subscription.dispose();
            assertThat(adapter.finished.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(adapter.cancelled.get()).isTrue();
            assertThat(adapter.interrupted.get()).isTrue();
        } finally {
            subscription.dispose();
        }
    }

    private static SpringAiSurfaceRuntime runtime(A2UiWebProperties properties, GenerationModeAdapter adapter) {
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.clone()).thenReturn(builder);
        when(builder.build()).thenReturn(mock(ChatClient.class));
        return new SpringAiSurfaceRuntime(
                builder, List.of(), new StandardEnvironment(), properties, adapter);
    }

    private static A2UiSurfaceRequest request() {
        return new A2UiSurfaceRequest("show a card", null, null);
    }

    private static final class GatedAdapter implements GenerationModeAdapter {
        private final CountDownLatch release = new CountDownLatch(1);
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch finished = new CountDownLatch(1);
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final AtomicBoolean interrupted = new AtomicBoolean();

        @Override
        public GeneratedSurface generate(
                ChatClient chatClient,
                A2UiPromptContext promptContext,
                A2UiRuntimeEventCollector collector) {
            collector.onCancel(() -> cancelled.set(true));
            collector.toolStart("generateA2Ui");
            entered.countDown();
            try {
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("release timed out");
                    }
                } catch (InterruptedException ex) {
                    interrupted.set(true);
                    Thread.currentThread().interrupt();
                    throw new SurfaceExecutionException(
                            "cancelled", SurfaceErrorCodes.TRANSFORM_FAILED, ex);
                }
                collector.toolEnd("generateA2Ui");
                return GeneratedSurface.pending(
                        List.of(new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1)));
            } finally {
                finished.countDown();
            }
        }

        @Override
        public String missingSurfaceMessage() {
            return "missing";
        }
    }

    private static final class FailingAdapter implements GenerationModeAdapter {
        @Override
        public GeneratedSurface generate(
                ChatClient chatClient,
                A2UiPromptContext promptContext,
                A2UiRuntimeEventCollector collector) {
            collector.toolStart("generateA2Ui");
            throw new SurfaceExecutionException(
                    "primary failed", SurfaceErrorCodes.TRANSFORM_FAILED, null);
        }

        @Override
        public String missingSurfaceMessage() {
            return "missing";
        }
    }
}
