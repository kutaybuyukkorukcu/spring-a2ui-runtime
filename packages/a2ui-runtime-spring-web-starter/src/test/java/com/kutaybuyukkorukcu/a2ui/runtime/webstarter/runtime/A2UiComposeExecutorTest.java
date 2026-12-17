package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

public class A2UiComposeExecutorTest {

    @Test
    void parallelismFloorsAtOneAndInlineRunsOnTheCaller() {
        try (A2UiComposeExecutor floor = new A2UiComposeExecutor(0);
                A2UiComposeExecutor negative = new A2UiComposeExecutor(-3)) {
            assertThat(floor.parallelism()).isEqualTo(1);
            assertThat(negative.parallelism()).isEqualTo(1);
        }
        A2UiComposeExecutor inline = A2UiComposeExecutor.inline();
        AtomicReference<String> thread = new AtomicReference<>();
        inline.execute(() -> thread.set(Thread.currentThread().getName()));
        assertThat(thread.get()).isEqualTo(Thread.currentThread().getName());
        assertThat(inline.parallelism()).isZero();
        inline.close();
    }

    @Test
    void fullPoolRunsThePlannerOnTheCaller() throws Exception {
        A2UiComposeExecutor executor = new A2UiComposeExecutor(1);
        try {
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            executor.execute(() -> {
                started.countDown();
                try {
                    release.await();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

            AtomicReference<String> second = new AtomicReference<>();
            executor.execute(() -> second.set(Thread.currentThread().getName()));

            assertThat(second.get()).doesNotStartWith(A2UiComposeExecutor.THREAD_PREFIX);
            assertThat(executor.poolSize()).isEqualTo(1);
            release.countDown();
        } finally {
            executor.close();
        }
        assertThat(executor.liveThreads()).isEmpty();
    }

    @Test
    void closeReleasesComposeThreads() throws Exception {
        A2UiComposeExecutor executor = new A2UiComposeExecutor(2);
        CountDownLatch started = new CountDownLatch(2);
        for (int i = 0; i < 2; i++) {
            executor.execute(() -> {
                started.countDown();
                try {
                    new CountDownLatch(1).await();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(executor.liveThreads()).hasSize(2);

        executor.close();

        assertThat(executor.liveThreads()).isEmpty();
    }

    @Test
    @Timeout(value = 12, unit = TimeUnit.SECONDS)
    void closeSharesOneDeadlineAcrossWorkersThatIgnoreInterrupts() throws Exception {
        AtomicBoolean stop = new AtomicBoolean();
        A2UiComposeExecutor executor = new A2UiComposeExecutor(A2UiComposeExecutor.DEFAULT_PARALLELISM);
        CountDownLatch started = new CountDownLatch(A2UiComposeExecutor.DEFAULT_PARALLELISM);
        try {
            for (int i = 0; i < A2UiComposeExecutor.DEFAULT_PARALLELISM; i++) {
                executor.execute(() -> {
                    started.countDown();
                    while (!stop.get()) {
                        Thread.interrupted();
                    }
                });
            }
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

            long startedAt = System.nanoTime();
            executor.close();
            Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);

            assertThat(elapsed).isLessThan(Duration.ofSeconds(8));
        } finally {
            stop.set(true);
        }
    }

    @Test
    void cancelledTaskDoesNotLeaveTheInterruptFlagOnTheWorker() throws Exception {
        CountDownLatch finished = new CountDownLatch(1);
        AtomicBoolean stillInterrupted = new AtomicBoolean(true);
        AtomicReference<String> threadName = new AtomicReference<>();
        A2UiComposeExecutor executor = new A2UiComposeExecutor(1, () -> {
            threadName.set(Thread.currentThread().getName());
            stillInterrupted.set(Thread.currentThread().isInterrupted());
            finished.countDown();
        });
        try {
            executor.execute(() -> Thread.currentThread().interrupt());
            assertThat(finished.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(threadName.get()).startsWith(A2UiComposeExecutor.THREAD_PREFIX);
            assertThat(stillInterrupted.get()).isFalse();
        } finally {
            executor.close();
        }
    }

    public static List<String> composeThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.isAlive() && thread.getName().startsWith(A2UiComposeExecutor.THREAD_PREFIX))
                .map(Thread::getName)
                .toList();
    }
}
