# Outer Sonic — Preset Studio Catalogue

## Catalogue rules

- All built-in recipes are original Outer Sonic candidate EQ recipes.
- Each vector uses the exact graphic EQ order: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz.
- Candidate vectors are not measured headphone correction, AutoEQ data, or acoustic calibration.
- Free entries are selectable in the current Internal Player.
- Premium entries are locked previews in normal/release builds; there is no production Play Billing entitlement, purchase, or unlock path. Debug builds include an explicit, opt-in QA switch that applies only Premium entries marked `AVAILABLE` through the existing 10-band Internal Player EQ. This is not a paid entitlement, is held only in memory for the current app session, and does not unlock `PLANNED` or `PERSONAL_ONLY` entries.
- Planned entries remain unavailable until their required modules are implemented and validated.
- Personal Presets are implemented as a local, offline-first library in the Internal Player. Users can save the current sound, apply a saved preset, rename, duplicate, favorite, categorize, and delete presets. The library is limited to 50 entries and stored in app-private SharedPreferences.
- A personal preset stores the EQ enabled state, all ten graphic EQ gains, Bass, Treble, Vocal, manual preamp, auto-headroom preference, and all five Parametric EQ bands. OS ULTRA spatial state is deliberately separate.
- Saved values are sanitized against DSP bounds before they are applied. Personal preset storage is local to this app installation; it is not cloud-synced.
- Custom Signature is a personal-only catalogue entry without a baked curve. Users create their own signature through the Personal Presets save-current-sound workflow.

## Free catalogue

| ID | Preset | Category | 10-band gain vector (dB) | Purpose |
|---|---|---|---|---|
| flat-reference | Flat Reference | Reference | 0,0,0,0,0,0,0,0,0,0 | Exact neutral reset |
| balanced-daily | Balanced Daily | Daily | 1,1,0,-1,0,0,1,1,0,-1 | Mild all-round listening |
| clean-bass | Clean Bass | Bass | 2,2,1,-1,-1,0,0,0,0,0 | Tight low end without a large boom |
| deep-bass | Deep Bass | Bass | 4,3,2,0,-1,-1,0,0,0,-1 | Sub/low bass emphasis with restrained mids |
| pop-energy | Pop Energy | Pop | 1,2,2,1,0,0,1,2,1,0 | Modern pop presence |
| hip-hop-groove | Hip Hop Groove | Hip Hop | 1.5,2.2,1.5,-1,-0.5,0,0.8,1,0.4,0 | Punchy kick/bass and clear rap vocals with restrained treble |
| karaoke-clean | Karaoke Clean | Karaoke | -2,-1,0,-1.5,-0.8,0.7,1.5,1.2,0.4,-0.5 | Backing-track playback clarity; no microphone processing |
| remix-pulse | Remix Pulse | Remix | 2,2.8,1.8,-1.2,-0.8,0.2,1,1.2,0.6,0 | DJ/dugem/Lampung-style remix punch with controlled mids and clear leads |
| rock-punch | Rock Punch | Rock | 3,2,1,-1,-1,0,2,2,1,0 | Kick and guitar presence |
| jazz-warmth | Jazz Warmth | Jazz | 2,1,0,1,0,0,1,1,1,0 | Warm body with smooth detail |
| classical-natural | Classical Natural | Classical | 1,1,0,0,0,-1,0,1,1,1 | Open orchestral balance |
| acoustic-natural | Acoustic Natural | Acoustic | 1,0,1,1,1,1,0,0,1,0 | String and vocal body |
| vocal-focus | Vocal Focus | Voice | -2,-1,0,1,2,3,2,1,0,-1 | Speech and lead-vocal presence |
| podcast-clarity | Podcast Clarity | Speech | -3,-2,-1,0,2,3,2,0,-1,-2 | Spoken-word intelligibility |
| phone-speaker-safe | Phone Speaker Safe | Output | -5,-3,-1,0,0,1,1,0,-1,-2 | Reduce infrasonic load on small phone speakers |

## Premium catalogue — locked previews

