# Outer Sonic — Preset Studio Catalogue

## Catalogue rules

- All built-in recipes are original Outer Sonic candidate EQ recipes.
- Each vector uses the exact graphic EQ order: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz.
- Candidate vectors are not measured headphone correction, AutoEQ data, or acoustic calibration.
- Free entries are selectable in the current Internal Player.
- Premium entries are visible previews only. There is no production Play Billing entitlement, purchase, or unlock path in this build; Premium previews cannot be applied by the DSP processor.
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
