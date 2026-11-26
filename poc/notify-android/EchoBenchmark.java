package com.xiaomi.xms.wearable.demo.ui.message;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

final class EchoBenchmark {
    static final int ATTEMPTS = 50;
    static final long TIMEOUT_MILLIS = 5000L;

    interface Clock {
        long nowMillis();
    }

    interface Cancellable {
        void cancel();
    }

    interface Scheduler {
        Cancellable after(long delayMillis, Runnable task);
    }

    interface SendCallback {
        void complete(boolean success);
    }

    interface Connection {
        void send(String token, SendCallback callback);
    }

    interface Observer {
        void changed(Snapshot snapshot);
    }

    interface SessionProvider {
        String nextSession();
    }

    static final class Snapshot {
        final boolean running;
        final boolean completed;
        final int received;
        final int lost;
        final String currentToken;
        final String sendStatus;
        final Long medianMillis;
        final Long p95Millis;

        Snapshot(boolean running, boolean completed, int received, int lost,
                 String currentToken, String sendStatus, Long medianMillis, Long p95Millis) {
            this.running = running;
            this.completed = completed;
            this.received = received;
            this.lost = lost;
            this.currentToken = currentToken;
            this.sendStatus = sendStatus;
            this.medianMillis = medianMillis;
            this.p95Millis = p95Millis;
        }

        String display() {
            String heading = running ? "Running" : completed ? "Complete" : "Ready";
            String token = currentToken == null ? "" : "\nCurrent: " + currentToken;
            String metrics = "\nReceived: " + received + "/" + ATTEMPTS +
                "\nLost: " + lost;
            if (medianMillis != null && p95Millis != null) {
                metrics += "\nMedian: " + medianMillis + " ms\nP95: " + p95Millis + " ms";
            }
            return heading + token + metrics + "\nSend callback: " + sendStatus;
        }
    }

    private final Connection connection;
    private final Clock clock;
    private final Scheduler scheduler;
    private final Observer observer;
    private final SessionProvider sessions;
    private String session;
    private final List<Long> latencies = new ArrayList<>();
    private Cancellable timeout;
    private String currentToken;
    private long sentAt;
    private int received;
    private int lost;
    private int nextIndex;
    private boolean running;
    private boolean completed;
    private String sendStatus = "Ready";

    EchoBenchmark(Connection connection, Clock clock, Scheduler scheduler, Observer observer) {
        this(connection, clock, scheduler, observer,
            () -> UUID.randomUUID().toString().replace("-", "").substring(0, 8));
    }

    EchoBenchmark(Connection connection, Clock clock, Scheduler scheduler,
                  Observer observer, SessionProvider sessions) {
        this.connection = connection;
        this.clock = clock;
        this.scheduler = scheduler;
        this.observer = observer;
        this.sessions = sessions;
    }

    void start() {
        if (running) return;
        cancelTimeout();
        latencies.clear();
        received = 0;
        lost = 0;
        nextIndex = 1;
        session = sessions.nextSession();
        if (session == null || !session.matches("[0-9a-f]{8}")) {
            throw new IllegalStateException("Session must be eight lowercase hex characters");
        }
        running = true;
        completed = false;
        sendStatus = "Waiting for ACK";
        beginNext();
    }

    void received(String text) {
        if (!running || currentToken == null || !("ACK " + currentToken).equals(text)) return;
        if (clock.nowMillis() - sentAt >= TIMEOUT_MILLIS) {
            timedOut(currentToken);
            return;
        }
        latencies.add(Math.max(0L, clock.nowMillis() - sentAt));
        received++;
        cancelTimeout();
        currentToken = null;
        beginNext();
    }

    void sendCompleted(String token, boolean success) {
        if (!running || !token.equals(currentToken)) return;
        sendStatus = success ? "Sent" : "Send failed; awaiting ACK";
        publish();
    }

    void cancel() {
        cancelTimeout();
        running = false;
        currentToken = null;
        publish();
    }

    private void beginNext() {
        if (!running) return;
        if (nextIndex > ATTEMPTS) {
            running = false;
            completed = true;
            currentToken = null;
            sendStatus = "Finished";
            publish();
            return;
        }
        final String token = "P" + session + String.format(java.util.Locale.ROOT, "%02d", nextIndex++);
        currentToken = token;
        sentAt = clock.nowMillis();
        sendStatus = "Waiting for ACK";
        timeout = scheduler.after(TIMEOUT_MILLIS, () -> timedOut(token));
        publish();
        connection.send(token, success -> sendCompleted(token, success));
    }

    private void timedOut(String token) {
        if (!running || !token.equals(currentToken)) return;
        cancelTimeout();
        lost++;
        currentToken = null;
        sendStatus = "Timed out";
        beginNext();
    }

    private void cancelTimeout() {
        if (timeout != null) {
            timeout.cancel();
            timeout = null;
        }
    }

    private void publish() {
        Long median = latencies.isEmpty() ? null : median(latencies);
        Long p95 = latencies.isEmpty() ? null : percentile95(latencies);
        observer.changed(new Snapshot(running, completed, received, lost, currentToken,
            sendStatus, median, p95));
    }

    private static long median(List<Long> values) {
        List<Long> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int middle = sorted.size() / 2;
        if ((sorted.size() & 1) == 1) return sorted.get(middle);
        return (sorted.get(middle - 1) + sorted.get(middle)) / 2L;
    }

    private static long percentile95(List<Long> values) {
        List<Long> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int index = (int) Math.ceil(sorted.size() * 0.95d) - 1;
        return sorted.get(index);
    }
}
