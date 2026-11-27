# Notify round-trip demo for Android

This source replaces the Message screen in a local copy of the Notify Android example. Use the provider's [VelaJS integration guide](https://www.mibandnotify.com/xiaomi-mi-band/notify-xms-app-instructions.php) for the example and its matching Android library. Copy MessageFragment.kt, EchoAttempt.java, and EchoBenchmark.java into the example's `app/src/main/java/com/xiaomi/xms/wearable/demo/ui/message` directory. Keep the same package and compatible local demo signing identity as the watch demo. Keep compiled artifacts outside Git.

## Try the round trip

Open the Notify link demo on the watch. Open Message on Android and tap Connect. For a manual round trip, tap Send test, compare the token shown on both screens, then tap Reply on the watch and check that the phone displays the matching ACK. Delivery callback and received ACK remain separate states.

For automated measurement, tap **Run 50 tests**. It sends one reserved `P` + eight lowercase hexadecimal session characters + a two-digit sequence token at a time (`01` through `50`). The next message starts only after a matching `ACK <token>` arrives or five seconds expire. Send callbacks alone never count as receipt. The screen reports received ACKs, losses, median and nearest-rank p95 round-trip time. Leaving the screen cancels the run and its timeout.

## Run the host test

From this directory, use a temporary classes directory:

```
javac -d <classes-directory> EchoAttempt.java EchoAttemptTest.java
java -cp <classes-directory> com.xiaomi.xms.wearable.demo.ui.message.EchoAttemptTest
javac -d <classes-directory> EchoBenchmark.java EchoBenchmarkTest.java
java -cp <classes-directory> com.xiaomi.xms.wearable.demo.ui.message.EchoBenchmarkTest
```

The benchmark host test uses a simulated connection and monotonic clock. It covers token correlation, duplicate and stale ACKs, a late ACK before the scheduled timeout callback, send callbacks without ACKs, 50 sequential attempts, summary statistics, restart, and cancellation.
