# Internal Player — Stage 2

## Implemented scope

- Media3 ExoPlayer-backed playback service hosted in a MediaSessionService.
- Local audio and video selection through Android's Storage Access Framework.
- Multiple selected files are queued in the player's media queue.
- Play/pause, previous/next, seek, duration, and current-title display.
- Background playback and system media controls through MediaSessionService.
- Audio focus handling and pause/route behavior when the audio output becomes noisy.
- Direct HTTPS media URLs.
- Media3 HLS and DASH modules are included for direct streams the player can access.

## Supported-source boundary

This player supports direct media sources accessible to the app and understood by Media3. A URL must point to media, not a webpage. Support depends on media format, server response headers, network access, DRM requirements, and available decoders.

This is not a Spotify/YouTube/Facebook/Instagram content extractor. Third-party services require official APIs or approved SDKs and remain separate integrations.

## DSP boundary

The Internal Player is the controlled playback path for Outer Sonic DSP. The current service attaches the PCM16 10-band equalizer and tone-enhancer processor to Media3's audio sink. DSP status is reported active only after supported PCM frames reach the processor; passthrough or unsupported formats are not claimed as processed.

Media3 custom audio processors can be connected through the audio sink for PCM playback. Encoded passthrough/offload paths cannot be assumed to traverse that PCM processing chain; unsupported paths must be reported accurately.

## Validation plan

- Local audio selection and playback on the emulator.
- Multiple audio files are queued in selection order.
- Local video opens in the embedded player surface.
- Playback remains active when the player screen is left or the app is backgrounded.
- Pause/resume and seek are reflected by the MediaSession.
- A compatible direct HTTPS stream starts and reports errors cleanly when unsupported.
- Unsupported or inaccessible sources show a user-facing error.


## Stage 3 — PCM equalizer

- A 10-band peaking EQ is attached to the Media3 DefaultAudioSink through a BaseAudioProcessor.
- Bands are centered at 31.25, 62.5, 125, 250, 500, 1k, 2k, 4k, 8k, and 16k Hz; each band is adjustable from -12 dB to +12 dB.
- The processor uses independent Transposed Direct Form II biquad state for every channel and calculates peaking-filter coefficients for the configured sample rate.
- The processor currently accepts PCM16. The sink requests integer output; unsupported encodings are not misinterpreted as PCM16.
- A soft-clip stage reduces high peaks when EQ boosts raise the signal level.
- Built-in starting curves: Flat, Bass+, Vocal, and Bright.
- UI status changes only after the audio processor has received PCM frames. A player that is playing but has not supplied supported PCM is not reported as actively equalized.
- Processing remains limited to Outer Sonic's Internal Player. The app does not claim universal processing of audio from other apps.


## Stage 4 — Dedicated tone enhancers

- Bass Booster is a low-shelf biquad centered at 100 Hz.
- Treble Enhancement is a high-shelf biquad centered at 8 kHz.
- Vocal Enhancement is a peaking biquad centered at 2.5 kHz with Q=0.85 to target the vocal presence region.
- Each enhancer has an independent gain control from -9 dB to +9 dB.
- Non-finite gain values (NaN and positive/negative infinity) fall back to neutral (0 dB) at the DSP boundary. Finite values outside the supported range are clamped to the corresponding limit.
- The master DSP switch bypasses the 10 graphic-EQ bands and all three tone-enhancer stages together.
- Filter states are independent for each PCM channel. Coefficients are recalculated only when settings change, not for every sample.
- Unit tests cover low/high shelf response direction and control clamping.


## Stage 5 — Device Audio Profile and AI Pickup v1

- AI Pickup v1 is an on-device, deterministic recommendation engine. It uses the output class and reported product name exposed by Android; no cloud model or network call is required.
- Supported starting categories include phone speaker, earpiece playback, wired headset/headphones, Bluetooth earbuds/TWS, Bluetooth headphones, Bluetooth speakers, USB audio, and unknown external outputs.
- Names such as AirPods Pro may be classified into the generic TWS category. This is not AirPods-specific calibration.
- The user selects an output from Android's available-output inventory and explicitly applies the recommendation to the Internal Player DSP.
- Android's output inventory is not proof of the currently active media route. The screen states this limitation.
- Profiles are conservative starting curves, not measurements of frequency response, fit, codec, or loudspeaker capability. The 10-band EQ and tone enhancers remain manually adjustable after application.
- Unit tests cover product-name classification, neutral fallback, profile safety bounds, and application of a recommendation to the DSP settings.


