# Outer Sonic — Next-Generation Product & UI Foundation

Status: design specification for the native Android experience refresh.
Parent baseline: `feature/stage5-app-session-eq` at `4d6686c2dee8fa0bf096e1669b1b323cac70619a`.
Scope: rebuild the product presentation and navigation without discarding the existing DSP, Internal Player, device, preset, and compatibility work.

## 1. Product promise

Outer Sonic is an Android-first audio control and playback app. Its sound signature is **clean, balanced, detailed, and energetic without harshness**: controlled bass, intelligible vocals, smooth treble, safe headroom, and adaptive behavior that respects the device and audio format.

The app must distinguish implemented behavior from planned concepts. It must not promise system-wide processing, universal Spotify/YouTube processing, Dolby Atmos, measured device calibration, billing, cloud sync, or voice-call enhancement unless those capabilities are implemented and independently verified.

## 2. Visual direction

Use a futuristic, modern, premium-feeling interface inspired by the approved Outer Sonic master logo—not a generic neon dashboard.

- Base: near-black graphite/navy; layered surfaces with restrained depth.
- Accents: electric cyan and turquoise; cool white for primary information; muted steel-blue for secondary information.
- Suggested design tokens:
  - Background: `#070B12`
  - Surface: `#0D1522`
  - Elevated surface: `#121F2D`
  - Border: `#263747`
  - Electric cyan: `#23D9F2`
  - Turquoise: `#52E5C2`
  - Cool white: `#F3F8FC`
  - Secondary text: `#91A5B8`
  - Warning: `#FFBE73`
  - Error: `#FF718D`
- Keep the approved circular cyan/vinyl/equalizer logo as the single brand master. Reuse the repository asset; do not recreate or substitute it.
- Use clear typography, compact uppercase section labels, large readable values, generous spacing, consistent rounded cards, fine borders, and subtle cyan edge lighting.
- Glass effects and gradients are accents, not the default for every surface. Avoid excessive glow, dense grids, tiny labels, and decorative controls that do nothing.
- Motion should be short and purposeful (roughly 150–250 ms), respect system reduced-motion preferences, and never run expensive continuous animations when the screen is idle.
- Meet accessible contrast, touch target, semantics, and screen-reader requirements.

## 3. Primary navigation

Use five stable destinations:

1. **Home** — concise overview, current Internal Player status, selected preset, and shortcuts.
2. **Studio** — actual playback controls and sound processing.
3. **Presets** — dedicated catalogue and Personal Presets; not hidden inside a crowded control screen.
4. **Devices** — available output inventory and truthful compatibility diagnostics.
5. **More** — app settings, membership information, help, change log, and about.

Within Studio, use focused subspaces for Player, Equalizer, AI Pickup, and OS ULTRA. Navigation changes must not recreate the Media3 player or reset live DSP state.

## 4. Screen requirements

### Home
- Brand header with the approved logo and a restrained account/membership indicator.
- A clear Internal Player card: play state, track/file title when available, seek/progress, and a route label only when the Internal Player reports a route.
- Selected preset card with its category, tier, and Apply/Edit action.
- Quick controls for EQ bypass, Bass, and OS ULTRA when that feature is available.
- Shortcuts to Presets, AI Pickup, and Devices.
- A compact External Audio compatibility status card. Detection, effect-controller state, and verified signal-path processing must remain separate states.
- No fake live waveform, fake device calibration, fake subscription status, or fabricated “system-wide active” badge.

### Studio — Player
- Internal audio/video file picker and supported direct-stream flow.
- Playback controls, audio focus, MediaSession, background playback, and supported format messaging.
- Clearly identify this as Outer Sonic's own Internal Player.

### Studio — Equalizer
- Retain the existing ten graphic bands in the exact frequency order: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz.
- Keep the actual existing gain limits, band values, state, bypass behavior, and DSP parameter contract.
- Provide clear Graphic EQ and Parametric EQ modes; PEQ keeps frequency, gain, Q/shelf slope, filter type, enable, and reset controls.
- Show preamp and effective automatic headroom as real values from the engine. Explain clipping protection accurately: the current limiter is sample-peak unless a separately validated true-peak limiter is added.
- Include Bass, Vocal, and Treble controls only when wired to their existing processors.
- Provide Flat/Reset, Bypass/Resume, and preset apply actions with accessible values and semantics.

### Presets
- Make the catalogue browsable by collection: Music, Film, Video/Streaming, Karaoke, Podcast, Gaming, Balanced/Reference, Bass, Hip-Hop, Remix, Rock, Jazz, Classical, Acoustic, and Voice/Speech.
- Preserve existing original Outer Sonic Free recipes and Premium preview recipes. Do not silently change their numeric curves during a visual refresh.
- Add new collection entries only with an actual recipe, DSP dependency metadata, bounds/headroom checks, a stable ID, a version, and an explicit validation state.
- Free presets remain usable in the Internal Player. Premium/OS ULTRA entries remain locked in production until real entitlement verification exists; debug-only audition access is strictly QA and must never be represented as a purchase.
- Personal Presets remain local/offline-first with save, apply, rename, duplicate, favorite, categorize, and delete. Do not display cloud sync until implemented.
- Every card shows purpose and validation status such as candidate/not measured, not false claims such as “studio calibrated”.

