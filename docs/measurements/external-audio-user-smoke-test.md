# External audio user smoke test

**Date:** 15 December 2026  
**Build:** Outer Sonic debug APK from CI #141  
**Commit:** `9773d834fdf30d94e0f74f96cd50686ee6fac256`  
**GitHub Actions:** [CI #141](https://github.com/0utershouse-id/outer-sonic-android/actions/runs/49541839156)  
**APK artifact:** `outer-sonic-debug-apk` (artifact ID `16880828404`)

## User-reported observations

- The Free preset and other Internal Player features tried by the user were reported as working.
- Spotify streaming: no audible change when using Outer Sonic.
- YouTube streaming: no audible change when using Outer Sonic.

The handset model, Android version/build, active output route, selected preset, and level-matched A/B procedure were not recorded with this report.

## Interpretation

This result matches the current implementation boundary and is not evidence that the Free preset vectors or Internal Player DSP are broken.

- `TenBandEqualizerProcessor` is a Media3 `AudioProcessor` installed in the `DefaultAudioSink` created by `OuterSonicPlaybackService`.
- That sink processes media rendered by Outer Sonic's own Media3 Internal Player.
- The current consumer APK has no enabled production cross-app `AudioEffect` receiver, no external app session attachment, and no validated OEM system-audio adapter.
- Consequently, audio rendered by Spotify and YouTube does not pass through this processor in this build. Changing an Outer Sonic preset cannot be expected to alter those apps.

Android documents `AudioEffect` as session-scoped for a specific `AudioTrack` or `MediaPlayer` audio-session ID. Attaching insert effects to global output mix session 0 is deprecated. See the [Android AudioEffect API](https://developer.android.com/reference/android/media/audiofx/AudioEffect).

`AudioPlaybackCapture` is not a transparent equalizer fallback: Android requires a user-approved `MediaProjection` token, supported playback usage, and source-app capture policy that allows capture. It captures a copy of eligible audio; it does not grant a general right to replace or process every other app's output. See [Capture video and audio playback](https://developer.android.com/media/platform/av-capture).

## Compatibility status

| Path | Result on this test | Evidence boundary |
|---|---|---|
| Outer Sonic Internal Player / Free presets | User reports working | Single handset; detailed route and preset not recorded |
| Spotify streaming | No audible change | Cross-app path not implemented in this build |
| YouTube streaming | No audible change | Cross-app path not implemented in this build |

This report is one physical-device observation. It does not establish behavior for every Android version, OEM firmware, app version, or output route. It also does not establish that a future supported OEM integration is impossible.

## Next validation

1. Continue Issue #8 from documented, authorized Android/OEM integrations; do not route external audio through hidden APIs, global session-0 experiments as a universal solution, root, ADB, Shizuku, or covert capture.
2. Preserve Internal Player DSP as an independent working path.
3. When another-app adapter is genuinely available, verify signal-path processing with recorded evidence and repeat level-matched tests per app, firmware, and output route.
4. Future physical reports should record handset model, Android build, Outer Sonic commit, source app/version, selected preset, output route, and a level-matched A/B observation.
