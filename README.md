# XMR Forge

Open-source, native-first Monero mining platform for Android, Windows and Linux.

> **Current status: Android miner source updated to v0.3.0; CI and real-device verification are still required.** The Android app uses RandomX light mode (vendored RandomX 1.2.1) and a Kotlin Stratum client. v0.2.5 adds RAM-aware worker limits and the XMR Forge mining emblem; v0.2.4 added explicit direct sockets (no system proxy), Nanopool TLS endpoints, sequential pool failover, session-aware reconnect workers, and a worker cap estimated from currently available RAM, reserving 512 MiB for Android/apps and budgeting about 320 MiB per worker (maximum 8). Mining starts only after an explicit tap with your own public wallet address — no hidden mining, no default wallet. Do not treat a successful build or a “connected” label as proof of accepted shares; verify accepted shares on the selected pool. The Android Wallet tab now has a read-only Kryptex XMR API integration for confirmed/unconfirmed balance, paid/unpaid totals, payout threshold and recent payouts. API refreshes on demand and every 60 seconds while the Wallet tab is visible. The app checks the actual connected pool and suppresses Kryptex figures if mining is connected elsewhere. SupportXMR and Nanopool remain dashboard-only until their own API response schemas are verified.
>
> **Honest expectations:** hashrate and payout depend on the exact CPU, device cooling, worker count, pool scheme, network difficulty and fees. Do not rely on generic phone hashrate or earnings estimates. This project exists to learn how RandomX, stratum and pool mining actually work — building in public, real numbers, honest failures.

## Wallet API scope

- Kryptex only: `GET /xmr/api/v1/miner/balance/{address}`, `GET /xmr/api/v1/miner/payouts/{address}/stats`, and `GET /xmr/api/v1/miner/payouts/{address}`.
- Public, read-only endpoints; no API key, seed phrase, or private key is requested.
- Missing API fields remain unavailable; the app does not invent totals. A payout-history failure does not erase a successfully fetched balance.
- The UI refreshes when opened, when the address/pool changes, manually, and every 60 seconds while visible.
- Live figures are hidden if the miner reports a different active pool. Other pools are not queried by this adapter.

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

## Android mining and safety status

The Android foreground service starts the Kotlin `MinerEngine` only after an explicit user action. The engine opens pool sockets directly, uses the JNI RandomX light-mode implementation, and reports connection state separately from mining state. The service estimates a worker cap from currently available RAM, reserves 512 MiB for Android/apps, budgets about 320 MiB per worker, and caps at 8 workers. This is a conservative heuristic, not a guarantee against native allocation failure.

Android 10+ devices may expose the platform thermal-status API. Android 9 does not; v0.2.4 therefore also reads the sticky battery-temperature broadcast and stops at 45 C when that reading is available. Battery temperature is only a conservative proxy, not CPU junction temperature. If the device does not expose it, the user must monitor heat and stop manually. The separate Rust `ResourceGuard` contracts are not yet the enforcement path for this Kotlin miner.

Pool endpoints are provider-controlled and may change. Nanopool's published XMR endpoints are TCP 10300 and TLS 10343; its published requirements list 8 GB RAM, so low-memory phones may not be suitable even though this app uses RandomX light mode. Kryptex publishes a Singapore endpoint; availability and account/payout terms should be checked with the provider.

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
