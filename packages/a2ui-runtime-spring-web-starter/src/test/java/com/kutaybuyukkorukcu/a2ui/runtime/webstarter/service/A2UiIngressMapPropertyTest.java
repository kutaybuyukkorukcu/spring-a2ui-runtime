package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiFunctionId;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiIngressDeduper.Decision;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Combinators;
import net.jqwik.api.EdgeCasesMode;
import net.jqwik.api.ForAll;
import net.jqwik.api.GenerationMode;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Generated outcomes for the ingress maps. A stored dedupe slot runs its work once, a joined future
 * is complete after its owner returns or throws, a full map executes, and a replay returns the
 * stored result. A pending renderer call is consumed once, expires with the clock, and a full map
 * drops the new id.
 */
class A2UiIngressMapPropertyTest {

    private static final int SEQUENCE_TRIES = 30;
    private static final int MAX_STEPS = 6;
    private static final Duration TTL = Duration.ofMinutes(10);
    private static final String FP = "fp";
    private static final String OTHER = "other";

    @Property(generation = GenerationMode.EXHAUSTIVE)
    void eachDeduperOutcome(@ForAll Kind kind, @ForAll Key key, @ForAll Outcome outcome) throws Exception {
        new DeduperWorld().apply(new Op(kind, key, outcome));
    }

    @Property(tries = SEQUENCE_TRIES, edgeCases = EdgeCasesMode.NONE)
    void deduperSequences(@ForAll("dedupeSequences") List<Op> steps) throws Exception {
        DeduperWorld world = new DeduperWorld();
        for (Op step : steps) {
            world.apply(step);
        }
    }

    @Property(generation = GenerationMode.EXHAUSTIVE)
    void eachPendingOutcome(@ForAll Key key, @ForAll PendingOutcome outcome) {
        new PendingWorld().apply(new PendingOp(key, outcome));
    }

    @Property(tries = SEQUENCE_TRIES, edgeCases = EdgeCasesMode.NONE)
    void pendingSequences(@ForAll("pendingSequences") List<PendingOp> steps) {
        PendingWorld world = new PendingWorld();
        for (PendingOp step : steps) {
            world.apply(step);
        }
    }

    @Provide
    Arbitrary<List<Op>> dedupeSequences() {
        Arbitrary<Op> op = Combinators.combine(
                        Arbitraries.of(Kind.class), Arbitraries.of(Key.class), Arbitraries.of(Outcome.class))
                .as(Op::new);
        return op.list().ofMinSize(1).ofMaxSize(MAX_STEPS);
    }

    @Provide
    Arbitrary<List<PendingOp>> pendingSequences() {
        Arbitrary<PendingOp> op = Combinators.combine(Arbitraries.of(Key.class), Arbitraries.of(PendingOutcome.class))
                .as(PendingOp::new);
        return op.list().ofMinSize(1).ofMaxSize(MAX_STEPS);
    }

    private enum Kind {
        EVENT,
        FUNCTION
    }

    private enum Key {
        A,
        B
    }

    private enum Outcome {
        RETURN,
        THROW,
        ACTION,
        JOIN_RETURN,
        JOIN_THROW,
        WAIT_TIMEOUT,
        EXPIRE,
        CAP_FILL,
        MISMATCH
    }

    private enum PendingOutcome {
        REMEMBER,
        CONSUME,
        EXPIRE,
        CAP_FULL,
        DUPLICATE
    }

    private enum Work {
        RETURN,
        THROW,
        ACTION
    }

    private record Op(Kind kind, Key key, Outcome outcome) {}

    private record PendingOp(Key key, PendingOutcome outcome) {}

    private record SlotId(Kind kind, Key key) {}

    private record Slot(String fingerprint, String value, String actionCode, int runsAtStore, Instant completedAt) {}

    private static final class DeduperWorld {

