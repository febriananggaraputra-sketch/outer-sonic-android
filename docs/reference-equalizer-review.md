# Outer Sonic — Reference Equalizer Engineering Review

**Reviewed:** 15 December 2026  
**Purpose:** learn from existing Android equalizers without copying their source code, proprietary assets, brand identity or preset values.  
**Tracking:** [Issue #8 — System Audio FX](https://github.com/0utershouse-id/outer-sonic-android/issues/8), [Issue #3 — Audio Engine v2](https://github.com/0utershouse-id/outer-sonic-android/issues/3), [Issue #4 — Preset Studio](https://github.com/0utershouse-id/outer-sonic-android/issues/4), [Issue #6 — OS ULTRA](https://github.com/0utershouse-id/outer-sonic-android/issues/6).

## Executive conclusion

The reviewed apps demonstrate **three distinct audio paths**:

1. **Android built-in effect attachment:** Eigentone and the experimental Global mode in RootlessViPER4Android instantiate Android's `DynamicsProcessing` effect directly. Their global path uses output-mix session `0`; the Per-App path depends on available player sessions.
2. **Playback capture and re-injection:** RootlessJamesDSP's normal rootless mode captures eligible playback, processes it in the JamesDSP engine and renders it back through an AudioTrack. Its upstream README explicitly says apps that block internal audio capture, including Spotify, remain unprocessed in that mode.
3. **Custom/native DSP and spatial processing:** JamesDSP / ViPER-derived engines contain broad EQ, dynamics, convolution, reverberation, stereo imaging and binaural/HRTF-related modules. These are useful references for Outer Sonic's own DSP roadmap but do not by themselves provide a universal cross-app signal path.

**Outer Sonic priority:** first research a small, isolated, no-capture Global Mix adapter using the public Android `DynamicsProcessing` API, while keeping the current Internal Player DSP independent. In parallel, design the original **Hybrid Lite (Free)** and **OS Signature Hybrid / OS ULTRA (Premium)** sound profiles. No superiority claim until measured and level-matched.

## 1. Eigentone

Repository: https://github.com/Dragjon/eigentone  
Repository licence: GPL-3.0.  
Reviewed areas: `EffectEngine.kt`, `AudioService.kt`, `MediaWatcher.kt`, `KNOWN-LIMITS.md`, UI strings and README.

### Signal path

- Auto mode attempts a direct `DynamicsProcessing` instance on session `0`.
- If that global attachment fails, Auto falls back to Per-App sessions announced through Android's OPEN/CLOSE audio-effect-control broadcast contract.
- Per-App mode creates/releases a `DynamicsProcessing` instance for positive session IDs.
- Global and Per-App processing are mutually exclusive to avoid applying the same effect twice.
- The engine maps pre-EQ, multiband compression and limiter stages into Android's DynamicsProcessing API.
- Media/notification watchers used to identify the active app or switch app presets are tracking/control features, not the signal path itself.

### Outer Sonic lessons

Use Global Mix and Per-App as separate experimental adapters, not as one automatic guarantee. The reviewed dynamic receiver accepts package/session extras without the sender-identity validation already designed into Outer Sonic. **Do not copy that trust model.** Keep the direct Per-App session validator and owner registry mandatory. Require physical signal-path evidence beyond constructor success, `hasControl()` or `enabled`.

Sources:
- https://github.com/Dragjon/eigentone/blob/main/app/src/main/java/io/github/dragjon/eigentone/engine/EffectEngine.kt
- https://github.com/Dragjon/eigentone/blob/main/app/src/main/java/io/github/dragjon/eigentone/engine/AudioService.kt
- https://github.com/Dragjon/eigentone/blob/main/docs/KNOWN-LIMITS.md

## 2. RootlessJamesDSP

Repository: https://github.com/timschneeb/RootlessJamesDSP  
Repository licence: GPL-3.0.  
Reviewed areas: README, `RootlessAudioProcessorService.kt`, session managers, capture helpers, native C/C++ engine tree.

### Signal path

The normal rootless path uses Android's internal playback-capture workflow (MediaProjection / AudioPlaybackCapture), an AudioRecord input, custom DSP, and AudioTrack re-injection. That creates a flexible custom processing pipeline, but it is a capture-and-replay path—not an insert effect on the source app's original output.

### Explicit upstream limitations

- The README says apps blocking internal audio capture, including Spotify and Google Chrome, remain unprocessed in normal rootless mode.
- It describes a Spotify patch that removes capture restrictions. Outer Sonic will **not** modify third-party streaming apps or circumvent their capture policy.
- The README also lists additional latency, protected/call audio bypass, and incompatibility with some other audio-effect apps.
- The codebase includes an optional Shizuku capture backend; this is outside Outer Sonic's no-Shizuku requirement.

**Outer Sonic lesson:** study the DSP algorithms and native-engine engineering as independent research, but do not adopt capture/re-injection as the universal Spotify/YouTube adapter.

Sources:
- https://github.com/timschneeb/RootlessJamesDSP
- https://github.com/timschneeb/RootlessJamesDSP/blob/master/app/src/main/java/me/timschneeberger/rootlessjamesdsp/service/RootlessAudioProcessorService.kt

## 3. RootlessViPER4Android (RV4A)

Repository: https://github.com/alienware377/RootlessViPER4Android  
Reviewed branch: `viper-extras`  
Repository licence: GPL-3.0.  
Reviewed areas: README, `GlobalEffectService.kt`, `GlobalEffectHost.kt`, `GlobalSessionManager.kt`, `GlobalMode.kt`, `DpPlanMapper.kt`, session managers, manifest and Global mode descriptions.

### Two distinct paths

**Capture mode:** inherited from RootlessJamesDSP, so the README says apps blocking capture (for example Spotify) are not processed through that mode.

**Experimental Global mode:** uses Android's built-in `DynamicsProcessing` instead of recording/re-injecting audio. The README says this can process apps that block capture on supported phones, but is experimental and device-dependent. It documents about 40 ms of additional delay.

- **All sound:** attaches to output-mix session `0`, intended to cover the main media output.
- **Each app separately:** attaches effects to individual sessions. The reviewed implementation also uses session polling/discovery infrastructure; some of this relies on privileged service-dump or Shizuku-oriented code and is not an eligible Outer Sonic dependency.

Only a subset of the full ViPER/JamesDSP card suite maps into Global `DynamicsProcessing`: EQ, bass, compressor, maximizer, output control/limiter and balance. Other native effects remain unavailable in that mode.

### Implementation cautions

- The reviewed `GlobalEffectHost` requests `Int.MAX_VALUE` effect-control priority. Outer Sonic will use normal priority `0` for any prototype and handle control loss without fighting other effects.
- The source code performs effect creation and parameter updates away from the main thread; it checks control ownership and records error/slot states. This is a useful lifecycle/performance pattern.
- Session `0` Global mode is separate from positive per-player session events. Per-App validation must keep rejecting session `0`.
- The global effect can conflict with or stack on the phone's existing EQ and may also affect Outer Sonic Internal Player output. Outer Sonic must avoid double-processing and expose a safe bypass.
- Global mode's documented effect subset and latency show why the full Internal Player DSP cannot simply be promised cross-app.

Sources:
- https://github.com/alienware377/RootlessViPER4Android
- https://github.com/alienware377/RootlessViPER4Android/blob/viper-extras/app/src/main/java/me/timschneeberger/rootlessjamesdsp/globalfx/GlobalEffectHost.kt
- https://github.com/alienware377/RootlessViPER4Android/blob/viper-extras/app/src/main/java/me/timschneeberger/rootlessjamesdsp/globalfx/GlobalEffectService.kt

## 4. DSP and spatial lessons for Outer Sonic

| Reference capability | Outer Sonic direction | Gate |
|---|---|---|
| Interactive parametric EQ / response fitting | Keep current PEQ and full-cascade automatic headroom; later improve fit diagnostics | Unit + response-sweep tests |
| Bass shaping / bass exciter | Tight bass with controlled harmonics; avoid double bass boost | Peak, distortion and level-matched listening |
| Compressor / limiter | Conservative compressor; keep sample-peak limiter and label accurately | Gain-reduction, transient and overshoot tests |
| Convolver / impulse responses | Only from licensed and traceable IR data | Licence/provenance, sample-rate and latency checks |
| Field / differential surround | Research psychoacoustically conservative width and mono-safe processing | Phase/correlation, mono, headphone/speaker A/B |
| Binaural upmix / HRTF | OS ULTRA later renderer using validated, licensed HRTF/ SOFA data | HRTF provenance, per-route measurement, latency/mono tests |
| Device profiles | Separate measured corrections from sound-character presets | Exact-model measurement provenance |

Outer Sonic's current OS ULTRA v1 is stereo widening plus a quiet delayed-side reflection. It is not Dolby Atmos, HRTF, head tracking, discrete 5.1 or object-based rendering. The existence of binaural features in another app is not a reason to relabel Outer Sonic's current effect.

## 5. Approved sound identity: Dr. Dre × Dolby references

The desired character is an **Outer Sonic original hybrid**:
- low end: deep sub extension and punchy kick, but no uncontrolled bloom;
- low-mid: enough cleanup around 200–500 Hz to prevent bass masking;
- midrange: keep the vocal centre clear and forward without nasal harshness;
- presence: controlled articulation around 2–4 kHz;
- treble: clean, detailed and airy, not brittle or fatiguing;
- spatial: a separate renderer, never implied by EQ alone.

The user-provided Dr. Dre, Dolby-style and combined 10-band vectors are subjective web recommendations, not official manufacturer/artist tuning standards or measured response targets. They are retained as comparison references in `docs/preset-library.md`; the production vectors must be independently designed and tested.

### Tier definition

- **Free — Hybrid Lite:** useful 10-band tonal character, conservative EQ, shared automatic headroom and sample-peak safety. No advanced spatial renderer, HRTF/convolver or advanced dynamics.
- **Premium — OS Signature Hybrid / OS ULTRA:** better control via advanced PEQ, carefully tuned dynamics and the complete OS ULTRA spatial layer only as its renderer passes Stage 6 validation. Premium value is precision, separation, dynamics and validated spatial processing—not raw loudness or arbitrary extra boosts.
- Flat reset, full bypass and basic clipping safety stay available in both tiers. Premium entries remain previews until actual billing/entitlement exists at Stage 7.

Proposed starting EQ vectors are recorded as **planned / not yet wired** in `docs/preset-library.md`. Do not add them to the production enum until the full combined response, headroom, limit, mono behaviour and listening checks pass.

## 6. Outer Sonic adapter decisions

1. Keep the existing Internal Player PCM16 DSP path unchanged.
2. Keep platform effect inventory read-only.
3. Research a Global Mix adapter as a separate, explicit, disabled-by-default experiment using the public API 28+ `DynamicsProcessing` API. Android documents session-0 global insert attachment as deprecated; a device accepting it is not a universal compatibility guarantee.
4. Do not use maximum effect-control priority. Start at normal priority `0`; observe control ownership, enable state, readback, control loss and clean release.
5. Do not allow session-0 OPEN/CLOSE broadcasts into the positive-ID Per-App registry.
6. Do not implement privileged session discovery, `DUMP`, ADB, Shizuku, hidden APIs or broad package access.
7. Define a no-double-processing policy with the Internal Player before any Global Mix prototype can be enabled.
8. Keep capture/re-injection out of the general cross-app product path; no source-app patches or capture-policy bypass.
9. Report signal processing only after controlled physical A/B evidence for each device/Android build/source app/output route.
10. Keep unsupported paths as normal Android playback, with a truthful unavailable/unknown status.

## 7. Required verification matrix

**Automated / emulator:** effect configuration bounds, mapper tests, session-0 separation, control ownership transitions, attach/refuse handling, release on route/lifecycle changes, safe fallback, no-double-processing policy, filter response and headroom.

**Physical:** internal player versus Spotify and YouTube; each output route separately; verify no double audio, echo, unexpected delay, clipping or fatigue. Available hardware remains one Android handset and AirPods Pro; damaged wired port limits wired tests. Speaker, Bluetooth speaker, car audio and USB DAC results must remain marked untested until a real device is available.

A passing JVM or emulator test proves only that code and platform test-image behaviour passed. It does not establish cross-app audio processing, acoustic quality, or compatibility on other devices.

## 8. Licensing and reuse

All three reviewed application repositories declare GPL-3.0. This review is architectural only. Do not copy or port their Kotlin/C/C++ implementation code, presets, IR assets, branding or bundled profiles into Outer Sonic unless the project explicitly resolves the resulting licence and distribution obligations. Prefer independent implementations using public Android APIs and original Outer Sonic DSP code.
