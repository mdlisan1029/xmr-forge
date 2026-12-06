# XMR Forge

Open-source, native-first Monero mining platform for Android, Windows and Linux.

> **Current status: Phase 1 — website foundation.** This repository does not yet contain a mining engine or a native application. The website is a dashboard and project portal only. It does not mine cryptocurrency.

## Project principles

- Native mining only; no browser-based or hidden mining.
- Mining is OFF by default and requires explicit user action in a native app.
- XMRig is the planned mining engine; P2Pool is a planned decentralized mining mode.
- Never request or store wallet seed phrases or private spend keys.
- Show real mining metrics only when connected to a verified native engine. Demo states must be labelled.
- Keep local mining control local-first; do not expose engine control endpoints to the public internet.

## Repository layout

- `apps/web` — Next.js website and dashboard.
- `packages/shared-types` — shared TypeScript contracts.
- `docs` — architecture, security and development notes.

## Development

Requirements: Node.js 20.9+ and npm 10+.

```bash
npm install
npm run dev
```

Open http://localhost:3000.

Useful commands:

```bash
npm run lint
npm run typecheck
npm run build
```

## Roadmap

1. Phase 1: website foundation, dashboard UI and shared contracts.
2. Phase 2: XMRig integration and verified local API, initially on Windows.
3. Phase 3: Android native service and ARM64 engine integration.
4. Phase 4: P2Pool integration and Linux packaging.

## Third-party software

XMRig, Monero and P2Pool are separate upstream projects. They are not bundled in this Phase 1 website. Any future distribution must preserve each project's license, notices and source-code obligations.

## License

The repository's own license and third-party licensing strategy will be finalized after compatibility review. Do not assume this project grants rights to redistribute third-party binaries.
