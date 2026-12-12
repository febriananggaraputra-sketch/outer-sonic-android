# Outer Sonic — Preset Studio Catalogue

## Catalogue rules

- All built-in recipes are original Outer Sonic candidate EQ recipes.
- Each vector uses the exact graphic EQ order: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz.
- Candidate vectors are not measured headphone correction, AutoEQ data, or acoustic calibration.
- Free entries are selectable in the current Internal Player.
- Premium entries are visible previews only. There is no production Play Billing entitlement, purchase, or unlock path in this build; Premium previews cannot be applied by the DSP processor.
- Planned entries remain unavailable until their required modules are implemented and validated.
- Personal preset create/save/rename/duplicate/favorite/categorize/delete is a separate follow-up; Custom Signature is a placeholder for that workflow.

## Free catalogue

| ID | Preset | Category | 10-band gain vector (dB) | Purpose |
|---|---|---|---|---|
| `flat-reference` | Flat Reference | Reference | 0,0,0,0,0,0,0,0,0,0 | Exact neutral reset |
| `balanced-daily` | Balanced Daily | Daily | 1,1,0,-1,0,0,1,1,0,-1 | Mild all-round listening |
| `clean-bass` | Clean Bass | Bass | 2,2,1,-1,-1,0,0,0,0,0 | Tight low end without a large boom |
| `deep-bass` | Deep Bass | Bass | 4,3,2,0,-1,-1,0,0,0,-1 | Sub/low bass emphasis with restrained mids |
| `pop-energy` | Pop Energy | Pop | 1,2,2,1,0,0,1,2,1,0 | Modern pop presence |
| `rock-punch` | Rock Punch | Rock | 3,2,1,-1,-1,0,2,2,1,0 | Kick and guitar presence |
| `jazz-warmth` | Jazz Warmth | Jazz | 2,1,0,1,0,0,1,1,1,0 | Warm body with smooth detail |
| `classical-natural` | Classical Natural | Classical | 1,1,0,0,0,-1,0,1,1,1 | Open orchestral balance |
| `acoustic-natural` | Acoustic Natural | Acoustic | 1,0,1,1,1,1,0,0,1,0 | String and vocal body |
| `vocal-focus` | Vocal Focus | Voice | -2,-1,0,1,2,3,2,1,0,-1 | Speech and lead-vocal presence |
| `podcast-clarity` | Podcast Clarity | Speech | -3,-2,-1,0,2,3,2,0,-1,-2 | Spoken-word intelligibility |
| `phone-speaker-safe` | Phone Speaker Safe | Output | -5,-3,-1,0,0,1,1,0,-1,-2 | Reduce infrasonic load on small phone speakers |

## Premium catalogue — locked previews

| ID | Preset | Category | 10-band gain vector (dB) | Availability / dependency |
|---|---|---|---|---|
| `studio-reference` | Studio Reference | Reference | 0,0,0,0,0,0,0,0,0,0 | Preview; Graphic + Parametric EQ |
| `sub-bass-texture` | Sub Bass Texture | Bass | 4,4,2,0,-1,-1,0,0,0,-1 | Preview |
| `electronic-impact` | Electronic Impact | Electronic | 3,3,1,-1,-2,-1,1,2,2,1 | Preview |
| `cinematic-dialogue` | Cinematic Dialogue | Cinema | -2,-1,-1,0,1,2,3,2,0,-1 | Preview |
| `orchestral-depth` | Orchestral Depth | Orchestral | 2,1,0,-1,0,-1,1,2,1,2 | Preview |
| `acoustic-detail-pro` | Acoustic Detail Pro | Acoustic | 0,-1,-1,0,1,2,2,1,0,0 | Preview |
| `vocal-presence-pro` | Vocal Presence Pro | Voice | -1,-1,0,1,2,3,3,1,0,-1 | Preview |
| `night-listening` | Night Listening | Daily | 2,1,0,1,2,2,1,0,-1,-2 | Planned; requires volume-aware equal-loudness support |
| `gaming-clarity` | Gaming Clarity | Gaming | 0,-1,-2,-1,0,1,3,3,2,0 | Preview; does not create positional audio |
| `live-stage` | Live Stage | Stage | 1,0,0,-1,0,0,1,2,1,0 | Planned; requires validated OS ULTRA renderer |
| `cinema-spatial` | Cinema Spatial | Cinema | -1,0,0,0,1,1,1,0,0,-1 | Planned; requires validated OS ULTRA renderer |
| `custom-signature` | Custom Signature | Personal | User-defined | Personal-preset workflow placeholder; no baked curve |

## Technical metadata and validation

Every enum entry carries a stable ID, tier, category, required DSP modules, availability state, version, and validation status. The current built-in vectors are marked “Candidate · not measured”. Automated tests validate vector shape, finite values, DSP bounds, unique IDs/labels, tier counts, and that Premium/Planned/Personal-only entries cannot be selected through the current processor.

Automatic headroom remains part of the existing DSP chain when a Free curve is applied. A CI pass verifies the configured build/lint/unit tests and debug APK assembly only; it does not prove acoustic quality or output-device correction.

## Not yet implemented

- Personal preset create/save/rename/duplicate/favorite/categorize/delete.
- Import/export with schema validation.
- Play Billing entitlement and purchase restoration.
- Measured combined-response reports and level-matched listening validation before preset recipes are marketed as tested.
