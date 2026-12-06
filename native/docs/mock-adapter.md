# Native mock adapter

The `MockEngine` is an in-memory lifecycle simulator for UI development and
automated tests. It is not a miner and must not be presented as one.

It can transition between `Stopped` and `Running` after validating the same
configuration contract used by future native adapters. It does not spawn
processes, perform hashing, connect to a pool, or fabricate hashrate, CPU,
temperature, or share statistics.

A production adapter must replace this implementation and separately prove
binary provenance, argument safety, process termination, thermal handling,
and platform-specific resource enforcement.
