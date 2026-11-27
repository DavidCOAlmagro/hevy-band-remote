package com.xiaomi.xms.wearable.demo.ui.message;

import java.util.UUID;

final class EchoAttempt {
    private String token;
    private int callbacks;
    private String delivery = "Ready";
    private String reply = "Waiting";

    String start() {
        token = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        delivery = "Sending";
        callbacks = 0;
        reply = "Waiting";
        return token;
    }

    void sent(String id, boolean success) {
        if (id.equals(token)) delivery = success ? "Sent" : "Send failed";
    }

    void received(String text) {
        callbacks++;
        if (token != null && text.equals("ACK " + token)) reply = text;
    }

    String display() {
        return "Message: " + (token == null ? "" : token) +
            "\nReceived callbacks: " + callbacks + "\nDelivery: " + delivery + "\nReply: " + reply;
    }
}