        private final MutableClock clock = new MutableClock(Instant.parse("2026-06-01T00:00:00Z"));
        private final A2UiIngressDeduper deduper = new A2UiIngressDeduper(clock, 1, TTL);
        private final Map<SlotId, Slot> slots = new HashMap<>();
        private final Map<SlotId, AtomicInteger> runs = new HashMap<>();

        private void apply(Op op) throws Exception {
            SlotId id = new SlotId(op.kind(), op.key());
            switch (op.outcome()) {
                case RETURN -> act(id, FP, Work.RETURN);
                case THROW -> act(id, FP, Work.THROW);
                case ACTION -> act(id, FP, Work.ACTION);
                case JOIN_RETURN -> inFlight(id, Work.RETURN, false);
                case JOIN_THROW -> inFlight(id, Work.THROW, false);
                case WAIT_TIMEOUT -> inFlight(id, Work.RETURN, true);
                case EXPIRE -> expire(id);
                case CAP_FILL -> capFill(op.kind(), op.key());
                case MISMATCH -> mismatch(id);
            }
        }

        private void act(SlotId id, String fingerprint, Work work) throws Exception {
            evict(id.kind());
            Slot existing = slots.get(id);
            int before = runCount(id);
            if (existing != null && !existing.fingerprint().equals(fingerprint)) {
                Decision<String> decision = run(id, fingerprint, work(id, work));
                assertJoinedDone(decision);
                assertThat(decision).isInstanceOf(Decision.Rejected.class);
                assertThat(runCount(id)).isEqualTo(before);
                return;
            }
            if (existing != null) {
                Decision<String> decision = run(id, fingerprint, work(id, work));
                assertThat(runCount(id))
                        .as("work runs at most once per stored slot")
                        .isEqualTo(before)
                        .isEqualTo(existing.runsAtStore());
                assertReplay(decision, existing);
                return;
            }
            boolean overflow = count(id.kind()) >= 1;
            if (work == Work.RETURN) {
                Decision<String> decision = run(id, fingerprint, work(id, work));
                assertJoinedDone(decision);
                assertThat(decision)
                        .as(overflow ? "full map executes" : "new slot runs")
                        .isInstanceOf(Decision.Ran.class);
                assertThat(runCount(id)).isEqualTo(before + 1);
                if (overflow) {
                    assertThat(slots).doesNotContainKey(id);
                    Decision<String> second = run(id, fingerprint, work(id, work));
                    assertJoinedDone(second);
                    assertThat(second)
                            .as("full map executes instead of replaying")
                            .isInstanceOf(Decision.Ran.class);
                    assertThat(runCount(id)).isEqualTo(before + 2);
                    return;
                }
                remember(id, fingerprint, ((Decision.Ran<String>) decision).value(), null);
                assertStoredReplay(id);
                return;
            }
            Class<? extends RuntimeException> expected =
                    work == Work.THROW ? IllegalStateException.class : A2UiActionException.class;
            assertThatThrownBy(() -> run(id, fingerprint, work(id, work))).isInstanceOf(expected);
            assertThat(runCount(id)).isEqualTo(before + 1);
            if (!overflow && work == Work.ACTION) {
                remember(id, fingerprint, null, A2UiErrorCode.CONFIRMATION_REQUIRED.code());
                assertStoredReplay(id);
                return;
            }
            if (!overflow) {
                assertRunsAgain(id);
            }
        }

