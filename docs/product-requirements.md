# Outer Sonic — Product Requirements

**Document status:** baseline specification for Android-first development  
**Product priority:** balanced quality, stability, performance, and compatibility

This document records the product direction agreed for Outer Sonic. It does not imply that planned capabilities are implemented or universally available on Android.

## 1. Product vision

Outer Sonic is an audio enhancement platform that combines a controllable internal media player, a modular digital signal processing (DSP) engine, device-aware sound profiles, and best-effort external audio integration.

The first deliverable is a real Android application. Future platform work (desktop, iOS, Android TV/Google TV, and other suitable environments) must not delay or destabilize the Android foundation.

## 2. Product principles

1. **Function over appearance:** a control may be presented as active only when its processing path is confirmed.
2. **Internal-first:** the Internal Player is the most reliable initial audio-processing path.
3. **Honest compatibility:** external-app and device support must be measured and reported by capability; never promise universal system-wide processing.
4. **Offline-first:** core playback, local DSP, manual settings, local presets, and basic device recommendations should work without an account or network connection.
5. **No elevated setup:** normal use must not require root, ADB, or Shizuku.
6. **Balanced engineering:** protect sound quality, stability, responsiveness, battery use, and device coverage together.
7. **Minimal permissions:** request permissions only when a specific feature needs them, with an explanation and a user-controlled choice.
8. **Safe processing:** do not encourage unsafe listening levels or drive speakers beyond known safe limits.

## 3. First Android release: scope

### 3.1 Must-have foundation

- Dark Sonic Technology interface using the approved Sonic Core brand identity.
- Onboarding and clear explanation of internal versus external audio support.
- Internal audio player for supported local files.
- Local playlist and playback controls.
- 10-band graphic equalizer.
- Bass, treble, vocal/clarity controls.
- Preamp/gain management, clipping protection, limiter, and bypass.
- Local preset library with save, rename, copy, and delete.
- Output-device detection where Android exposes the required information.
- Device profile selection and conservative fallback profile.
- Audio status indicators that reflect verified state.
- Accessibility-conscious controls and responsive layouts.
- Automated unit, DSP, and UI tests.

### 3.2 Planned within the first release when validated

- Local video playback with audio processing on the supported internal playback path.
- Compatible online media playback through supported protocols/sources.
- Basic AI Pickup recommendations, preferably local/rule-based first.
- Basic AI Sound Assistant guidance.
- Free/Premium entitlement foundation.
- Multi-language foundation.
- Optional account and cloud contracts, without making sign-in mandatory for core offline use.

### 3.3 Later releases

- OS Virtual Surround 3D with HRTF and spatial processing.
- Advanced parametric EQ and calibration.
- More advanced AI models and cloud-assisted recommendations.
- Expanded external-app integrations, tested by device and Android version.
- Professional sound-system tools and supported external DSP bridges.
- Cross-platform editions after Android has a stable foundation.

## 4. Audio engine feature tiers

The following is the current proposed baseline; final feature gates and entitlement rules must be represented centrally and tested.

| Capability | Free | Premium |
|---|---|---|
| 10-band graphic EQ | Standard | Advanced controls |
| Parametric EQ | — | Planned |
| Bass and treble | Standard | Advanced |
| Vocal and clarity | Standard | Professional controls |
| Compressor | Basic | Advanced |
| Limiter and clipping protection | Core protection | Advanced controls |
| Calibration | Basic/profile-based | Advanced |
| OS Virtual Surround 3D | — | Yes, after validated implementation |
| Local presets | Yes | Yes, with premium profiles/options |
| Basic AI Pickup | Yes | Yes |
| Advanced AI recommendations | Limited | Expanded |

Core protection must not be paywalled in a way that leaves the Free audio path unsafe. Premium must provide real additional functionality, not merely locked decorative controls.

## 5. Internal Player and media support

The Internal Player is the primary source path where Outer Sonic owns playback and can apply its DSP pipeline.

Targets:
- Supported local music and audio files.
- Supported local video files.
- Compatible HTTP/HTTPS media sources.
- HLS/DASH where supported by the chosen player stack and source permissions.
- Background audio for eligible audio playback.
- Playlists, queue, seek, pause, resume, and output routing where available.

Format support depends on Android decoders and the selected media stack. DRM-protected services and protected streams require authorized integration; no DRM circumvention, scraping, or unauthorized extraction is in scope.

A built-in streaming catalog is not assumed. Any catalog requires licensed/authorized content sources and a separately approved product decision.

## 6. External applications and system audio

Target apps for compatibility testing include Spotify, YouTube/YouTube Music, Facebook, Instagram, TikTok, browsers, WhatsApp, Telegram, Zoom, Google Meet, Microsoft Teams, and selected games.

These are **test targets, not guaranteed integrations**.