### AI Pickup
- Free baseline: on-device recommendation from Android-reported output family/type and known metadata; recommend a conservative preset and explain why.
- Advanced Premium features are a future capability, not an already available cloud AI service.
- Show profile provenance/confidence: measured, manufacturer/documented, user-calibrated, or generic family fallback.
- AirPods Pro may be classified as generic TWS without a verified AirPods-specific measurement profile. Never claim calibration from the device name alone.
- Let users review and manually adjust every recommendation; obey the engine's safe parameter limits and headroom logic.

### OS ULTRA
- Dedicated flagship workspace and Premium product area.
- Preserve the actual current v1 implementation: opt-in stereo mid/side width processing with a low-level 5 ms delayed-side reflection on supported stereo PCM16 Internal Player audio.
- Label v1 honestly as stereo widening/spatial enhancement. It is not HRTF, binaural rendering, Dolby Atmos, discrete 5.1/7.1, object audio, or true multichannel surround.
- Unsupported formats/channels must bypass safely and report the reason. Do not create decorative modes without a distinct measured DSP behavior.
- Future HRTF/binaural work requires lawful, attributable data, processing-budget analysis, tests, and physical listening validation before release.

### Devices
- List Android-reported available endpoints: built-in speaker, wired output when present, Bluetooth/BLE, USB, HDMI, and other reported types.
- Distinguish available endpoints from the active route. Show an active route only when the Internal Player reports it.
- Keep media-session observation, session-EQ attachment/controller status, and audible signal-path verification as separate facts.
- Provide clear unknown/unsupported/error states; never infer Spotify or YouTube processing from notification access, a Bluetooth connection, or an effect descriptor.
- Compatibility matrix should cover built-in speaker, wired headset, AirPods Pro/TWS, Bluetooth headset/speaker, car audio, active PA, and USB DAC where hardware is available.

### More
- App appearance, playback, audio safety, permissions, privacy, help, changelog, and about.
- Membership must show Free when no real account/entitlement provider is connected. Premium previews are not billing.
- Accounts, cloud backup/sync, Play Billing, purchase restoration, and ads remain unimplemented until their complete secure flows and tests exist.

## 5. Audio and engineering invariants

- Keep the native Android/Kotlin + Jetpack Compose app. Do not replace the project with a web wrapper/no-code app.
- Preserve Media3 Internal Player, PCM16 DSP path, 10-band EQ, five-band PEQ, Bass/Vocal/Treble modules, preamp/headroom, current sample-peak protection, preset catalogue, Personal Presets, AI Pickup v1, device reader, and OS ULTRA v1 unless a measured regression or explicit architecture decision justifies a change.
- Avoid unnecessary module rewrites. Refactor UI in small slices and keep public interfaces stable.
- No root, ADB, Shizuku, hidden APIs, permission bypass, DRM circumvention, covert capture, or audio re-injection.
- External-app processing is best-effort and source/OEM/session dependent. Do not promise universal Spotify/YouTube/Facebook/Instagram processing.
- Do not claim call, video-call, or Zoom processing through the media DSP path.
- Real-time audio callbacks must not allocate, block, access disk/network, or perform UI work.
- All gain/parameter inputs must be finite, bounded, smoothed where appropriate, and safe on format/route changes.
- No feature may show an active state unless the underlying implementation reports the corresponding real state.

## 6. Implementation sequence

1. Create and validate the new Compose design tokens, typography, surfaces, buttons, chips, sliders, cards, and navigation shell.
2. Redesign Home and navigation while retaining all callbacks and state ownership.
3. Redesign the Studio Equalizer presentation without changing its DSP contract.
4. Move Presets into a dedicated destination and improve filtering, detail, locked, and Personal Preset flows.
5. Redesign AI Pickup, OS ULTRA, and Devices using truthful state models.
6. Audit all screens at small phone widths, talkback, font scaling, and reduced motion.
7. Run lint, JVM unit tests, Compose instrumentation, APK assembly, then real-device playback and level-matched listening tests.

Each implementation slice must be a separate commit on this feature branch and remain in an Open/Draft PR. Keep the PR based on `feature/stage5-app-session-eq` so the existing PR #24 chain stays intact.

## 7. Release and verification gates

- **Build:** Gradle debug APK assembly succeeds; record commit SHA and artifact checksum.
- **Static/unit:** Android lint and JVM tests pass on the exact tested commit.
- **Emulator:** Compose navigation, accessibility semantics, preset flows, DSP-control wiring, and state restoration pass on a named API image.
- **Performance:** record CPU, allocations, latency, memory, and thermal behavior separately from functional tests.
- **Physical:** record device model, Android build, source app/version, route, volume matching, and A/B result. Current physical test resources include one Android phone and AirPods Pro; the damaged headset connector limits wired testing.
- **Release:** signed APK/AAB, signing-key custody, privacy/legal text, entitlement and update flows must be completed before claiming production readiness.

## 8. Current baseline and open risks

- Parent branch: `feature/stage5-app-session-eq`.
- Parent commit used for this refresh: `4d6686c2dee8fa0bf096e1669b1b323cac70619a`.
- Parent PR #24 is Open/Draft and targets PR #23's branch. Preserve that chain.
- CI run #335 recorded a failure before a usable runner/log/step was available; no Android compile, lint, unit-test, emulator, or APK result can be inferred from that run. A previous PR #22 baseline passed 242 automated tests, but that is not validation of the current PR #24 head.
- Re-audit branch heads, pull requests, workflows, quota, source files, and test status before each implementation slice.
