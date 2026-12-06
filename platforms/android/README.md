# Android platform adapter

## Current implementation

AndroidResourceTelemetry.kt provides Kotlin telemetry:

- Reads Android OS thermal status on Android 10 (API 29) and newer.
- Maps moderate/severe to load reduction, critical/emergency to stop, and shutdown to stop.
- Reads aggregate system CPU counters from /proc/stat and calculates utilization from consecutive snapshots.
- Returns null until two valid CPU samples exist or if procfs cannot be read.
- Returns thermal Unknown on older Android versions or if PowerManager is unavailable.

## Integration contract

- Own one instance from the Android foreground service and call sample() periodically (initially every 2 seconds).
- Convert AndroidResourceSample to Rust ResourceSample through a reviewed JNI boundary.
- Feed the sample into ResourceGuard::evaluate.
- On ReduceLoad, lower miner thread count and verify with a later sample. XMRig's CPU thread hint is not a hard CPU percentage cap.
- On Stop, stop the miner and report the reason to the UI.
- Call close() when the service is destroyed.

## Limitations

This adapter measures only; it does not throttle or stop a miner. It has not been compiled inside an Android Gradle application or tested on physical devices. Android thermal status is a coarse OS state, not a temperature reading in degrees Celsius. /proc/stat access varies by device/vendor. If telemetry is unavailable, preserve fail-closed behavior. A production foreground service, JNI bridge, lifecycle handling, and device testing remain required.
