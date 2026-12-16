package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded pool for the planner hop. A full pool runs that request's planner on the caller,
 * which is the serial hop order. {@link #close()} is the context shutdown hook.
 */
public final class A2UiComposeExecutor implements Executor, AutoCloseable {

    public static final String THREAD_PREFIX = "a2ui-compose-";
    public static final int DEFAULT_PARALLELISM = 8;

    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(5);

    private final ThreadPoolExecutor pool;
    private final Set<Thread> threads = ConcurrentHashMap.newKeySet();

    public static A2UiComposeExecutor inline() {
        return new A2UiComposeExecutor(null);
    }

    public A2UiComposeExecutor(int parallelism) {
        this(parallelism, null);
    }

    /**
     * {@code afterPooledTask} runs on the worker after the interrupt flag is cleared.
     * Tests use it to see that a cancelled task did not leave the flag set. Production passes null.
     * A full pool still runs the task on the caller, and that path does not clear the caller's flag.
     */
    A2UiComposeExecutor(int parallelism, Runnable afterPooledTask) {
        int size = Math.max(1, parallelism);
        this.pool = new ThreadPoolExecutor(
                size,
                size,
                0L,
                TimeUnit.MILLISECONDS,
                new SynchronousQueue<>(),
                new ComposeThreadFactory(),
                new ThreadPoolExecutor.CallerRunsPolicy()) {
            @Override
            protected void afterExecute(Runnable runnable, Throwable error) {
                // A cancelled planner interrupts this worker. The next task on the thread
                // would see the flag and skip the hop.
                Thread.interrupted();
                if (afterPooledTask != null) {
                    afterPooledTask.run();
                }
            }
        };
    }

    private A2UiComposeExecutor(ThreadPoolExecutor pool) {
        this.pool = pool;
    }

    @Override
    public void execute(Runnable command) {
        if (pool == null) {
            command.run();
            return;
        }
        pool.execute(command);
    }

    public int parallelism() {
        return pool == null ? 0 : pool.getCorePoolSize();
    }

    public int poolSize() {
        return pool == null ? 0 : pool.getPoolSize();
    }

    public List<String> liveThreads() {
        return threads.stream().filter(Thread::isAlive).map(Thread::getName).toList();
    }

    @Override
    public void close() {
        if (pool == null) {
            return;
        }
        pool.shutdownNow();
        try {
            pool.awaitTermination(CLOSE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            for (Thread thread : threads) {
                long remaining = CLOSE_TIMEOUT.toMillis();
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(remaining);
                while (thread.isAlive() && remaining > 0) {
                    thread.join(remaining);
                    remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private final class ComposeThreadFactory implements ThreadFactory {
        private final AtomicInteger next = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, THREAD_PREFIX + next.getAndIncrement());
            thread.setDaemon(false);
            threads.add(thread);
            return thread;
        }
    }
}
