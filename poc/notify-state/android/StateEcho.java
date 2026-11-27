package com.xiaomi.xms.wearable.demo.ui.message;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class StateEcho {
    enum Result { UNRELATED, EXACT, ALTERED }

    private final String id;
    private final byte[] sent;

    StateEcho(String id, String state) {
        this.id = id;
        this.sent = utf8(state);
    }

    static StateEcho sizedProbe(String id, String state, int targetSize) {
        String prefix = state.substring(0, state.length() - 1) + ",\"probePadding\":\"";
        String suffix = "\"}";
        char[] padding = new char[targetSize - utf8(prefix).length - suffix.length()];
        Arrays.fill(padding, 'x');
        return new StateEcho(id, prefix + new String(padding) + suffix);
    }

    byte[] payload() {
        return sent.clone();
    }

    int sentSize() {
        return sent.length;
    }

    Result verify(String replyId, String reply) {
        if (!id.equals(replyId)) return Result.UNRELATED;
        return Arrays.equals(sent, utf8(reply)) ? Result.EXACT : Result.ALTERED;
    }

    static byte[] utf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
