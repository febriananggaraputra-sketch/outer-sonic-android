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

The internal player is the controlled playback path for later DSP integration. This stage does not yet attach the Outer Sonic equalizer, bass, vocal, limiter, or surround processors. The UI labels DSP as inactive until the audio processor chain is implemented and verified.

Media3 custom audio processors can be connected through the audio sink for PCM playback. Encoded passthrough/offload paths cannot be assumed to traverse that PCM processing chain; unsupported paths must be reported accurately.

## Validation plan

- Local audio selection and playback on the emulator.
- Multiple audio files are queued in selection order.
- Local video opens in the embedded player surface.
- Playback remains active when the player screen is left or the app is backgrounded.
- Pause/resume and seek are reflected by the MediaSession.
- A compatible direct HTTPS stream starts and reports errors cleanly when unsupported.
- Unsupported or inaccessible sources show a user-facing error.
