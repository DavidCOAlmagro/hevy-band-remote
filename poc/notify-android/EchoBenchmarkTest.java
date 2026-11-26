package com.xiaomi.xms.wearable.demo.ui.message;

import java.util.ArrayList;
import java.util.List;

public final class EchoBenchmarkTest {
    private static final class FakeClock implements EchoBenchmark.Clock {
        long now;
        @Override public long nowMillis() { return now; }
    }

    private static final class FakeScheduler implements EchoBenchmark.Scheduler {
        private final List<FakeTask> tasks = new ArrayList<>();
        @Override public EchoBenchmark.Cancellable after(long delay, Runnable callback) {
            FakeTask task = new FakeTask(delay, callback);
            tasks.add(task);
            return task;
        }
        void fireLatest() {
            FakeTask task = tasks.get(tasks.size() - 1);
            require(!task.cancelled, "latest timeout was cancelled");
            task.callback.run();
        }
        private static final class FakeTask implements EchoBenchmark.Cancellable {
            final long delay;
            final Runnable callback;
            boolean cancelled;
            FakeTask(long delay, Runnable callback) { this.delay = delay; this.callback = callback; }
            @Override public void cancel() { cancelled = true; }
        }
    }

    private static final class FakeConnection implements EchoBenchmark.Connection {
        final List<String> sent = new ArrayList<>();
        final List<EchoBenchmark.SendCallback> callbacks = new ArrayList<>();
        @Override public void send(String token, EchoBenchmark.SendCallback callback) {
            sent.add(token);
            callbacks.add(callback);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        tokensCorrelateAndAckControlsProgress();
        ackCanArriveBeforeSendCallback();
        timeoutDropsLateAckAndCountsLoss();
        deadlineUsesMonotonicClockEvenBeforeScheduledTimeout();
        metricsUseReceivedRoundTripsOnly();
        completionAllowsFreshRunAndCancelStopsTimeout();
        System.out.println("Echo benchmark checks passed.");
    }

    private static void tokensCorrelateAndAckControlsProgress() {
        FakeClock clock = new FakeClock();
        FakeScheduler scheduler = new FakeScheduler();
        FakeConnection connection = new FakeConnection();
        List<EchoBenchmark.Snapshot> updates = new ArrayList<>();
        EchoBenchmark benchmark = benchmark(connection, clock, scheduler, updates, "a1b2c3d4");
        benchmark.start();
        String first = connection.sent.get(0);
        require(first.equals("Pa1b2c3d401"), "token format and first index");
        connection.callbacks.get(0).complete(false);
        require(connection.sent.size() == 1, "send callback must not count as receipt");
        require(updates.get(updates.size() - 1).running && updates.get(updates.size() - 1).lost == 0,
            "failed send callback still waits for receiver evidence");
        benchmark.received("ACK P0000000001");
        require(connection.sent.size() == 1, "unrelated ACK must be ignored");
        benchmark.received("ACK " + first);
        require(connection.sent.size() == 2, "matching ACK advances one attempt");
        benchmark.received("ACK " + first);
        require(connection.sent.size() == 2, "duplicate ACK is ignored");
        require(scheduler.tasks.get(0).cancelled, "matching ACK cancels timeout");
    }

    private static void ackCanArriveBeforeSendCallback() {
        FakeClock clock = new FakeClock();
        FakeScheduler scheduler = new FakeScheduler();
        FakeConnection connection = new FakeConnection();
        List<EchoBenchmark.Snapshot> updates = new ArrayList<>();
        EchoBenchmark benchmark = benchmark(connection, clock, scheduler, updates, "ab12cd34");
        benchmark.start();
        String first = connection.sent.get(0);
        clock.now = 25;
        benchmark.received("ACK " + first);
        require(connection.sent.size() == 2, "ACK can advance before delivery callback");
        connection.callbacks.get(0).complete(true);
        EchoBenchmark.Snapshot snapshot = updates.get(updates.size() - 1);
        require(snapshot.currentToken.equals(connection.sent.get(1)), "old send callback does not alter current attempt");
        require(snapshot.sendStatus.equals("Waiting for ACK"), "send callback and ACK state remain distinct");
    }