| ID | Preset | Category | 10-band gain vector (dB) | Availability / dependency |
|---|---|---|---|---|
| studio-reference | Studio Reference | Reference | 0,0,0,0,0,0,0,0,0,0 | Preview; Graphic + Parametric EQ |
| sub-bass-texture | Sub Bass Texture | Bass | 4,4,2,0,-1,-1,0,0,0,-1 | Preview |
| hip-hop-studio-pro | Hip Hop Studio Pro | Hip Hop | 2.5,3,1.7,-1.4,-0.8,0.2,1.1,1.5,0.7,0.2 | Locked Premium preview; refined low-mid and vocal/snare balance |
| karaoke-studio-pro | Karaoke Studio Pro | Karaoke | -2.5,-1.4,-0.2,-1.8,-1,0.9,1.8,1.4,0.3,-0.4 | Locked Premium preview; five-band PEQ for backing-track playback only |
| remix-pulse-pro | Remix Pulse Pro | Remix | 2.6,3.2,2,-1.5,-0.9,0.3,1.2,1.5,0.8,0.2 | Locked Premium preview; five-band PEQ for deeper low-end definition and smoother leads |
| electronic-impact | Electronic Impact | Electronic | 3,3,1,-1,-2,-1,1,2,2,1 | Preview |
| cinematic-dialogue | Cinematic Dialogue | Cinema | -2,-1,-1,0,1,2,3,2,0,-1 | Preview |
| orchestral-depth | Orchestral Depth | Orchestral | 2,1,0,-1,0,-1,1,2,1,2 | Preview |
| acoustic-detail-pro | Acoustic Detail Pro | Acoustic | 0,-1,-1,0,1,2,2,1,0,0 | Preview |
| vocal-presence-pro | Vocal Presence Pro | Voice | -1,-1,0,1,2,3,3,1,0,-1 | Preview |
| night-listening | Night Listening | Daily | 2,1,0,1,2,2,1,0,-1,-2 | Planned; requires volume-aware equal-loudness support |
| gaming-clarity | Gaming Clarity | Gaming | 0,-1,-2,-1,0,1,3,3,2,0 | Preview; does not create positional audio |
| live-stage | Live Stage | Stage | 1,0,0,-1,0,0,1,2,1,0 | Planned; requires validated OS ULTRA renderer |
| cinema-spatial | Cinema Spatial | Cinema | -1,0,0,0,1,1,1,0,0,-1 | Planned; requires validated OS ULTRA renderer |
| custom-signature | Custom Signature | Personal | User-defined | Personal-only; no baked curve; use the Personal Presets workflow |


## Karaoke preset pair — backing-track playback only

The Karaoke pair shapes the playback of a karaoke song or backing track inside Outer Sonic's Internal Player. It does **not** process a microphone input, remove lead vocals, add live reverb/echo, or provide vocal monitoring.

- **Karaoke Clean · Free:** reduces low-frequency rumble and low-mid buildup while adding restrained 1–4 kHz presence. It uses the 10-band graphic EQ with automatic headroom and the existing sample-peak limiter.
- **Karaoke Studio Pro · Premium:** adds five mild PEQ contours to the graphic curve: a 72 Hz low-shelf cut (-0.5 dB), 280 Hz body cut (-0.6 dB), 1.8 kHz and 3.2 kHz presence lifts (+0.4/+0.5 dB), and a 9.5 kHz high-shelf trim (-0.3 dB). The combined response is included in automatic headroom.
- Premium remains a locked production preview. The explicit Debug QA path may audition it for engineering validation only.
- Both curves are candidate recipes, not measured vocal microphones, room correction, or claims that the track's original vocals are removed.

## Hip Hop preset pair — Dr. Dre-inspired mixing principles

These original Outer Sonic recipes take inspiration from broad hip-hop mixing priorities associated with polished West Coast records: firm kick/sub-bass, controlled low-mid buildup, centered and intelligible rap vocals, snare presence, and smooth high frequencies. They are **not** Dr. Dre presets, replicas of any particular record, official manufacturer tuning, or an affiliation/endorsement.

