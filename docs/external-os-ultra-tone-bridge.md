# OS ULTRA external tonal profile bridge

## Scope

An implemented OS ULTRA preset selection is shared with External Audio. If a native external EQ controller is already active, the selected preset is applied immediately. Otherwise the preset ID is persisted and is used when the user starts External Audio later.

## Signal conversion

The Internal Player's 10-band graphic EQ and five PEQ filters are combined with `EqualizerResponseAnalyzer` at a 96 kHz reference rate. The response is sampled at Outer Sonic's ten EQ anchors, then interpolated and clamped to the center frequencies and millibel range reported by Android's native `Equalizer` instance. Positive response peaks are offset down because the native effect has no separate preamp control.

This is a best-fit tonal approximation to the device's available native bands. The native effect may expose five or another number of bands; its frequency centers and range are queried at runtime. The mapping does not bypass or replace Android audio routing.

## Explicit limitations

- Only catalog entries marked `AVAILABLE` may be mapped. Planned and Personal-only recipes remain unavailable.
- The device-native external effect cannot reproduce the Internal Player's separate OS ULTRA stereo widening/reflection stage, HRTF, binaural rendering, head tracking, or multichannel/object audio.
- PEQ detail is folded into the available native band response; narrow Q detail cannot be preserved exactly.
- A controller state or band readback is not proof of an audible path. Physical A/B validation remains specific to each handset, app, and output route.
- User Bypass remains sticky. Choosing a new recipe while bypassed only queues the selection; it is applied when Resume is pressed.

## Verification

Unit tests cover the Hip Hop Studio Pro curve, PEQ contribution, safe no-positive-boost output, and rejection of planned spatial recipes. GitHub Actions must pass build, lint, JVM and API 35 emulator tests. Physical Spotify/YouTube tests are separate evidence and must be recorded independently.