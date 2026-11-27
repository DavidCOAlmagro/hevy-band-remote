package com.xiaomi.xms.wearable.demo.ui.message;

import java.util.Arrays;

public final class StateEchoTest {
    public static void main(String[] args) {
        String state = "{\"id\":\"p-42\",\"exercise\":\"Press con elevación\"}";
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
        System.out.println("StateEchoTest passed.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
