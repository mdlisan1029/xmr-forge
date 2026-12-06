# Android platform adapter

## Current source foundation

- `AndroidResourceTelemetry.kt` reads Android OS thermal status on Android 10 (API 29)+ and aggregate system CPU counters from `/proc/stat`.
- `AndroidMiningService.kt` is a foreground-service lifecycle/notification skeleton. It samples telemetry every 2 seconds and offers a notification stop action.
- The service intentionally does **not** launch a miner. Its status says that the engine is not connected.

## Service integration requirements

1. Add both Kotlin files to a real Android Gradle application module.
2. Declare the service in that app's manifest with `android:exported="false"`.
3. Select and declare a foreground-service type and permissions that are valid for the app's target SDK and distribution channel. Do not copy a generic `dataSync` type for continuous CPU mining. Android 14+ requires an appropriate declared type; special-use declarations have additional platform/policy requirements. Review current Android documentation and store policy before release.
4. Call `AndroidMiningService.prepareFromUserAction(activity)` only from a visible UI action after clearly explaining that this prepares a service and does not start mining.
5. Request notification permission where required (Android 13+). Handle foreground-service start restrictions and failures.
6. Add an explicit UI stop path that sends `ACTION_STOP` to the service.

## Safety and integration contract

- This service is not mining consent. The native core must still validate a separate explicit, per-session mining consent and all configuration before any engine start.
- No JNI bridge, Rust resource-guard call, miner process, pool connection, payout, or earnings calculation is wired into this service.
- Convert `AndroidResourceSample` to Rust `ResourceSample` only through a reviewed JNI boundary. On `ReduceLoad`, lower actual worker count and verify; an XMRig CPU thread hint is not a hard CPU percentage cap. On `Stop`, terminate the engine.
- Call `close()` on telemetry when the service is destroyed. The service already does this.
- Android 9 and older do not expose the public `PowerManager` thermal-status API used here; thermal state remains Unknown. Preserve fail-closed behavior until a verified device-specific implementation exists.
- CPU telemetry is system-wide, not process-only. `/proc/stat` access varies by device/vendor; unavailable readings must not be treated as safe.

## Verification status

Source files have been added, but this directory is not yet a complete Gradle application: no Android manifest, Gradle wrapper, app build configuration, or SDK/NDK setup exists here. Kotlin compilation and physical-device testing have not been performed. Do not distribute an APK based on this source alone.
