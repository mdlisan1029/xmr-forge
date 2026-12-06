# Android platform adapter

## Android app foundation

This directory now contains a minimal Android Gradle application:

- Android Gradle Plugin 8.13.2, Gradle 8.13, Kotlin 2.2.20, JDK 17.
- Compile/target SDK 35; minimum SDK 26 (Android 8.0).
- `app/src/main/AndroidManifest.xml` declares the launcher activity and a non-exported foreground service.
- `MainActivity.kt` provides a minimal launcher with explicit prepare/stop controls.
- `AndroidResourceTelemetry.kt` reads Android OS thermal status on Android 10 (API 29)+ and aggregate system CPU counters from `/proc/stat`.
- `AndroidMiningService.kt` is a foreground-service lifecycle/notification skeleton. It samples telemetry every 2 seconds and offers a notification stop action.

The service intentionally does **not** launch a miner. Its status says that the engine is not connected.

## Foreground-service type and distribution caveat

The prototype declares Android 14+ `specialUse` with a descriptive manifest property because the current service has no matching purpose-built type. Android documentation says special-use declarations are reviewed in Google Play Console. This declaration is not an assurance of Play approval. Reassess the service type and current distribution policy before release; do not mislabel CPU mining as `dataSync`, `mediaPlayback`, or another unrelated type.

## Integration requirements

1. Build using JDK 17 and Gradle 8.13, or open this project directory in a compatible Android Studio.
2. Call `AndroidMiningService.prepareFromUserAction(activity)` only from a visible UI action after explaining that this prepares telemetry and a notification; it does not start mining.
3. The prototype requires notification permission on Android 13+ before starting the service.
4. Handle Android foreground-service start restrictions and failures on real devices.
5. Revisit the special-use declaration and Play policy before any store submission.

## Safety and integration contract

- This service is not mining consent. The native core must still validate separate explicit per-session mining consent and all configuration before any engine start.
- No JNI bridge, Rust resource-guard call, miner process, pool connection, payout, or earnings calculation is wired into this service.
- Convert `AndroidResourceSample` to Rust `ResourceSample` only through a reviewed JNI boundary. On `ReduceLoad`, lower actual worker count and verify; an XMRig CPU thread hint is not a hard CPU percentage cap. On `Stop`, terminate the engine.
- Call `close()` on telemetry when the service is destroyed. The service already does this.
- Android 9 and older do not expose the public `PowerManager` thermal-status API used here; thermal state remains Unknown. Preserve fail-closed behavior until a verified device-specific implementation exists.
- CPU telemetry is system-wide, not process-only. `/proc/stat` access varies by device/vendor; unavailable readings must not be treated as safe.

## Verification status

An Android Gradle module and CI build job are configured. The first CI run must still pass before claiming compilation success. Physical-device testing, JNI integration, and APK signing/release configuration remain pending.
