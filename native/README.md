# Native runtime

This workspace contains the platform-independent Rust core for XMR Forge.

## Current scope

- Validates explicit user consent before every start.
- Validates thread count against detected logical cores.
- Validates Monero Base58 block decoding, Keccak-256 checksum, standard/integrated/subaddress payload lengths, and Mainnet/Testnet/Stagenet address prefixes before accepting a payout address.
- Validates pool endpoints as explicit `stratum+tcp://` or `stratum+ssl://` URLs with a hostname and port; credentials, paths, query strings, and fragments are rejected.
- Requires a CPU preference between 10% and 100%.
- Makes thermal protection mandatory.\n- Adds a platform-neutral resource policy that evaluates real CPU telemetry and OS/hardware thermal states; critical/shutdown states stop mining, serious states request load reduction, and unavailable thermal telemetry fails closed. The policy is pure and tested; platform sensor adapters and actual load enforcement are not implemented yet.
- Accepts only a public payout address; private keys and seed phrases are out of scope.
- Defines a platform adapter contract for engine status, start, and stop.
- Adds a generic process-supervision boundary that requires pinned artifact identity verification before launch, tracks process handles, detects exits, and delegates termination to a platform backend.
- Adds a streaming SHA-256 file verifier that checks a locally configured executable against the app-pinned digest before it can be passed to the supervisor.
- Adds a shell-free XMRig argv builder for explicit Pool mode, with separate arguments for endpoint, public payout address, thread count, and XMRig's advisory CPU-thread hint. P2Pool is rejected rather than silently falling back to a pool.
- Adds a desktop-oriented `NativeProcessController` that launches the verified executable directly (no shell), owns child-process handles, and polls exit status.
- Unix process stop now sends SIGINT to the direct child, waits up to two seconds, then force-kills and reaps it if needed. Non-Unix builds still use force-kill; graceful Windows CTRL_BREAK/Job Object handling remains future work.

## Not implemented yet

The address validator checks encoding, checksum, format, and network prefix; it does not prove ownership or whether an address is spendable. There is no bundled XMRig binary, Android foreground service/JNI integration, Tauri desktop shell, pool connection, or P2Pool node integration. An Android Kotlin telemetry source now reads OS thermal status and system CPU counters, but it has not yet been compiled in an Android app or tested on devices. The process controller is a low-level building block; it is not yet wired to a user-facing engine or shipped app. XMRig's CPU-thread hint is advisory, not a hard CPU percentage cap. Exact thread count is passed separately, while hard CPU quotas and actual thermal enforcement remain platform-adapter work. The new resource policy only evaluates telemetry supplied by an adapter; it does not read sensors or control miner threads itself. The controller clears inherited environment variables and redirects standard streams to null; production packaging must test any required shared-library/runtime dependencies.

## Test

From the repository root, with Rust/Cargo installed:

```sh
cd native
cargo test --workspace
```

## Integration rules

1. Verify upstream engine provenance, version, signature/checksum, and license before packaging.
2. Do not download and execute arbitrary binaries at runtime.
3. Keep control APIs bound to loopback and authenticate local clients.
4. Keep mining off by default and require an explicit, visible start action.
5. Stop mining on critical thermal state, app shutdown, or explicit user stop.
6. Do not expose wallet secrets to the web dashboard or remote backend.
