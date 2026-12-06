# Security

1. Never collect wallet seed phrases, private spend keys or private view keys.
2. Do not embed a privileged mining API in the public website.
3. Future local APIs must bind to 127.0.0.1 and authenticate every request.
4. Do not expose arbitrary command execution or arbitrary XMRig configuration through an unauthenticated endpoint.
5. Validate pool endpoints and use TLS where supported.
6. Verify native binaries using trusted release provenance, checksums and signatures.
7. Mining is opt-in, visible and off by default.
8. Stop or throttle mining when native thermal safeguards require it.
9. Do not disguise mining as another process or persist it without user consent.
10. Clearly distinguish estimates from confirmed pool payouts.

The current website does not mine, store wallet data or connect to a native engine.
