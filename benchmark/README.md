# Shelly startup profiling

Use a connected, unlocked Android 13+ test device with a recent ART module. Use a physical phone for timing. The opt-in variant installs separately under `com.shelly.app.benchmark`. It uses an unminified, profileable build so the generated rules reference source class names.

```sh
./gradlew -PshellyBenchmark=true -PshellyModern=true :benchmark:connectedBenchmarkAndroidTest
find benchmark/build/outputs -name '*baseline-prof*.txt'
```

Inspect the launch profile produced by StartupProfile, then copy the generated baseline rules to `app/src/main/baseline-prof.txt` and rebuild the release APK. The checked-in rules were measured on an Android 16 emulator and updated for the Shelly component names. StartupTiming collects five cold launches. Compare runs on the same device and configuration. This journey covers launch only.
