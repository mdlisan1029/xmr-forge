# XMR Forge

Open-source, native-first Monero mining platform for Android, Windows and Linux.

> **Current status: working Android miner (v0.2.3), education-first.** The Android app does real Monero pool mining: RandomX light mode (vendored RandomX 1.2.1) + stratum client, wallet validation, pool selection (SupportXMR / Nanopool), thread control, live hashrate and accepted/rejected shares, foreground service with thermal auto-stop, in-app log console and crash-report capture (v0.2.3 replaces all emoji with clean vector line icons; v0.2.2 added a two-tab Mine/Wallet UI with an all-English interface; v0.2.1 fixed an Android 9 start crash). Mining starts only after an explicit tap with your own public wallet address — no hidden mining, no default wallet.
>
> **Honest expectations:** a low-end phone does roughly 20–200 H/s and earns almost nothing (pool payout minimums can take months/years). This project exists to learn how RandomX, stratum and pool mining actually work — building in public, real numbers, honest failures.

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
3. ~~Verified XMRig artifact~~ — done differently: vendored RandomX reference library + own stratum client, no third-party miner binary.
4. Device testing across low-end phones; hashrate/thermal tuning.
5. P2Pool integration, requiring an explicit node setup; never silently fall back to a central pool.
6. Windows/Linux packaging, signing and release verification.

## Third-party software

RandomX 1.2.1 (BSD-3-Clause) is vendored under `platforms/android/app/src/main/cpp/randomx/` with its LICENSE. Monero and P2Pool are separate upstream projects, not bundled.

## License

The repository's own license and third-party licensing strategy will be finalized after compatibility review. Do not assume this project grants rights to redistribute third-party binaries.