## Stage 6 — Local device profile persistence

- Recommended and user-customized profiles are stored in app-private SharedPreferences on the device.
- Each output profile is keyed by output family plus a normalized Android-reported product name. The transient Android device ID is deliberately not used as the persistent key.
- Users can save the current EQ, Bass, Treble, Vocal, and master enabled/bypass state for the selected output, then load it again later.
- Applying the AI Pickup recommendation also saves that recommendation for the selected output.
- Selecting another output loads its saved profile for display; it does not silently apply changes to playback.
- Stored profile data uses a versioned JSON schema and clamps gains to the DSP's supported limits when loading.
- No account, cloud connection, or additional Android permission is required.


## Stage 7 — Automatic output inventory refresh

- The app registers an Android `AudioDeviceCallback` while the main Compose app is active.
- Android-reported output endpoint add/remove events trigger a fresh `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` snapshot on the main thread.
- The observer is unregistered when the app composition is disposed; a manual refresh action remains available in Device Center and Player.
- Player output selection is keyed by output family plus normalized reported name, so a transient `AudioDeviceInfo.id` change does not unnecessarily reset the selected device when the same endpoint reconnects.
- Device inventory events are not treated as proof of the active media route or DSP attachment. The UI continues to distinguish available outputs from the actual processing route.
- The observer uses Android's public audio-device callback API and does not require root, ADB, Shizuku, or an additional permission.


## Stage 8 — Adaptive Integration: Internal Player route observation

- Media3's `DefaultAudioSink` receives a forwarding `AudioOutputProvider` that preserves the normal `AudioTrackAudioOutput` implementation.
- Outer Sonic observes the `AudioTrack` owned by the Internal Player and registers Android's `AudioRouting.OnRoutingChangedListener`.
- While the track is playing, the provider reads `AudioTrack.getRoutedDevice()`; on API 36 and later it reads `getRoutedDevices()` to allow more than one route.
- Route changes are shared with the Player screen. Only one unambiguous route matching exactly one available output can select the AI Pickup target; ambiguous routes are left unchanged.
- Selecting an AI Pickup target does not itself modify DSP settings. Recommended or saved profiles still require an explicit user action; automatic profile application is deferred until a safe opt-in policy and physical-device tests exist.
- Paused/stopped output, unavailable device information, and unsupported output wrappers remain unknown. Connected-device inventory is never substituted for an active track route.
- This integration observes only Outer Sonic's own Media3 Internal Player. It does not inspect or process audio from Spotify, YouTube, games, calls, or other apps.
- Routing callbacks are detached when the underlying audio output is released. No root, ADB, Shizuku, audio-capture permission, or preferred-device override is used.


The route API is intended to identify the current routing of the playing `AudioTrack`; Android documents that the query is valid while the track is playing. This status is not an acoustic measurement and does not prove sound is physically audible at the endpoint.

- A route-owner token prevents delayed callbacks from a released AudioTrack from clearing or replacing the route published by a newer track.
- Pure unit tests cover matching independent of transient Android device ID, and safe handling of multiple routes, duplicate inventory matches, and missing matches.


## Stage 9 — OS ULTRA (OS Virtual Surround v1)

- A dedicated Media3 `BaseAudioProcessor` is inserted after the 10-band EQ in the Internal Player's PCM processor chain.
- The first implementation is a conservative stereo virtualizer: bounded mid/side width extension plus a quiet 5 ms delayed reflection derived from the stereo side component. It does not mix or synthesize discrete surround channels.
- The effect is opt-in and has an independent 0–100% intensity control. It is not coupled to the EQ master switch.
- Only interleaved stereo PCM16 is processed. Mono, multichannel, unsupported encodings, and encoded passthrough are left to Media3's normal bypass path.
- The UI reports the processor as active only after stereo PCM16 frames reach it.
- Device profiles now store the surround toggle and intensity. Profile schema v2 still reads existing v1 profiles; older profiles load with surround disabled.
- This version is stereo virtualization, not HRTF/binaural rendering, head tracking, or a 5.1-channel decoder. Physical listening tests are required before tuning the default intensity or claiming device-specific quality.
- Unit tests cover bit-exact bypass, anti-phase side widening, 5 ms delayed-side reflection at 48 kHz and 44.1 kHz across input-buffer boundaries, bit-exact steady centered-mono preservation (including full-scale samples), unsupported mono/multichannel/float-PCM bypass, intensity bounds, applied-effect reporting, and PCM16 output safety.


