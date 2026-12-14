# Outer Sonic — Development Roadmap

This roadmap is stage-gated. A stage is not considered complete because screens or placeholder classes exist; its exit criteria must pass.

## Stage 0 — Product baseline and repository foundation
**Deliverables**
- Product requirements, technical architecture, quality/test strategy.
- Repository conventions and decision records.
- Approved logo and visual asset inventory.

**Exit criteria**
- Scope and out-of-scope items are documented.
- No universal external-audio processing claim is made.
- Android-first release boundaries are agreed.

## Stage 1 — Android project skeleton
**Deliverables**
- Kotlin/Gradle Android application.
- Jetpack Compose theme, Home, Player, and Device Center navigation.
- Android output inventory and CI debug build.

**Status:** implementation exists; earlier foundation CI passed. Physical installation checks remain.

## Stage 2 — Internal Player
**Deliverables**
- Media3 playback foundation and MediaSession background service.
- Local audio/video selection and compatible direct media URLs.
- Playback controls, audio focus handling, and lifecycle handling.

**Status:** implementation exists. Physical-device playback, format coverage, and lifecycle acceptance checks remain.

## Stage 3 — Core DSP
**Deliverables**
- 10-band peaking EQ.
- Bass low-shelf, Vocal presence, and Treble high-shelf processors.
- PCM bypass, output soft clipping, presets, and deterministic signal tests.

**Status:** PCM16 graphic EQ, tone stages, gain staging, and five-band parametric EQ are implemented in the active feature branch with automated DSP tests. Physical-device latency, acoustic quality, and sustained playback tests remain.

**Limitations:** the current processor accepts PCM16 and is wired to the Internal Player. It does not claim system-wide processing or guaranteed effect on passthrough/unsupported formats.

## Stage 4 — Presets and device intelligence
**Deliverables**
- Output device detection.
- Device-family recommendations and generic neutral fallback.
- AI Pickup v1 local profile recommender.
- Profile persistence, custom profiles, and route-change handling.

**Status:** Android output inventory, conservative on-device recommendations, local per-output profile persistence, and AudioTrack route observation are implemented in the active feature branch. When one available output uniquely matches the reported AudioTrack route, AI Pickup selects that output as its recommendation target; it does not automatically apply a profile. Personal Presets also support local save/apply/rename/duplicate/favorite/categorize/delete (up to 50 entries). Real Android SharedPreferences persistence and physical route/profile behavior still need device smoke testing.

**Exit criteria**
- Presets persist and restore correctly.
- Unknown devices are handled safely.
- Recommendations identify the metadata used and disclose uncertainty.
- No unsupported acoustic calibration claims.
- Physical tests include phone speaker, wired headphones, Bluetooth earbuds/TWS (including AirPods Pro), Bluetooth speakers, and USB DAC.

## Cross-cutting UX track — Sound Studio workspaces (Issue #7)

**Status:** The Internal Player screen now has four focused in-screen workspaces: Player, Sound, Presets, and Tools. Each workspace groups the controls that belong together, and the 48 dp navigation buttons keep the sections directly reachable. Playback, Media3 observation, and parent-level DSP state remain alive while switching workspaces.

**Validation added:** a Compose instrumented journey test selects Player, Sound, Presets, and Tools and verifies selected-tab semantics on an API 35 Android emulator in CI. Switching workspaces also resets the scroll position to the top.

**Still required:** manual TalkBack and dynamic-type checks, landscape/compact-screen validation, broader performance/accessibility checks, and physical-device playback/listening. This UI milestone is not a release gate pass.

## Stage 5 — Adaptive Integration