- **Hip Hop Groove · Free:** a moderate 31–125 Hz lift, restrained 250–500 Hz region, and a little 2–4 kHz presence. It uses the existing 10-band graphic EQ, automatic headroom and sample-peak limiter.
- **Hip Hop Studio Pro · Premium:** a fuller low-bass foundation, controlled low-mid contour, and refined vocal/snare presence. In addition to its 10-band graphic-EQ curve, the QA candidate carries five PEQ filters: a subtle 58 Hz low shelf (+0.5 dB), 180 Hz and 310 Hz low-mid cuts (-0.8/-0.6 dB), a 2.4 kHz presence lift (+0.5 dB), and a gentle 10 kHz high-shelf trim (-0.3 dB). The combined graphic + parametric response is included in automatic headroom calculation.
- In production builds the Premium entry remains a locked preview until a real entitlement/Billing path exists. The Debug-only QA switch can audition it for internal validation.
- The Free profile uses the 10-band graphic EQ; the Premium QA candidate adds five-band parametric shaping within the existing DSP engine. Both retain automatic headroom and the sample-peak limiter. Premium remains unavailable in production until verified Billing/entitlement support exists.
- Both profiles remain **candidate · not measured**. Automatic headroom is retained; neither profile is a measured mastering chain or headphone calibration. Final release requires response/peak measurements and level-matched listening on physical speakers, headphones and Bluetooth routes.

## Remix preset pair — DJ, dugem and Lampung-style remix playback

The Remix pair is designed for bass-forward DJ/dance edits, dugem playback, and Lampung-style remix/dangdut-remix tracks. The tuning goal is a firm low-end pulse and kick impact, less 250–500 Hz congestion, audible lead vocals/synths, and restrained upper treble so percussion stays clear rather than sharp.

- **Remix Pulse · Free:** uses the existing 10-band graphic EQ only. Its 31–125 Hz lift adds weight and kick punch; the 250–500 Hz cuts reduce low-mid buildup; mild 2–4 kHz presence helps vocals and lead synths remain audible. The 8–16 kHz region is deliberately restrained.
- **Remix Pulse Pro · Premium:** keeps a slightly more developed 10-band contour and adds five mild PEQ filters: 58 Hz low shelf (+0.3 dB), 190 Hz low-mid cut (-0.7 dB), 330 Hz low-mid cut (-0.5 dB), 2.8 kHz presence lift (+0.4 dB), and 9.5 kHz high-shelf trim (-0.3 dB). The combined graphic + parametric response contributes to the existing automatic-headroom calculation.
- Both recipes preserve the existing automatic headroom and sample-peak limiter. They do not add a subwoofer synthesizer, loudness maximizer, multiband compressor, or any new DSP effect.
- Premium remains a locked production preview until a real Billing/entitlement path exists. The explicit Debug-only QA path may audition the available Premium candidate; this is not a paid entitlement.
- Both are **candidate · not measured**. "Lampung-style remix" describes a listening target, not a claim that every regional remix mix has the same master. Final tuning needs level-matched listening on the phone speaker, AirPods Pro, Bluetooth speaker and a suitable PA/car route, while watching clipping/headroom and listening fatigue.

## Premium OS ULTRA v1 stereo scene starting levels

Nine existing Premium recipes now include conservative OS ULTRA v1 scene metadata. Selecting an available scene in the OS ULTRA collection applies its EQ recipe and enables the Internal Player stereo renderer at the starting intensity below. The manually selected output-tuning profile is preserved.

| Premium scene | Starting intensity | Scope |
|---|---:|---|
| Hip Hop Studio Pro | 24% | Bass-focused stereo playback |
| Karaoke Studio Pro | 12% | Backing-track playback only; no microphone processing or vocal removal |
| Remix Pulse Pro | 24% | DJ/dance remix stereo playback |
| Electronic Impact | 20% | Rhythm/transient stereo presentation |
| Cinematic Dialogue | 28% | Stereo film playback; no 5.1 decoding |
| Orchestral Depth | 22% | Stereo orchestral presentation |
| Acoustic Detail Pro | 18% | Stereo acoustic playback |
| Vocal Presence Pro | 12% | Stereo lead-vocal presentation |
| Gaming Clarity | 16% | Stereo detail only; no HRTF or positional-accuracy claim |

Percentages are adjustable candidate starting points, not measured device tuning or acoustic calibration. The scene changes only the renderer's enabled state and intensity; the manually selected General Stereo, Headphones / TWS, or Stereo Speakers output profile is preserved. OS ULTRA v1 remains bounded stereo mid/side widening plus a subtle 5 ms delayed-side reflection; it is not HRTF/binaural, Dolby Atmos, discrete 5.1, or object-based rendering.

