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