        private void inFlight(SlotId id, Work work, boolean waiterTimesOut) throws Exception {
            evict(id.kind());
            if (slots.containsKey(id) || count(id.kind()) >= 1) {
                act(id, FP, work == Work.THROW ? Work.THROW : Work.RETURN);
                return;
            }
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            try (ExecutorService pool = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "ingress-owner");
                thread.setDaemon(true);
                return thread;
            })) {
                try {
                    Future<Decision<String>> owner =
                            pool.submit(() -> run(id, FP, blocking(id, work, started, release)));
                    await(started);
                    Decision<String> joined = run(id, FP, () -> {
                        throw new IllegalStateException("joiner ran work");
                    });
                    assertThat(joined).isInstanceOf(Decision.Joined.class);
                    Decision.Joined<String> admitted = (Decision.Joined<String>) joined;
                    if (waiterTimesOut) {
                        assertThat(admitted.future().isDone()).isFalse();
                        assertThatThrownBy(() -> admitted.future().get(0, TimeUnit.NANOSECONDS))
                                .isInstanceOf(TimeoutException.class);
                    }
                    release.countDown();
                    if (work == Work.THROW) {
                        assertThatThrownBy(() -> get(owner))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessage("boom");
                        assertThat(admitted.future().isDone())
                                .as("joined future is complete after its owner throws")
                                .isTrue();
                        assertThatThrownBy(() -> admitted.future().join())
                                .hasCauseInstanceOf(IllegalStateException.class);
                        assertRunsAgain(id);
                        return;
                    }
                    Decision<String> decision = get(owner);
                    assertThat(decision).isInstanceOf(Decision.Ran.class);
                    assertThat(admitted.future().isDone())
                            .as("joined future is complete after its owner returns")
                            .isTrue();
                    String value = ((Decision.Ran<String>) decision).value();
                    assertThat(admitted.future().join().result()).isEqualTo(value);
                    remember(id, FP, value, null);
                    assertStoredReplay(id);
                } finally {
                    release.countDown();
                }
            }
        }

        private void expire(SlotId id) throws Exception {
            evict(id.kind());
            if (slots.get(id) == null || slots.get(id).actionCode() != null) {
                if (slots.get(id) != null || count(id.kind()) >= 1) {
                    dropExpired();
                }
                act(id, FP, Work.RETURN);
            }
            int before = runCount(id);
            String previous = slots.get(id).value();
            dropExpired();
            Decision<String> again = run(id, FP, work(id, Work.RETURN));
            assertJoinedDone(again);
            assertThat(again).as("expired slot runs again").isInstanceOf(Decision.Ran.class);
            assertThat(runCount(id)).isEqualTo(before + 1);
            String value = ((Decision.Ran<String>) again).value();
            assertThat(value).isNotEqualTo(previous);
            remember(id, FP, value, null);
            assertStoredReplay(id);
        }

        private void capFill(Kind kind, Key key) throws Exception {
            evict(kind);
            Key other = key == Key.A ? Key.B : Key.A;
            SlotId occupant = new SlotId(kind, other);
            SlotId target = new SlotId(kind, key);
            if (!slots.containsKey(occupant)) {
                if (count(kind) >= 1) {
                    dropExpired();
                }
                act(occupant, FP, Work.RETURN);
            }
            int before = runCount(target);
            Decision<String> first = run(target, FP, work(target, Work.RETURN));
            Decision<String> second = run(target, FP, work(target, Work.RETURN));
            assertJoinedDone(first);
            assertJoinedDone(second);
            assertThat(first).as("full map executes").isInstanceOf(Decision.Ran.class);
            assertThat(second).as("full map executes instead of replaying").isInstanceOf(Decision.Ran.class);
            assertThat(runCount(target)).isEqualTo(before + 2);
            assertThat(slots).doesNotContainKey(target);
        }

        private void mismatch(SlotId id) throws Exception {
            evict(id.kind());
            Slot existing = slots.get(id);
            if (existing == null || existing.actionCode() != null || !FP.equals(existing.fingerprint())) {
                if (existing != null || count(id.kind()) >= 1) {
                    dropExpired();
                }
                act(id, FP, Work.RETURN);
            }
            int before = runCount(id);
            Decision<String> decision = run(id, OTHER, work(id, Work.RETURN));
            assertJoinedDone(decision);
            assertThat(decision).as("different fingerprint is rejected").isInstanceOf(Decision.Rejected.class);
            assertThat(runCount(id)).isEqualTo(before);
            assertThat(slots.get(id).fingerprint()).isEqualTo(FP);
        }

        private void assertRunsAgain(SlotId id) {
            int before = runCount(id);
            Decision<String> decision = run(id, FP, work(id, Work.RETURN));
            assertJoinedDone(decision);
            assertThat(decision).as("abandoned slot runs work again").isInstanceOf(Decision.Ran.class);
            assertThat(runCount(id)).isEqualTo(before + 1);
            remember(id, FP, ((Decision.Ran<String>) decision).value(), null);
            assertStoredReplay(id);
        }

        private void assertStoredReplay(SlotId id) {
            Slot slot = slots.get(id);
            int before = runCount(id);
            Decision<String> decision = run(id, slot.fingerprint(), work(id, Work.RETURN));
            assertThat(runCount(id))
                    .as("work runs at most once per stored slot")
                    .isEqualTo(before)
                    .isEqualTo(slot.runsAtStore());
            assertReplay(decision, slot);
        }

        private void assertReplay(Decision<String> decision, Slot slot) {
            assertJoinedDone(decision);
            assertThat(decision).as("replay returns the stored result").isInstanceOf(Decision.Replayed.class);
            Decision.Replayed<String> replayed = (Decision.Replayed<String>) decision;
            if (slot.actionCode() != null) {
                assertThatThrownBy(() -> replayed.stored().materialize())
                        .isInstanceOf(A2UiActionException.class)
                        .extracting(ex -> ((A2UiActionException) ex).getErrorCode())
                        .isEqualTo(slot.actionCode());
                return;
            }
            assertThat(replayed.stored().result()).isEqualTo(slot.value());
            assertThat(replayed.stored().materialize()).isEqualTo(slot.value());
        }

        private void remember(SlotId id, String fingerprint, String value, String actionCode) {
            slots.put(id, new Slot(fingerprint, value, actionCode, runCount(id), clock.instant()));
        }

        private void dropExpired() {
            clock.advance(TTL.plusNanos(1));
            slots.clear();
        }

        private void evict(Kind kind) {
            Instant now = clock.instant();
            slots.entrySet().removeIf(entry -> entry.getKey().kind() == kind && expired(entry.getValue(), now));
        }

        private boolean expired(Slot slot, Instant now) {
            return slot.completedAt().plus(TTL).isBefore(now);
        }

        private int count(Kind kind) {
            int stored = 0;
            for (SlotId id : slots.keySet()) {
                if (id.kind() == kind) {
                    stored++;
                }
            }
            return stored;
        }

        private Decision<String> run(SlotId id, String fingerprint, Supplier<String> work) {
            if (id.kind() == Kind.EVENT) {
                return deduper.runEvent(
                        A2UiCallerScope.ANONYMOUS, "e-" + id.key().name(), false, fingerprint, work);
            }
            return deduper.runFunction(
                    A2UiCallerScope.ANONYMOUS, "main", "c-" + id.key().name(), fingerprint, work);
        }

        private Supplier<String> work(SlotId id, Work work) {
            return () -> {
                int n = counter(id).incrementAndGet();
                return switch (work) {
                    case RETURN -> id.kind().name() + ":" + id.key().name() + ":" + n;
                    case THROW -> throw new IllegalStateException("boom");
                    case ACTION -> throw new A2UiActionException(
                            "nope", A2UiErrorCode.CONFIRMATION_REQUIRED.code(), Map.of("reason", "test"));
                };
            };
        }

        private Supplier<String> blocking(SlotId id, Work work, CountDownLatch started, CountDownLatch release) {
            return () -> {
                started.countDown();
                await(release);
                return work(id, work).get();
            };
        }

        private int runCount(SlotId id) {
            AtomicInteger counter = runs.get(id);
            return counter == null ? 0 : counter.get();
        }

        private AtomicInteger counter(SlotId id) {
            return runs.computeIfAbsent(id, ignored -> new AtomicInteger());
        }
    }

    private static final class PendingWorld {

        private final MutableClock clock = new MutableClock(Instant.parse("2026-06-01T00:00:00Z"));
        private final A2UiPendingRendererCalls calls = new A2UiPendingRendererCalls(clock, 1, TTL);
        private final Map<String, Held> pending = new HashMap<>();

        private void apply(PendingOp op) {
            switch (op.outcome()) {
                case REMEMBER -> remember(op.key());
                case CONSUME -> consume(op.key());
                case EXPIRE -> expire(op.key());
                case CAP_FULL -> capFull();
                case DUPLICATE -> duplicate(op.key());
            }
        }

        private void remember(Key key) {
            evict();
            String id = callId(key);
            if (pending.containsKey(id)) {
                assertThatThrownBy(() -> calls.remember(id, function(key)))
                        .isInstanceOf(IllegalStateException.class);
                return;
            }
            if (pending.size() >= 1) {
                assertThatCode(() -> calls.remember(id, function(key))).doesNotThrowAnyException();
                assertThat(calls.consume(id)).isEmpty();
                return;
            }
            calls.remember(id, function(key));
            pending.put(id, new Held(function(key), clock.instant()));
        }

        private void consume(Key key) {
            evict();
            String id = callId(key);
            Optional<A2UiFunctionId> got = calls.consume(id);
            Held held = pending.remove(id);
            if (held == null) {
                assertThat(got).isEmpty();
                return;
            }
            assertThat(got).contains(held.id());
        }

        private void expire(Key key) {
            if (!pending.containsKey(callId(key))) {
                if (!pending.isEmpty()) {
                    dropExpired();
                }
                remember(key);
            }
            A2UiFunctionId stored = pending.get(callId(key)).id();
            dropExpired();
            assertThat(calls.consume(callId(key))).as("expired id is forgotten").isEmpty();
            calls.remember(callId(key), stored);
            assertThat(calls.consume(callId(key))).contains(stored);
        }

        private void capFull() {
            if (!pending.containsKey(callId(Key.A))) {
                if (!pending.isEmpty()) {
                    dropExpired();
                }
                remember(Key.A);
            }
            assertThatCode(() -> calls.remember(callId(Key.B), function(Key.B)))
                    .as("full map drops the new id")
                    .doesNotThrowAnyException();
            assertThat(calls.consume(callId(Key.B))).isEmpty();
            assertThat(calls.consume(callId(Key.A))).contains(function(Key.A));
            pending.remove(callId(Key.A));
        }

        private void duplicate(Key key) {
            if (!pending.containsKey(callId(key))) {
                if (!pending.isEmpty()) {
                    dropExpired();
                }
                remember(key);
            }
            assertThatThrownBy(() -> calls.remember(callId(key), function(key)))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(calls.consume(callId(key))).as("replay returns the stored id").contains(function(key));
            assertThat(calls.consume(callId(key))).isEmpty();
            pending.remove(callId(key));
        }

        private void dropExpired() {
            clock.advance(TTL.plusNanos(1));
            pending.clear();
        }

        private void evict() {
            Instant now = clock.instant();
            pending.entrySet().removeIf(entry -> entry.getValue().storedAt().plus(TTL).isBefore(now));
        }

        private static String callId(Key key) {
            return "c-" + key.name();
        }

        private static A2UiFunctionId function(Key key) {
            return new A2UiFunctionId("https://example.com/catalogs/host/1.0", "quote-" + key.name());
        }
    }

    private record Held(A2UiFunctionId id, Instant storedAt) {}

    private static void assertJoinedDone(Decision<String> decision) {
        if (decision instanceof Decision.Joined<String> joined) {
            assertThat(joined.future().isDone())
                    .as("joined future is complete after its owner returns or throws")
                    .isTrue();
        }
    }

    private static <T> T get(Future<T> future) {
        try {
            return future.get(2, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException ex) {
            if (ex.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            throw new IllegalStateException(cause);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        } catch (TimeoutException ex) {
            throw new IllegalStateException("owner timed out", ex);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(2, TimeUnit.SECONDS)) {
                throw new IllegalStateException("latch");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private static final class MutableClock extends Clock {

        private volatile Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        private void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
