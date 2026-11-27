package com.xiaomi.xms.wearable.demo.ui.message;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class StateEchoTest {
    public static void main(String[] args) {
        String state = "{\"v\":1,\"t\":\"state\",\"id\":\"p-42\",\"sid\":\"0a1b2c3d\","
                + "\"rev\":41,\"phase\":\"set\",\"exercise\":\"Press con elevación\","
                + "\"set\":2,\"sets\":4,\"weight\":\"60 kg\",\"reps\":\"8\","
                + "\"rest\":null,\"actions\":[\"complete_set\"]}";
        StateEcho echo = new StateEcho("p-42", state);
        require(echo.sentSize() == state.length() + 1, "Size counts UTF-8 bytes");
        require(Arrays.equals(echo.payload(), StateEcho.utf8(state)), "Sends original bytes");
        require(echo.verify("p-41", state) == StateEcho.Result.UNRELATED, "Ignores stale ID");
        require(echo.verify("p-42", state.replace('ó', 'á')) == StateEcho.Result.ALTERED,
                "Rejects equal-length corruption");
        require(echo.verify("p-42", state.substring(0, state.length() - 2))
                == StateEcho.Result.ALTERED, "Rejects truncated payload");
        require(echo.verify("p-42", state + " ") == StateEcho.Result.ALTERED,
                "Rejects reformatting");
        require(echo.verify("p-42", state) == StateEcho.Result.EXACT, "Accepts exact echo");

        for (int size : new int[]{1023, 1024, 1025}) {
            StateEcho probe = StateEcho.sizedProbe("p-42", state, size);
            byte[] payload = probe.payload();
            String reply = new String(payload, StandardCharsets.UTF_8);
            require(payload.length == size && probe.sentSize() == size,
                    "Probe has exactly " + size + " UTF-8 bytes");
            require(reply.length() == size - 1, "Probe includes a multibyte character");
            require(reply.startsWith(state.substring(0, state.length() - 1) + ",\"probePadding\":\"")
                    && reply.endsWith("\"}"), "Probe preserves state fields and adds JSON padding");
            require(probe.verify("p-42", reply) == StateEcho.Result.EXACT,
                    "Accepts exact echo for " + size + " bytes");
            require(probe.verify("p-41", reply) == StateEcho.Result.UNRELATED,
                    "Ignores stale ID for " + size + " bytes");
            require(probe.verify("p-42", reply.substring(0, reply.length() - 1))
                    == StateEcho.Result.ALTERED, "Rejects truncated echo for " + size + " bytes");
        }
        System.out.println("StateEchoTest passed.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
