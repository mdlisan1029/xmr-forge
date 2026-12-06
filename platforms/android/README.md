# Android platform adapter

## Android app foundation

This directory contains a minimal Android Gradle application:

- Android Gradle Plugin 8.13.2, Gradle 8.13, Kotlin 2.2.20, JDK 17.
- Compile/target SDK 35; minimum SDK 26 (Android 8.0).
- `MainActivity.kt` provides a minimal launcher with explicit prepare/stop controls.
- `AndroidResourceTelemetry.kt` reads Android OS thermal status on Android 10 (API 29)+ and aggregate system CPU counters from `/proc/stat`.
- `NativeResourceGuard.kt` loads the Rust JNI library and maps native decision codes. Missing library or JNI failure maps to STOP.
- `AndroidMiningService.kt` is a foreground-service lifecycle/notification skeleton. It samples telemetry every 2 seconds and displays the Rust safety-policy decision.

The service intentionally does **not** launch, throttle or terminate a miner. Its status says that the engine is not connected.

## Rust JNI bridge

The JNI implementation lives in `native/crates/xmr-forge-android-bridge` and calls the platform-neutral `xmr-forge-core::ResourceGuard`.

The integer contract is:

| Code | Meaning |
| --- | --- |
| 0 | Continue |
| 1–3 | Reduce load (CPU limit, missing CPU sample, serious thermal state) |
| 10 | Stop: critical thermal state |
| 11 | Stop: thermal shutdown |
| 12 | Stop: thermal telemetry unavailable |
| 13 | Stop: invalid CPU telemetry |
| 14 | Stop: invalid CPU limit |
| 15 | Stop: bridge error/panic |
| 16 | Stop: native library unavailable |

Thermal input codes are Normal=0, Serious=1, Critical=2, Shutdown=3, Unknown=4. Unknown values map to Unknown. The JNI boundary is not a miner-control mechanism; a future engine supervisor must enforce ReduceLoad and Stop decisions against the actual process before mining can be enabled.

The Android CI job builds JNI libraries for ARM64, ARMv7 and x86_64 using Android NDK 27.2.12479018 and cargo-ndk 3.5.4, then assembles the debug APK. This does not replace real-device testing.

## Foreground-service type and distribution caveat

The prototype declares Android 14+ `specialUse` with a descriptive manifest property because the current service has no matching purpose-built type. Android documentation says special-use declarations are reviewed in Google Play Console. This declaration is not an assurance of Play approval. Reassess the service type and current distribution policy before release; do not mislabel CPU mining as `dataSync`, `mediaPlayback`, or another unrelated type.

## Integration requirements

1. Build using JDK 17 and Gradle 8.13, or open this project directory in a compatible Android Studio.
2. The CI workflow builds the JNI libraries into `app/src/main/jniLibs` before assembling the APK. A local build must do the equivalent NDK/cargo-ndk build first.
3. Call `AndroidMiningService.prepareFromUserAction(activity)` only from a visible UI action after explaining that this prepares telemetry and a notification; it does not start mining.
4. The prototype requires notification permission on Android 13+ before starting the service.
5. Handle Android foreground-service start restrictions and failures on real devices.
6. Revisit the special-use declaration and Play policy before any store submission.

## Safety requirements and limitations

- This service preparation is not mining consent. A separate explicit per-session consent flow and validated configuration are mandatory before any engine start.
- No XMRig process, pool connection, payout, earnings calculation, or real hashrate is integrated.
- Current JNI integration evaluates policy and displays the result only. It does not apply worker throttling or process termination.
- A future supervisor must reduce actual worker count on ReduceLoad and terminate the process on Stop. An XMRig CPU thread hint is not a hard CPU percentage cap.
- Android 9 and older do not expose the public `PowerManager` thermal-status API used here; thermal state remains Unknown and the Rust guard returns STOP. Do not bypass this protection using an unverified generic sysfs path.
- CPU telemetry is system-wide, not process-only. `/proc/stat` access varies by device/vendor; unavailable readings must not be treated as safe.
- The temporary service display evaluates a 80% CPU policy value; persisted user settings are not yet connected.
- Physical-device testing, JNI runtime verification, APK signing and release configuration remain pending.