The mapping applies only to supported stereo PCM16 playback in Outer Sonic's Internal Player. The tonal EQ may still be forwarded to an available native external-EQ bridge, but this change does not provide spatial processing to third-party apps. Production Premium recipes remain gated by verified membership/Owner permissions; Debug-only access is a QA path, not billing.

## Hybrid signature design — planned, not yet wired into the app catalogue

The live Kotlin catalogue now contains 15 Free and 15 Premium entries, including the Hip Hop, Karaoke and Remix pairs. The hybrid recipes below remain design candidates only until source code, bounds tests, DSP response measurements and physical listening validation are complete.

| Tier / candidate | 31 | 62 | 125 | 250 | 500 | 1k | 2k | 4k | 8k | 16k |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Hybrid Lite · Free candidate (dB) | +1.5 | +1.5 | +0.5 | -0.8 | -0.3 | +0.4 | +0.8 | +1.0 | +0.8 | +0.4 |
| OS Signature Hybrid · Premium candidate (dB) | +2.8 | +2.4 | +0.4 | -1.8 | -0.4 | +0.8 | +1.8 | +2.2 | +1.8 | +1.2 |

These are independently softened starting points, **not final or measured settings**. The Premium distinction is not merely a stronger curve:
- **Hybrid Lite:** 10-band EQ/tone only, common automatic headroom and sample-peak safety limiter; no spatial renderer, HRTF/convolver or advanced dynamics.
- **OS Signature Hybrid / OS ULTRA:** advanced parametric shaping, controlled dynamics and a spatial layer only when the relevant OS ULTRA renderer and output route have passed their own tests. HRTF/convolver remains gated on licensed measurements and latency/mono/phase validation.
- Both tiers keep Flat Reference, full bypass and clipping protection. The profile must not stack an extra Bass Boost on top of its bass shelf by default.

### User-supplied tonal references (benchmark only)

The following 10-band vectors came from browser material supplied for this project. They are **not official Dolby/Dr. Dre/Beats tuning standards**, manufacturer measurements, or approved production preset data. Retain them as comparative reference targets only; do not ship them unchanged.

- Dr. Dre / Beats-style reference: `+5.5, +4.5, +2.0, -2.5, -1.5, +0.5, +2.0, +3.0, +4.0, +4.5 dB`.
- Dolby-style clarity/spatial reference: `+3.5, +2.0, -1.0, -2.0, -0.5, +1.5, +3.0, +2.5, +4.0, +5.0 dB`.
- User's combined hybrid reference: `+5.0, +4.0, +0.5, -2.5, -1.0, +1.0, +3.0, +3.0, +4.0, +5.0 dB`.

The supplied fixed -4 to -6 dB preamp advice is not a universal rule. Outer Sonic must calculate headroom from the **combined active filter response** and retain limiter protection. A separate Bass Boost must not double the low-frequency emphasis. Treble and spatial intensity remain conservative until validated on real outputs.

## Technical metadata and validation

Every built-in entry carries a stable ID, tier, category, required DSP modules, availability state, version, and validation status. Current built-in vectors are marked “Candidate · not measured”. Automated tests validate vector shape, finite values, DSP bounds, unique IDs/labels, tier counts, and that Premium, Planned, and Personal-only entries cannot be selected through the current built-in preset processor.

Unit tests cover Personal Preset CRUD and JSON encode/decode through an in-memory preferences adapter, plus settings sanitization and processor-snapshot round-trip. These tests exercise the store's persistence logic, not Android's actual SharedPreferences implementation; real-device persistence still needs a dedicated Android runtime smoke test.

Automatic headroom remains part of the existing DSP chain when an eligible preset is applied. A successful CI run verifies only the configured build, lint, unit-test, and debug APK assembly tasks; it does not prove acoustic quality or output-device correction.

## Not yet implemented

- Cloud sync and account backup for personal presets.
- Import/export with schema validation.
- Play Billing entitlement, purchase, and purchase restoration.
- On-device or instrumentation smoke tests for the Android SharedPreferences adapter and persistence across app restarts.
- Measured combined-response reports and level-matched listening validation before preset recipes are marketed as tested.
