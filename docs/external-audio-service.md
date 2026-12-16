# Outer Sonic — External Audio Service and Notification Controls

**Status:** a user-started foreground service and optional active-media detection are implemented. An opt-in Global Output compatibility experiment now uses public Android `Equalizer(0, 0)` on output-mix session 0. Third-party signal-path processing is not verified.

## 1. Goal and boundaries

The External Audio service has two separate responsibilities:

1. Maintain a clear user-visible service state and notification-shade controls.
2. Optionally attempt the deprecated Android global output-mix Equalizer API as a compatibility experiment.

Media-session detection only reports the source app and playback state. It is not a processing signal. The external Equalizer experiment may affect eligible global output audio, but it is not a per-app adapter and does not guarantee Spotify, YouTube, social video, games, calls, direct/offloaded streams, Bluetooth routes, or USB DAC paths.

The Internal Player's Media3 PCM DSP remains a separate path. Avoid simultaneous use of the Internal Player DSP and Global Output EQ because the global mode can also affect the Internal Player's output.

## 2. Session and effect routes

Android's public `AudioEffect` contract uses a player audio-session ID for per-player insert effects. The API marks insert effects on global output mix/session `0` as deprecated. This build deliberately tests the older global-mix path because it is the closest public-SDK no-root/no-ADB fallback to the optional Legacy/Global Output modes documented by Wavelet and Poweramp.

The experiment:
- Is disabled until the user taps **Try Experimental Global Output EQ**.
- Creates at most one native Equalizer handle at priority 0, session ID 0.
- Reads the device's native band count, centers and millibel range at runtime.
- Maps the ten-point Outer Sonic EQ curve to native bands using log-frequency interpolation.
- Applies a relative downward curve offset when a preset contains positive peaks. This is **not** a true preamp or a measured headroom guarantee.
- Saves original native band levels and enabled state, restores them on Bypass and Turn Off when control is still owned.
- Observes framework control loss and does not fight OEM/system effects or other equalizers.

A successful constructor, acquired handle, enabled state, or parameter readback does not prove that a third-party app's signal passes through the effect. UI and notification must continue to show **Signal path: Not verified**.

## 3. User workflow

On Home, open **External Audio Control**. Select a Free test preset, then tap **Try Experimental Global Output EQ**. Android notification permission and a visible External Audio Controls notification channel are required for the service controls.

The user can then switch to Spotify, YouTube or another media app and compare the same section at the same device volume with Global EQ enabled and bypassed. Use the same output route during each A/B comparison.

The optional **Enable media-app detection** action grants NotificationListener access so the status card can show an app label and media-session state. That permission is not required by the Global Output effect itself and does not expose another app's private audio-session ID.

**Warning:** Global Output may affect any eligible device output, including Outer Sonic Internal Player and system sounds. It may conflict with an OEM EQ or another equalizer. Some direct/offloaded paths and OEM implementations may bypass or reject session 0. Use conservative listening volume.

## 4. Notification and lifecycle

The foreground service is user-started. It posts its ongoing notification before opening the native effect. Notification actions are Bypass/Resume and Turn Off. Bypass restores the original system EQ values when Outer Sonic still owns control; Resume reapplies the last test preset; Turn Off restores original values and releases the handle before stopping the service.

The service uses the existing specialUse foreground-service declaration as a development candidate only. Google Play acceptance of that service type remains a separate release gate.

## 5. Explicit non-goals

- No root, ADB, Shizuku, hidden APIs, reflection, app patching, privileged permissions or session-ID scraping.
- No AudioPlaybackCapture/MediaProjection capture-and-reinjection fallback.
- No claim of processing all streaming apps or all routes.
- No claim of support for calls/VoIP, direct/offload paths, or all Bluetooth/USB DAC combinations.
- No signal-path verification based solely on effect creation, control ownership, parameter readback, media-session detection or notification existence.

## 6. Validation gates

- JVM tests validate ten-point mapping, logarithmic interpolation, native band count, level clamping and non-finite input handling.
- API 35 emulator instrumentation verifies that the session-0 experiment returns either a controllable effect or a clear unsupported/error state, and restores/releases it safely.
- Physical testing is still required for every device/app/route combination. Compare Spotify and YouTube with Global EQ active and bypassed, at the same volume, first on the phone speaker and then on Bluetooth/TWS (including AirPods Pro). Record handset model, Android build, app version, route, and repeatable audible result.
- A successful physical A/B is evidence only for that tested device/app/route. It is not a universal compatibility claim.

References:
- https://developer.android.com/reference/android/media/audiofx/AudioEffect
- https://developer.android.com/reference/android/media/audiofx/Equalizer
- https://forum.powerampapp.com/peq-kb/en_us/faq/equalizer-doesnt-work-r10/
- https://pittvandewitt.github.io/Wavelet/Settings/
