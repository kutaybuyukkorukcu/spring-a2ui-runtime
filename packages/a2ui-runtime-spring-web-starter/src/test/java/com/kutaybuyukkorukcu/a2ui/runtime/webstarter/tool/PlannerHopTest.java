package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiComposeExecutor;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlannerHopTest {

    @Test
    void cancelBeforeBindKeepsTheTaskFromRunning() {
        PlannerHop hop = new PlannerHop();
        hop.cancel();
        AtomicBoolean ran = new AtomicBoolean();
        FutureTask<Void> task = new FutureTask<>(() -> {
            ran.set(true);
            return null;
        });

        hop.bind(task);
        task.run();

        assertThat(task.isCancelled()).isTrue();
        assertThat(ran).isFalse();
        assertThatThrownBy(hop::join).isInstanceOf(CancellationException.class);
    }

    @Test
    void cancelInterruptsTheRunningTask() throws Exception {
        A2UiComposeExecutor executor = new A2UiComposeExecutor(1);
        try {
            PlannerHop hop = new PlannerHop();
            CountDownLatch entered = new CountDownLatch(1);
            CountDownLatch exited = new CountDownLatch(1);
            AtomicBoolean sawInterrupt = new AtomicBoolean();
            FutureTask<Void> task = new FutureTask<>(() -> {
                entered.countDown();
                LockSupport.park();
                sawInterrupt.set(Thread.currentThread().isInterrupted());
                exited.countDown();
                return null;
            });
            hop.bind(task);
            executor.execute(task);
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

            hop.cancel();

            assertThat(exited.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(sawInterrupt).isTrue();
            assertThat(hop.isCancelled()).isTrue();
        } finally {
            executor.close();
        }
        assertThat(executor.liveThreads()).isEmpty();
    }
}
