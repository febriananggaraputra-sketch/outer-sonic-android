# Outer Sonic — Development Roadmap

This roadmap is stage-gated. A stage is not considered complete because screens or placeholder classes exist; its exit criteria must pass.

## Stage 0 — Product baseline and repository foundation
**Deliverables**
- Product requirements.
- Technical architecture.
- Quality/test strategy.
- Repository conventions and decision records.
- Approved logo and visual asset inventory.

**Exit criteria**
- Scope and out-of-scope items are documented.
- No universal external-audio processing claim is made.
- Android-first release boundaries are agreed.

## Stage 1 — Android project skeleton
**Deliverables**
- Kotlin/Gradle Android application.
- Jetpack Compose theme based on the approved palette.
- Basic navigation and application lifecycle.
- Module boundaries introduced only when implementation needs them.
- Debug build in CI.

**Exit criteria**
- Clean build on CI.
- App installs and opens in an Android emulator.
- No production feature is represented as functional before implementation.

## Stage 2 — Internal Player
**Deliverables**
- Media3 playback foundation.
- Local audio playback.
- Playback controls, queue/playlist, audio focus, and lifecycle.
- Supported local video playback and sync validation.
- Compatible online source support where permitted.

**Exit criteria**
- Automated playback journey passes.
- Error and unsupported-format handling works.
- Playback lifecycle and audio focus are validated.

## Stage 3 — Core DSP
**Deliverables**
- DSP contract and reference test harness.
- 10-band equalizer.
- Bass, treble, vocal/clarity controls.
- Gain staging, limiter, clipping protection, bypass.
- Native implementation only if required by profiling and API needs.

**Exit criteria**
- DSP signal tests meet documented tolerances.
- No invalid numerical output.
- Sustained processing tests pass.
- Internal Player integration is verified.

## Stage 4 — Presets and device intelligence
**Deliverables**
- Preset library and local persistence.
- Output device detection.
- Device family profiles and generic fallback.
- Device route-change handling.
- AI Pickup baseline recommendations.

**Exit criteria**
- Presets persist and restore correctly.
- Unknown devices are handled safely.
- Recommendations identify their confidence/source.
- No unsupported acoustic claims.

## Stage 5 — Adaptive Integration
**Deliverables**
- External audio capability detection.
- Supported Android audio-effect adapters.
- Compatibility Center and truthful status reporting.
- Device/app/OS compatibility test matrix.

**Exit criteria**
- Processing status is verifiable.
- Unavailable and unknown states are handled.
- No hidden capture, permission bypass, or universal compatibility claim.

## Stage 6 — OS Virtual Surround
**Deliverables**
- Spatial DSP design.
- HRTF/spatial processing prototype.
- Headphone profile support.
- Quality, artifact, CPU, and latency testing.

**Exit criteria**
- Controlled A/B tests show intended behavior.
- Speech/detail integrity is reviewed.
- Feature works only on validated supported paths.

## Stage 7 — AI advanced, account, cloud, and monetization
**Deliverables**
- AI assistant and advanced recommendation flow.
- Optional account.
- Preset/profile sync and backup.
- Subscription entitlement and purchase restoration.
- Free-tier ad policy implementation, without interrupting playback.

**Exit criteria**
- Offline core remains functional.
- Account/data deletion and privacy flows are implemented.
- Entitlement tests pass.
- No ad plays over active listening.

## Stage 8 — Professional sound-system capabilities
**Deliverables**
- Advanced parametric EQ.
- Measurement and spectrum tools.
- Supported crossover/limiter/delay features.
- External DSP bridge for documented hardware protocols.
- Professional profiles for car, PA, event, concert, club, and related systems.

**Exit criteria**
- Each supported external hardware path is individually tested.
- Safety limits and hardware requirements are documented.
- No generic phone-only claim of universal PA calibration.

## Stage 9 — Release validation and handoff
**Deliverables**
- Emulator and cloud device test reports.
- DSP regression report.
- Physical-device verification notes.
- Signed APK and AAB.
- Privacy policy, terms, release notes, and installation guide.

**Exit criteria**
- All release gates in the quality strategy pass.
- Known limitations are disclosed.
- Installation and first-run flows are verified.
