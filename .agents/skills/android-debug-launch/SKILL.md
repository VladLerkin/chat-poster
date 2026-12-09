---
name: android-debug-launch
description: Build pure-Go Android bridges + debug APK and install/launch Chat Poster on a connected Android device or emulator
---

1. Verify a connected Android device or emulator via `adb devices`.
2. Build and install the debug APK (Gradle automatically cross-compiles `libmessenger_bridge.so` for `arm64-v8a` and `x86_64`):
   ```bash
   JAVA_HOME=/Users/vlad/.sdkman/candidates/java/21.0.9-tem ./gradlew :composeApp:installDebug
   ```
3. Launch the app on the device:
   ```bash
   adb shell am start -n com.chatposter.debug/com.chatposter.MainActivity
   ```
4. If diagnosing crashes, inspect `adb logcat -d -s AndroidRuntime:E chatposter:V | tail -n 50`.
