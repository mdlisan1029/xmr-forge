# Native runtime

This workspace contains the platform-independent Rust core for XMR Forge.

## Current scope

- Validates explicit user consent before every start.
- Validates thread count against detected logical cores.
- Requires a CPU preference between 10% and 100%.
- Makes thermal protection mandatory.
- Accepts only a public payout address; private keys and seed phrases are out of scope.
- Defines a platform adapter contract for engine status, start, and stop.
- Adds a generic process-supervision boundary that requires pinned artifact identity verification before launch, tracks process handles, detects exits, and delegates termination to a platform backend.
- Adds a streaming SHA-256 file verifier that checks a locally configured executable against the app-pinned digest before it can be passed to the supervisor.
- Adds a shell-free XMRig argv builder for explicit Pool mode, with separate arguments for endpoint, public payout address, thread count, and XMRig's CPU-thread hint. P2Pool is rejected rather than silently falling back to a pool.

## Not implemented yet

There is no XMRig binary, OS process launcher, Android foreground service, Tauri desktop shell, pool connection, or P2Pool node integration in this commit. The argv builder only describes a future command; it does not execute it. XMRig's CPU-thread hint is advisory, not a hard CPU percentage cap. Exact thread count is passed separately, while hard CPU and thermal enforcement remain platform-adapter work.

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
