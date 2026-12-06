# XMR Forge

Open-source, native-first Monero mining platform for Android, Windows and Linux.

> **Current status: early native safety foundation.** The website is a dashboard and project portal only. An Android app shell, Rust safety core and a JNI telemetry-policy bridge are under development. There is still no integrated mining engine, no pool connection and no generated mining income.

## Project principles

- Native mining only; no browser-based or hidden mining.
- Mining is OFF by default and requires explicit per-session consent in a native app.
- XMRig is a planned mining engine; P2Pool is a planned decentralized mining mode.
- Never request or store wallet seed phrases or private spend keys.
- Show real mining metrics only when connected to a verified native engine. Demo states must be labelled.
- Keep local mining control local-first; do not expose engine control endpoints to the public internet.
- Missing or invalid safety telemetry must fail closed.

## Repository layout

- `apps/web` — Next.js website and dashboard.
- `packages/shared-types` — shared TypeScript contracts.
- `native/crates/xmr-forge-core` — platform-neutral configuration, process, artifact and resource-safety contracts.
- `native/crates/xmr-forge-android-bridge` — Android JNI boundary for Rust resource-policy evaluation.
- `platforms/android` — Android application shell, foreground-service lifecycle and telemetry adapter.
- `docs` — architecture, security and development notes.

## Development

Requirements: Node.js 20.9+ and npm 10+ for the website; JDK 17 and Gradle 8.13 for Android. Android native-library builds additionally require the Android NDK, Rust Android targets and `cargo-ndk`.

Website:

```bash
npm install
npm run dev
```

Open http://localhost:3000.

Useful web commands:

```bash
npm run lint
npm run typecheck
npm run build
```

Rust workspace tests:

```bash
cargo test --workspace --manifest-path native/Cargo.toml
```

## Safety integration status

The Android service samples system CPU and Android thermal telemetry, then passes the sample through the Rust `ResourceGuard` via JNI. This is policy evaluation only: it does not throttle CPU, launch a miner, or stop a miner process. The current service has no miner to control. Android versions without a supported thermal signal (including Android 9) return a STOP decision. Missing JNI libraries also return STOP.

## Roadmap

1. Website foundation and shared contracts.
2. Native Android safety-policy integration and verified device testing.
3. Verified XMRig artifact acquisition and process lifecycle, initially on a supported desktop platform.
4. Android native engine integration only after thermal, resource, consent and process controls are verified.
5. P2Pool integration, requiring an explicit node setup; never silently fall back to a central pool.
6. Windows/Linux packaging, signing and release verification.

## Third-party software

XMRig, Monero and P2Pool are separate upstream projects. They are not bundled in the current application. Any future distribution must preserve each project's license, notices and source-code obligations.

## License

The repository's own license and third-party licensing strategy will be finalized after compatibility review. Do not assume this project grants rights to redistribute third-party binaries.
