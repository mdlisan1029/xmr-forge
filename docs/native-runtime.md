# Native runtime roadmap

## Runtime split

- **Android:** Kotlin application and foreground service; Rust core is called through a reviewed JNI/NDK boundary. Android thermal and battery state are read through platform APIs.
- **Windows/Linux:** Tauri desktop shell with a Rust process supervisor. The supervisor owns child-process lifecycle and OS resource controls.
- **Shared core:** `native/crates/xmr-forge-core` owns configuration validation and the engine adapter contract.
- **Mining engine:** XMRig is the initial candidate, subject to a separate upstream license, attribution, provenance, and binary-distribution review.
- **P2Pool:** separate integration requiring a compatible Monero node; selecting P2Pool must not silently fall back to a centralized pool.

## Required start sequence

1. User reviews mode, payout address, resource limits, and thermal warning.
2. UI requests a one-time explicit consent for this session.
3. Native core validates consent, address shape, thread count, CPU preference, and mandatory thermal protection.
4. Platform adapter verifies the packaged engine and starts it with an argument allowlist.
5. Adapter streams sanitized telemetry to the local UI.
6. Stop, process crash, critical temperature, or app shutdown triggers process termination and a final state update.

## Trust boundaries

- The website is read-only and never starts a miner.
- The native process is the only authority for mining state and hardware telemetry.
- Wallet receiving address is public payout configuration; seed phrases and private spend/view keys must never be requested.
- Any local IPC endpoint must bind to loopback only and reject remote origins.
- Logs must redact payout addresses by default and never include credentials.

## Next implementation milestones

1. Platform detection and a mock adapter with lifecycle tests. (implemented)
2. Generic process-supervision contract with pinned artifact identity checks and lifecycle tests. (implemented; no OS process backend yet)
3. XMRig provenance/license review and a pinned engine release.
4. Android telemetry source and foreground-service lifecycle/notification skeleton added. Kotlin compilation, manifest/Gradle integration, JNI integration, and device tests remain pending.
5. Desktop process backend with graceful stop, forced-stop timeout, and crash recovery.
6. Pool integration and telemetry parsing.
7. P2Pool setup wizard and node health checks.
