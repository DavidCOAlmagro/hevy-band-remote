package com.xiaomi.xms.wearable.demo.ui.message;

public final class EchoAttemptTest {
    private static void require(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    public static void main(String[] args) {
        EchoAttempt attempt = new EchoAttempt();
        attempt.received("ACK null");
        String first = attempt.start();
        require(first.matches("[a-z0-9]{12}"));
        attempt.sent(first, true);
        require(attempt.display().endsWith("Reply: Waiting"));
        String second = attempt.start();
        attempt.received("ACK " + first);
        require(attempt.display().contains("Received callbacks: 1"));
        attempt.sent(first, false);
        require(attempt.display().endsWith("Delivery: Sending\nReply: Waiting"));
        attempt.received("ACK " + second);
        attempt.sent(second, true);
        require(attempt.display().endsWith("Delivery: Sent\nReply: ACK " + second));
        System.out.println("Echo attempt checks passed.");
    }
}