The implementation may use:
- Supported Android audio-effect sessions.
- OEM-provided audio processing or documented integrations.
- Supported external hardware DSP routes.
- Other documented Android capabilities that respect source-app and OS policy.

The application must not claim external processing is active merely because an app is foregrounded or playing. It must verify an available processing path or show a truthful status such as unavailable, unsupported, or unverified.

Audio capture and processing restrictions for communication, protected media, and other applications must be respected. No hidden interception or permission bypass is in scope.

## 7. Device support targets

Device families for detection, profiles, and testing:

- Built-in phone/tablet speakers.
- Wired headphones and earphones.
- Bluetooth headphones and earbuds.
- TWS devices, including AirPods Pro as a reference test device.
- Bluetooth speakers and portable speakers.
- USB-C audio and USB DACs.
- Car audio routes.
- Professional active speakers and PA systems through supported external processing hardware.

The device database must distinguish:
- Detected device type.
- Exact model identifier, if exposed.
- Verified measurement/profile availability.
- User-created profile.
- Generic fallback profile.

Do not infer a verified acoustic response from a device name alone. Unknown devices receive safe, conservative defaults and manual adjustment options.

Bluetooth codec, offload behavior, audio route, and OEM effects may affect processing. These characteristics must be detected or tested where possible, not assumed.

## 8. Voice, calls, and meetings

OS Voice Enhancement is a future capability target for supported capture/communication paths. Potential processing includes echo cancellation, noise suppression, and automatic gain control where the platform/device exposes an appropriate supported API.

The app must not promise to alter every third-party phone call, WhatsApp call, video call, or meeting. Communication paths are restricted and differ by device, Android version, and application. Any supported integration must be explicit, permission-based, and verified.

## 9. Preset categories

Initial categories:
- MUSIC — balanced, bass, vocal, genre-oriented.
- FILM — dialogue and cinematic balance.
- VIDEO — general clarity and balance.
- KARAOKE — vocal clarity and monitoring support; does not imply vocal removal.
- PODCAST — speech intelligibility.
- GAMING — clarity and spatial cues where supported.
- DEVICE — output-specific profiles.
- PROFESSIONAL — later profiles for PA, event, club, concert, car, and custom sound systems.

Users should be able to create, save, rename, duplicate, and delete personal presets. Preset sharing can be added after local preset integrity is established.

## 10. AI Pickup and AI Sound Assistant

### Basic/local capability
- Identify available output-device information.
- Match a verified device profile when one exists.
- Recommend a conservative generic profile when it does not.
- Explain the purpose and effect of each recommendation.
- Allow user override and reset.

### Advanced capability
- More detailed recommendations using validated measurements and optional cloud assistance.
- Expanded profile database and profile updates.
- Calibration assistance using supported microphones or external measurement hardware.

AI suggestions must be bounded by safe DSP limits. AI does not replace the deterministic DSP engine and must not make unsupported claims about a device's acoustic response.

## 11. Professional sound-system direction

Later-stage capabilities may include:
- Parametric EQ.
- Crossover management.
- Spectrum analysis.
- Limiter and speaker protection.
- Delay alignment.
- Acoustic measurement assistance.
- External DSP bridge using documented, supported hardware protocols.

Support for active PA speakers, event/hajatan systems, concerts, clubs, sound horeg, car audio, and home audio depends on available input/output interfaces, hardware access, and accurate system measurements. A phone alone cannot guarantee control or calibration of every external mixer, amplifier, or DSP.

## 12. Accounts, data, and monetization

- Core playback, DSP, manual settings, and local presets should work without sign-in.
- Account is optional for cloud backup and synchronization.
- Cloud stores only data required for account, sync, backup, entitlement, and explicitly enabled cloud AI services.
- Provide account deletion if accounts are introduced.
- Free tier may include lightweight advertising, but never interrupt or play ads over active listening.
- Premium is subscription-based; store billing and entitlement validation must be implemented according to applicable store policies.
- Pricing and subscription periods remain undecided and must not be invented in UI or documentation.

## 13. Brand and interface

- Use the user's approved final Sonic Core logo as the immutable master asset.
- Do not redraw, reinterpret, or replace the approved logo without explicit approval.
- Application palette: deep black/graphite, cyan/electric blue, turquoise, and cool white.
- Dark, premium, restrained glow; avoid excessive neon and visual clutter.
- A simplified app icon may be derived from the approved core symbol, while keeping the master logo unchanged.

## 14. Product acceptance principles

A feature is accepted only when:
- Its intended audio or product behavior is implemented.
- Loading, empty, error, unavailable, and success states are handled.
- It has automated tests appropriate to the feature.
- Its actual support constraints are documented.
- It does not falsely report an inactive processing path as active.
- It does not regress battery, stability, or accessibility beyond agreed thresholds.
