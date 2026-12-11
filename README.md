# Outer Sonic for Android

**Outer Sonic** is an Android-first audio enhancement platform focused on reliable audio processing, device-aware sound profiles, and a premium listening experience.

## Product direction

- **Brand:** Outer Sonic, using the approved Sonic Core master logo.
- **Visual identity:** dark black/graphite surfaces with electric cyan, turquoise, and cool-white accents.
- **First platform:** Android.
- **Architecture:** Internal Player + Adaptive Integration + modular DSP engine.
- **Priority:** balanced quality, stability, performance, and compatibility.
- **Normal use:** no root, ADB, or Shizuku requirement.
- **Operating principle:** a feature must not be shown as active unless its processing path is verified.

## Planned capabilities

- Internal playback for supported local audio, video, and compatible online media.
- A modular audio engine with 10-band EQ, bass, treble, vocal/clarity processing, dynamics control, limiter, clipping protection, and bypass.
- Presets and device-aware recommendations through AI Pickup.
- Premium OS Virtual Surround spatial processing.
- Best-effort integration with supported external audio sessions and compatible hardware.
- Device profiles for phone speakers, wired headsets, Bluetooth headsets/TWS, Bluetooth speakers, USB audio, car audio, and professional sound-system workflows.
- Offline-first operation, with optional accounts and cloud sync for features that require them.
- Free and Premium product tiers.

These are product targets, not claims that every feature is already implemented or that every Android device or third-party app can expose its audio to Outer Sonic.

## Repository status

This repository has been connected and the initial product/engineering documentation is being established. Implementation, automated test coverage, and release artifacts will be added in stages. A feature is considered complete only when its acceptance criteria and relevant tests pass.

## Project structure (target)

- `app/` — Android application and composition root
- `core/audio/` — audio routing and playback integration contracts
- `core/dsp/` — DSP interfaces and processing utilities
- `core/device/` — output-device detection and profiles
- `core/data/` — local persistence and repositories
- `feature/` — UI features
- `native/` — optional native audio implementation, justified by profiling
- `backend/` — optional cloud service contracts and deployment assets
- `docs/` — product, architecture, privacy, and testing documentation
- `tests/` — DSP fixtures, integration tests, and test data

## Current documents

- [Product requirements](docs/product-requirements.md)
- [Technical architecture](docs/technical-architecture.md)
- [Quality and test strategy](docs/quality-and-test-strategy.md)
- [Development roadmap](docs/development-roadmap.md)

## Important engineering constraints

1. Android does not provide a universal, guaranteed system-wide audio-effect path to ordinary third-party apps. External-app processing is capability- and device-dependent.
2. Internal Player processing is the primary path where Outer Sonic can control the media pipeline.
3. DRM-protected services, voice-call paths, and third-party applications may restrict capture or processing. No bypass or unsupported interception will be implemented.
4. Digital signal tests can verify DSP behavior, but cannot fully model the acoustic response of every physical speaker, headset, Bluetooth codec, or room.
5. The approved user-provided logo is the brand master. Do not redraw or replace it without approval.

## Development status

**Stage:** repository foundation and specification.

No production-ready APK is claimed by this initial documentation commit.
