# Outer Sonic — Development Roadmap

This roadmap is stage-gated. A stage is not complete because screens or placeholder classes exist; its exit criteria must pass.

## Stage 0 — Product baseline and repository foundation
**Deliverables:** requirements, architecture, quality strategy, repository conventions, ADRs, approved logo and visual assets.

**Exit criteria:** scope is documented, no universal external-audio claim is made, and Android-first boundaries are agreed.

## Stage 1 — Android project skeleton
**Status:** Kotlin/Gradle Android app, Jetpack Compose theme, Home, Player, Device Center, output inventory and CI build exist. Physical installation checks remain.

## Stage 2 — Internal Player
**Status:** Media3 playback, local audio/video, compatible direct media URLs, controls and playback service exist. Physical playback, formats and lifecycle acceptance remain.

## Stage 3 — Core DSP
**Status:** PCM16 graphic EQ, tone stages, gain staging, five-band parametric EQ, limiter and deterministic signal tests exist. Physical latency, acoustic quality and sustained playback remain.

## Stage 4 — Presets and device intelligence
**Status:** Android output inventory, conservative on-device recommendations, local profile persistence and Personal Presets exist. Real Android persistence and physical route/profile behavior remain.

## Stage 5 — Adaptive Integration

**Global Output EQ compatibility experiment — 16 December 2026:** reference research records why Poweramp Equalizer combines cooperative per-player sessions with limited Global Output, and why its Advanced Player Tracking path uses ADB; Wavelet documents Legacy mode as manufacturer-dependent. Outer Sonic now has a separate opt-in public `Equalizer(0, 0)` experiment without ADB/root/Shizuku. It queries native band centers/ranges, maps preset curves to device bands, records control loss, and restores original system EQ values on bypass/release when control remains available. Android deprecates session-0 insert effects; OEM/firmware and direct/offload route behavior vary. CI verifies code and API lifecycle only. Acquiring effect control/readback is not proof of third-party processing. Spotify/YouTube support remains pending physical A/B on the user's device and each output route. See [Cross-app Equalizer Architecture Review](cross-app-equalizer-architecture.md).

**Non-goals:** no session-ID scraping, hidden API, ADB, Shizuku, root, app patching, playback capture/re-injection or universal compatibility claims.

## Stage 6 — OS ULTRA spatial research
**Deliverables:** safe stereo renderer research, HRTF data provenance, latency/phase/mono tests and physical listening validation.

**Status:** no HRTF/Dolby Atmos/multichannel equivalence claim.

## Stage 7 — AI advanced, account, cloud and monetization
**Deliverables:** optional account, privacy/data deletion, cloud sync, billing and entitlement verification.

**Status:** login/cloud/billing are not implemented.

## Stage 8 — Advanced DSP and external bridge
**Deliverables:** advanced DSP and OEM-supported integrations only where supported by public SDK and validated per-device contracts.

## Stage 9 — Release validation
**Deliverables:** release signing, privacy/terms, performance and compatibility gates, and physical test matrix.