## Sound Studio UI — focused workspaces

- The product-facing player experience is named **Sound Studio** and uses the Outer Sonic graphite/cyan identity.
- The Internal Player screen is organized into four in-screen workspaces: **Player**, **Sound**, **Presets**, and **Tools**. The navigation uses 48 dp minimum-height buttons.
- Player owns video preview, now-playing transport, local audio/video selection, direct compatible HTTPS media URLs, and playback status.
- Sound owns the graphic EQ, five-band Parametric EQ, preamp/auto-headroom/limiter status, Bass/Treble/Vocal controls, and an explicit Reset EQ to Flat action.
- Presets owns the 12 original selectable Free recipes, 12 Premium locked previews, and the local Personal Presets library (save/apply/rename/duplicate/favorite/categorize/delete, maximum 50).
- Tools owns the AudioTrack-reported active route, AI Pickup recommendations/profile actions, and OS ULTRA controls.
- Workspace changes only alter which cards are displayed. The parent Internal Player remains composed, so its Media3 controller, playback observation, DSP references, and settings state stay alive while the user switches workspaces.
- OS Virtual Surround v1 remains presented as **OS ULTRA**. Its DSP limits are unchanged: supported stereo PCM16 only, mid/side widening and a low-level 5 ms delayed-side reflection; it is not Dolby processing, HRTF/binaural rendering, or a discrete 5.1 decoder.
- CI runs Compose navigation instrumentation tests on an API 35 Android emulator, verifying that all four workspaces can be selected and that the selected-tab semantics update correctly. Switching workspaces resets the scroll position to the top so each new section opens predictably.
- Manual TalkBack, dynamic type, landscape, and compact-screen checks still require device validation. The emulator journey test does not replace real-device playback or accessibility acceptance.

## Stage 10 — Five-band parametric EQ v1

- Five configurable second-order biquad bands are available in the Internal Player: PEAK, LOW SHELF, and HIGH SHELF.
- Each band has enable/bypass, logarithmic frequency control (20 Hz–20 kHz), gain (-12 dB to +12 dB), and Q for PEAK or shelf slope (S) for shelf filters.
- The filters are processed in the PCM16 DSP chain after the 10-band graphic EQ and before the vocal/treble enhancer stages.
- Parameter changes are smoothed at the existing approximately 1 ms coefficient-update cadence. Changing filter topology resets only that band's state and fades its gain in from zero.
- Automatic headroom includes the response of all enabled parametric bands together with graphic EQ and tone enhancers.
- Per-output profile storage schema v4 persists all five bands. Existing v1–v3 profiles remain readable and load with neutral/disabled parametric bands.
- This development build exposes the controls while production Premium entitlement/billing remains unimplemented. Processing remains limited to supported PCM16 playback inside Outer Sonic.
- Unit tests cover PEAK response, low/high shelf response, parameter bounds, smoothing, combined headroom, and application of device profiles.

## Personal presets — local v1

- Personal presets store the full Internal Player EQ state: enabled/bypass, 10 graphic-EQ gains, Bass, Treble, Vocal, preamp, auto-headroom preference, and five parametric filters.
- Storage is app-private SharedPreferences with a versioned JSON document; it is offline-first and limited to 50 local presets.
- Users can save the current sound, apply a saved preset, rename, duplicate, favorite, categorize, and delete.
- Values are sanitized to DSP bounds on save/load/apply. Personal presets are not device-calibration profiles and do not include OS ULTRA spatial state.
- Unit tests cover store CRUD and JSON round-trip using an in-memory preferences adapter, alongside settings sanitization and processor-snapshot round-trip. The actual Android SharedPreferences adapter still needs real-device persistence smoke testing.
- Cloud sync, account backup, and import/export are not implemented in this increment.