**System Audio FX scope:** tracked in [Issue #8](https://github.com/0utershouse-id/outer-sonic-android/issues/8) and governed by [ADR 0002](adr/0002-external-audio-effects.md). Read-only platform effect inventory and a pure Kotlin direct/OEM sender-validation prototype are complete. Current AOSP uses a separate system AudioService/MusicFxHelper forwarding path: it selects the first matching manifest receiver, forwards the source package/session metadata, and has MusicFX-specific keep-alive assumptions. No production receiver is registered.

**Debug discovery and permission harness:** the debug source set contains an exported manifest probe that is disabled by default and declares the candidate `MODIFY_DEFAULT_AUDIO_EFFECTS` receiver permission. Only the debug manifest declares narrow OPEN/CLOSE intent visibility queries. On the API 35 QPR2 CI image, CI #94's app-visible `queryBroadcastReceivers()` results included the enabled probe at index 1, after MusicFX at index 0, for both OPEN and CLOSE. This is an image-specific app-query observation, not proof of privileged system-server selection. CI #105 passed the isolated-sender direct-permission test: the test enables/restores only the Outer Sonic-owned probe, attempts a package-targeted synthetic OPEN from an isolated UID, and observes a `SecurityException` with no probe event. It does not send an un-targeted event through AOSP's forwarder or create effects. CI #104 exposed that Android rejects shell attempts to disable or restore the installed MusicFX component; that unsafe test setup has been removed. The harness must not mutate another installed/system package.

**Next gated work**
1. Build/use a controlled AOSP system image with receiver selection configured at image-build time, then observe actual framework-forwarded OPEN/CLOSE delivery and record the sender/source-metadata trust boundary. Do not try to force receiver order by changing MusicFX at runtime.
2. Separately verify receiver-permission enforcement on the framework-forwarded hop. App-visible candidate order is not system-server selection; positive filter priorities above zero are capped for non-privileged apps.
3. Define an explicit user-choice/opt-in strategy that does not silently replace the user's existing EQ.
4. Define a separate user-visible service-lifetime design; do not repurpose the Media3 `mediaPlayback` service.
5. Only then evaluate session-scoped effect creation, native band mapping, effect ownership, and signal-path verification.

**Deliverables**
- External audio capability detection.
- Authenticated direct/OEM source-app event handling plus a separately modeled AOSP framework-forwarded event path.
- Supported Android audio-effect adapters and compliant service lifecycle.
- Compatibility Center and truthful status reporting.
- Device/app/OS compatibility test matrix.

**Exit criteria**
- Processing status is verifiable.
- Unavailable and unknown states are handled.
- Unauthenticated direct events are rejected; framework-forwarded events disclose their weaker original-source identity boundary.
- Receiver registration cannot silently hijack another EQ panel.
- No broad installed-app inventory permission, hidden capture, permission bypass, or universal compatibility claim.

## Stage 6 — OS Virtual Surround
**Deliverables**
- Spatial DSP design and HRTF/spatial processing prototype.
- Headphone profile support.
- Quality, artifact, CPU, and latency testing.

**Exit criteria**
- Controlled A/B tests show intended behavior.
- Speech/detail integrity is reviewed.
- Feature works only on validated supported paths.

## Stage 7 — AI advanced, account, cloud, and monetization
**Deliverables**
- Advanced AI assistant and recommendations.
- Optional account, profile sync, and backup.
- Subscription entitlement and purchase restoration.
- Free-tier ad policy without interrupting playback.

**Exit criteria**
- Offline core remains functional.
- Account/data deletion and privacy flows are implemented.
- Entitlement tests pass.
- No ad plays over active listening.

## Stage 8 — Professional sound-system capabilities
**Deliverables**
- Advanced parametric EQ, measurement, and spectrum tools.
- Supported crossover/limiter/delay features.
- External DSP bridge for documented hardware protocols.
- Professional profiles for car, PA, event, concert, and club systems.

**Exit criteria**
- Each supported external hardware path is individually tested.
- Safety limits and hardware requirements are documented.
- No generic phone-only claim of universal PA calibration.

## Stage 9 — Release validation and handoff
**Deliverables**
- Emulator and cloud device test reports.
- DSP regression report and physical-device verification notes.
- Signed APK and AAB.
- Privacy policy, terms, release notes, and installation guide.

**Exit criteria**
- All release gates in the quality strategy pass.
- Known limitations are disclosed.
- Installation and first-run flows are verified.
