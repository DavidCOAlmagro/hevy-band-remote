# Notify round-trip demo for Android

This source replaces the Message screen in a local copy of the Notify Android example. Use the provider's [VelaJS integration guide](https://www.mibandnotify.com/xiaomi-mi-band/notify-xms-app-instructions.php) for the example and its matching Android library. Copy MessageFragment.kt and EchoAttempt.java into the example's app/src/main/java/com/xiaomi/xms/wearable/demo/ui/message directory. Keep the same package and compatible local demo signing identity as the watch demo. Keep compiled artifacts outside Git.

## Try the round trip

Open the Notify link demo on the watch. Open Message on Android, tap Connect, then Send test. Compare the token shown on both screens. Tap Reply on the watch and check that the phone displays ACK followed by the current token. Another tap on Send test starts a fresh attempt. Delivery reports the Android send callback. Reply reports an incoming matching message.

## Run the host test

From this directory, use a temporary classes directory:

```
javac -d <classes-directory> EchoAttempt.java EchoAttemptTest.java
java -cp <classes-directory> com.xiaomi.xms.wearable.demo.ui.message.EchoAttemptTest
```