    private static void timeoutDropsLateAckAndCountsLoss() {
        FakeClock clock = new FakeClock();
        FakeScheduler scheduler = new FakeScheduler();
        FakeConnection connection = new FakeConnection();
        List<EchoBenchmark.Snapshot> updates = new ArrayList<>();
        EchoBenchmark benchmark = benchmark(connection, clock, scheduler, updates, "0000000a");
        benchmark.start();
        String expired = connection.sent.get(0);
        require(scheduler.tasks.get(0).delay == 5000L, "timeout is five seconds");
        scheduler.fireLatest();
        require(connection.sent.size() == 2, "timeout starts next attempt");
        benchmark.received("ACK " + expired);
        require(connection.sent.size() == 2, "late ACK cannot complete the next attempt");
        require(updates.get(updates.size() - 1).lost == 1, "timeout counts one loss");
    }

    private static void metricsUseReceivedRoundTripsOnly() {
        FakeClock clock = new FakeClock();
        FakeScheduler scheduler = new FakeScheduler();
        FakeConnection connection = new FakeConnection();
        List<EchoBenchmark.Snapshot> updates = new ArrayList<>();
        EchoBenchmark benchmark = benchmark(connection, clock, scheduler, updates, "12345678");
        benchmark.start();
        clock.now = 10;
        benchmark.received("ACK " + connection.sent.get(0));
        clock.now = 30;
        benchmark.received("ACK " + connection.sent.get(1));
        EchoBenchmark.Snapshot snapshot = updates.get(updates.size() - 1);
        require(snapshot.received == 2 && snapshot.lost == 0, "received and lost counts");
        require(snapshot.medianMillis == 15L, "median of 10 and 20");
        require(snapshot.p95Millis == 20L, "nearest-rank p95");
    }

    private static void deadlineUsesMonotonicClockEvenBeforeScheduledTimeout() {
        FakeClock clock = new FakeClock();
        FakeScheduler scheduler = new FakeScheduler();
        FakeConnection connection = new FakeConnection();
        List<EchoBenchmark.Snapshot> updates = new ArrayList<>();
        EchoBenchmark benchmark = benchmark(connection, clock, scheduler, updates, "00abcdef");
        benchmark.start();
        String expired = connection.sent.get(0);
        clock.now = EchoBenchmark.TIMEOUT_MILLIS + 1;
        benchmark.received("ACK " + expired);
        require(connection.sent.size() == 2, "late ACK is rejected even before delayed timeout callback");
        require(updates.get(updates.size() - 1).lost == 1, "deadline check records a loss");
        require(scheduler.tasks.get(0).cancelled, "deadline check cancels scheduled timeout");
    }

    private static void completionAllowsFreshRunAndCancelStopsTimeout() {
        FakeClock clock = new FakeClock();
        FakeScheduler scheduler = new FakeScheduler();
        FakeConnection connection = new FakeConnection();
        List<EchoBenchmark.Snapshot> updates = new ArrayList<>();
        String[] sessions = {"abcdef01", "abcdef02"};
        int[] sessionIndex = {0};
        EchoBenchmark benchmark = new EchoBenchmark(connection, clock, scheduler, updates::add,
            () -> sessions[sessionIndex[0]++]);
        benchmark.start();
        for (int i = 0; i < EchoBenchmark.ATTEMPTS; i++) {
            benchmark.received("ACK " + connection.sent.get(i));
        }
        EchoBenchmark.Snapshot done = updates.get(updates.size() - 1);
        require(done.completed && !done.running && done.currentToken == null, "completion resets active attempt");
        require(connection.sent.size() == 50, "exactly fifty sends");
        for (int i = 0; i < 50; i++) {
            require(connection.sent.get(i).equals("Pabcdef01" + String.format(java.util.Locale.ROOT, "%02d", i + 1)),
                "ordered reserved token");
        }
        benchmark.start();
        require(connection.sent.size() == 51, "completed run can restart");
        require(connection.sent.get(50).equals("Pabcdef0201"), "new run uses a fresh session token");
        benchmark.cancel();
        require(scheduler.tasks.get(50).cancelled, "cancel clears active timeout");
        scheduler.tasks.get(50).callback.run();
        require(connection.sent.size() == 51, "cancelled run cannot continue");
    }

    private static EchoBenchmark benchmark(FakeConnection connection, FakeClock clock,
                                           FakeScheduler scheduler, List<EchoBenchmark.Snapshot> updates,
                                           String session) {
        return new EchoBenchmark(connection, clock, scheduler, updates::add, () -> session);
    }
}
