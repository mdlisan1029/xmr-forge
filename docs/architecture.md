# Architecture

## Phase 1 boundary
The website is a dashboard and project portal. It does not execute mining or launch external processes.

## Planned runtime
- Android: Kotlin application + Android NDK native engine integration.
- Windows/Linux: Tauri desktop application with a controlled native process adapter.
- Mining engine: XMRig, subject to upstream license and distribution review.
- Decentralized mode: P2Pool, with a Monero node requirement.
- UI: shared design language; native applications own privileged operations.

## Safety boundaries
- No browser mining.
- Mining disabled by default.
- Explicit consent for every start.
- Resource limits and thermal safeguards enforced by native code.
- Local control endpoint bound to loopback only.
