package com.outersonic.app.audio

/**
 * Original Outer Sonic 10-band starter recipes. These curves are candidate
 * listening recipes, not measured headphone correction or acoustic calibration.
 *
 * The catalogue exposes Premium entries as locked previews until a real
 * Play Billing entitlement path exists. Only selectable Free presets can be
 * applied by the current DSP processor.
 */
enum class PresetTier(val label: String) {
    FREE("Free"),
    PREMIUM("Premium")
}

enum class PresetCategory(val label: String) {
    REFERENCE("Reference"),
    DAILY("Daily"),
    BASS("Bass"),
    POP("Pop"),
    HIP_HOP("Hip Hop"),
    KARAOKE("Karaoke"),
    REMIX("Remix"),
    ROCK("Rock"),
    JAZZ("Jazz"),
    CLASSICAL("Classical"),
    ACOUSTIC("Acoustic"),
    VOICE("Voice"),
    SPEECH("Speech"),
    OUTPUT("Output"),
    ELECTRONIC("Electronic"),
    CINEMA("Cinema"),
    ORCHESTRAL("Orchestral"),
    GAMING("Gaming"),
    STAGE("Stage"),
    PERSONAL("Personal")
}

enum class PresetAvailability(val label: String) {
    AVAILABLE("Available"),
    PLANNED("Planned"),
    PERSONAL_ONLY("Personal preset")
}

enum class PresetValidationStatus(val label: String) {
    CANDIDATE_NOT_MEASURED("Candidate · not measured")
}

enum class EqualizerPreset(
    val id: String,
    val label: String,
    val description: String,
    val gainsDb: List<Float>,
    val tier: PresetTier = PresetTier.FREE,
    val category: PresetCategory = PresetCategory.DAILY,
    val availability: PresetAvailability = PresetAvailability.AVAILABLE,
    val requiredModules: Set<String> = setOf("graphic-eq"),
    val version: Int = 1,
    val validationStatus: PresetValidationStatus = PresetValidationStatus.CANDIDATE_NOT_MEASURED,
    val parametricFilters: List<ParametricEqBand> = ParametricEqDefaults.create(),
    /** Conservative OS ULTRA v1 starting level for this Premium stereo scene. */
    val osUltraIntensityPercent: Float? = null
) {
    FLAT_REFERENCE(
        "flat-reference", "Flat Reference", "Exact neutral reset",
        listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        PresetTier.FREE, PresetCategory.REFERENCE
    ),
    BALANCED_DAILY(
        "balanced-daily", "Balanced Daily", "Mild all-round listening",
        listOf(1f, 1f, 0f, -1f, 0f, 0f, 1f, 1f, 0f, -1f),
        PresetTier.FREE, PresetCategory.DAILY
    ),
    CLEAN_BASS(
        "clean-bass", "Clean Bass", "Tight low end without a large boom",
        listOf(2f, 2f, 1f, -1f, -1f, 0f, 0f, 0f, 0f, 0f),
        PresetTier.FREE, PresetCategory.BASS
    ),
    DEEP_BASS(
        "deep-bass", "Deep Bass", "Sub/low bass emphasis with restrained mids",
        listOf(4f, 3f, 2f, 0f, -1f, -1f, 0f, 0f, 0f, -1f),
        PresetTier.FREE, PresetCategory.BASS
    ),
    POP_ENERGY(
        "pop-energy", "Pop Energy", "Modern pop presence",
        listOf(1f, 2f, 2f, 1f, 0f, 0f, 1f, 2f, 1f, 0f),
        PresetTier.FREE, PresetCategory.POP
    ),
    HIP_HOP_GROOVE(
        "hip-hop-groove", "Hip Hop Groove",
        "Punchy kick and tight bass with clear rap vocals",
        listOf(1.5f, 2.2f, 1.5f, -1f, -0.5f, 0f, 0.8f, 1f, 0.4f, 0f),
        PresetTier.FREE, PresetCategory.HIP_HOP
    ),
    KARAOKE_CLEAN(
        "karaoke-clean", "Karaoke Clean",
        "Clear backing-track playback with controlled low end; no microphone processing",
        listOf(-2f, -1f, 0f, -1.5f, -0.8f, 0.7f, 1.5f, 1.2f, 0.4f, -0.5f),
        PresetTier.FREE, PresetCategory.KARAOKE
    ),
    REMIX_PULSE(
        "remix-pulse", "Remix Pulse",
        "Punchy DJ, dugem, and Lampung-style remix bass with clear lead vocals and controlled percussion",
        listOf(2f, 2.8f, 1.8f, -1.2f, -0.8f, 0.2f, 1f, 1.2f, 0.6f, 0f),
        PresetTier.FREE, PresetCategory.REMIX
    ),
    ROCK_PUNCH(
        "rock-punch", "Rock Punch", "Kick and guitar presence",
        listOf(3f, 2f, 1f, -1f, -1f, 0f, 2f, 2f, 1f, 0f),
        PresetTier.FREE, PresetCategory.ROCK
    ),
    JAZZ_WARMTH(
        "jazz-warmth", "Jazz Warmth", "Warm body with smooth detail",
        listOf(2f, 1f, 0f, 1f, 0f, 0f, 1f, 1f, 1f, 0f),
        PresetTier.FREE, PresetCategory.JAZZ
    ),
    CLASSICAL_NATURAL(
        "classical-natural", "Classical Natural", "Open orchestral balance",
        listOf(1f, 1f, 0f, 0f, 0f, -1f, 0f, 1f, 1f, 1f),
        PresetTier.FREE, PresetCategory.CLASSICAL
    ),
    ACOUSTIC_NATURAL(
        "acoustic-natural", "Acoustic Natural", "String and vocal body",
        listOf(1f, 0f, 1f, 1f, 1f, 1f, 0f, 0f, 1f, 0f),
        PresetTier.FREE, PresetCategory.ACOUSTIC
    ),
    VOCAL_FOCUS(
        "vocal-focus", "Vocal Focus", "Speech and lead-vocal presence",
        listOf(-2f, -1f, 0f, 1f, 2f, 3f, 2f, 1f, 0f, -1f),
        PresetTier.FREE, PresetCategory.VOICE
    ),
    PODCAST_CLARITY(
        "podcast-clarity", "Podcast Clarity", "Spoken-word intelligibility",
        listOf(-3f, -2f, -1f, 0f, 2f, 3f, 2f, 0f, -1f, -2f),
        PresetTier.FREE, PresetCategory.SPEECH
    ),
    PHONE_SPEAKER_SAFE(
        "phone-speaker-safe", "Phone Speaker Safe", "Reduce infrasonic load on small phone speakers",
        listOf(-5f, -3f, -1f, 0f, 0f, 1f, 1f, 0f, -1f, -2f),
        PresetTier.FREE, PresetCategory.OUTPUT
    ),

    STUDIO_REFERENCE(
        "studio-reference", "Studio Reference", "Neutral reference workspace with advanced EQ controls",
        listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        PresetTier.PREMIUM, PresetCategory.REFERENCE, PresetAvailability.AVAILABLE,
        setOf("graphic-eq", "parametric-eq")
    ),
    SUB_BASS_TEXTURE(
        "sub-bass-texture", "Sub Bass Texture", "Deep electronic bass with controlled midrange",
        listOf(4f, 4f, 2f, 0f, -1f, -1f, 0f, 0f, 0f, -1f),
        PresetTier.PREMIUM, PresetCategory.BASS
    ),
    HIP_HOP_STUDIO_PRO(
        "hip-hop-studio-pro", "Hip Hop Studio Pro",
        "Fuller sub weight, cleaner low mids, and refined vocal/snare detail",
        listOf(2.5f, 3f, 1.7f, -1.4f, -0.8f, 0.2f, 1.1f, 1.5f, 0.7f, 0.2f),
        PresetTier.PREMIUM, PresetCategory.HIP_HOP,
        requiredModules = setOf("graphic-eq", "parametric-eq", "os-ultra-v1-stereo"),
        parametricFilters = listOf(
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.LOW_SHELF,
                frequencyHz = 58f, q = 0.7f, gainDb = 0.5f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.PEAK,
                frequencyHz = 180f, q = 0.9f, gainDb = -0.8f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.PEAK,
                frequencyHz = 310f, q = 1.1f, gainDb = -0.6f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.PEAK,
                frequencyHz = 2_400f, q = 0.9f, gainDb = 0.5f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.HIGH_SHELF,
                frequencyHz = 10_000f, q = 0.7f, gainDb = -0.3f
            )
        ),
        osUltraIntensityPercent = 24f
    ),
    KARAOKE_STUDIO_PRO(
        "karaoke-studio-pro", "Karaoke Studio Pro",
        "Refined backing-track playback with advanced presence shaping; no microphone processing or vocal removal",
        listOf(-2.5f, -1.4f, -0.2f, -1.8f, -1f, 0.9f, 1.8f, 1.4f, 0.3f, -0.4f),
        PresetTier.PREMIUM, PresetCategory.KARAOKE,
        requiredModules = setOf("graphic-eq", "parametric-eq", "os-ultra-v1-stereo"),
        parametricFilters = listOf(
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.LOW_SHELF,
                frequencyHz = 72f, q = 0.7f, gainDb = -0.5f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.PEAK,
                frequencyHz = 280f, q = 0.9f, gainDb = -0.6f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.PEAK,
                frequencyHz = 1_800f, q = 1f, gainDb = 0.4f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.PEAK,
                frequencyHz = 3_200f, q = 1.2f, gainDb = 0.5f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.HIGH_SHELF,
                frequencyHz = 9_500f, q = 0.7f, gainDb = -0.3f
            )
        ),
        osUltraIntensityPercent = 12f
    ),
    REMIX_PULSE_PRO(
        "remix-pulse-pro", "Remix Pulse Pro",
        "Refined low-end definition, cleaner low mids, and smooth lead/percussion detail for DJ and dance remixes",
        listOf(2.6f, 3.2f, 2f, -1.5f, -0.9f, 0.3f, 1.2f, 1.5f, 0.8f, 0.2f),
        PresetTier.PREMIUM, PresetCategory.REMIX,
        requiredModules = setOf("graphic-eq", "parametric-eq", "os-ultra-v1-stereo"),
        parametricFilters = listOf(
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.LOW_SHELF,
                frequencyHz = 58f, q = 0.7f, gainDb = 0.3f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.PEAK,
                frequencyHz = 190f, q = 0.9f, gainDb = -0.7f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.PEAK,
                frequencyHz = 330f, q = 1.1f, gainDb = -0.5f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.PEAK,
                frequencyHz = 2_800f, q = 1f, gainDb = 0.4f
            ),
            ParametricEqBand(
                enabled = true, type = ParametricFilterType.HIGH_SHELF,
                frequencyHz = 9_500f, q = 0.7f, gainDb = -0.3f
            )
        ),
        osUltraIntensityPercent = 24f
    ),
    ELECTRONIC_IMPACT(
        "electronic-impact", "Electronic Impact", "Rhythm and transient presence",
        listOf(3f, 3f, 1f, -1f, -2f, -1f, 1f, 2f, 2f, 1f),
        PresetTier.PREMIUM, PresetCategory.ELECTRONIC,
        requiredModules = setOf("graphic-eq", "os-ultra-v1-stereo"),
        osUltraIntensityPercent = 20f
    ),
    CINEMATIC_DIALOGUE(
        "cinematic-dialogue", "Cinematic Dialogue", "Dialogue-first stereo film playback; no 5.1 decoding",
        listOf(-2f, -1f, -1f, 0f, 1f, 2f, 3f, 2f, 0f, -1f),
        PresetTier.PREMIUM, PresetCategory.CINEMA,
        requiredModules = setOf("graphic-eq", "os-ultra-v1-stereo"),
        osUltraIntensityPercent = 28f
    ),
    ORCHESTRAL_DEPTH(
        "orchestral-depth", "Orchestral Depth", "Orchestral separation and air",
        listOf(2f, 1f, 0f, -1f, 0f, -1f, 1f, 2f, 1f, 2f),
        PresetTier.PREMIUM, PresetCategory.ORCHESTRAL,
        requiredModules = setOf("graphic-eq", "os-ultra-v1-stereo"),
        osUltraIntensityPercent = 22f
    ),
    ACOUSTIC_DETAIL_PRO(
        "acoustic-detail-pro", "Acoustic Detail Pro", "Fine acoustic detail",
        listOf(0f, -1f, -1f, 0f, 1f, 2f, 2f, 1f, 0f, 0f),
        PresetTier.PREMIUM, PresetCategory.ACOUSTIC,
        requiredModules = setOf("graphic-eq", "os-ultra-v1-stereo"),
        osUltraIntensityPercent = 18f
    ),
    VOCAL_PRESENCE_PRO(
        "vocal-presence-pro", "Vocal Presence Pro", "Lead vocal focus",
        listOf(-1f, -1f, 0f, 1f, 2f, 3f, 3f, 1f, 0f, -1f),
        PresetTier.PREMIUM, PresetCategory.VOICE,
        requiredModules = setOf("graphic-eq", "os-ultra-v1-stereo"),
        osUltraIntensityPercent = 12f
    ),
    NIGHT_LISTENING(
        "night-listening", "Night Listening", "Volume-aware equal-loudness recipe · not yet available",
        listOf(2f, 1f, 0f, 1f, 2f, 2f, 1f, 0f, -1f, -2f),
        PresetTier.PREMIUM, PresetCategory.DAILY, PresetAvailability.PLANNED,
        setOf("graphic-eq", "volume-aware-equal-loudness")
    ),
    GAMING_CLARITY(
        "gaming-clarity", "Gaming Clarity", "Mid/high stereo detail; no HRTF or positional-accuracy claim",
        listOf(0f, -1f, -2f, -1f, 0f, 1f, 3f, 3f, 2f, 0f),
        PresetTier.PREMIUM, PresetCategory.GAMING,
        requiredModules = setOf("graphic-eq", "os-ultra-v1-stereo"),
        osUltraIntensityPercent = 16f
    ),
    LIVE_STAGE(
        "live-stage", "Live Stage", "EQ component only · requires a validated spatial renderer",
        listOf(1f, 0f, 0f, -1f, 0f, 0f, 1f, 2f, 1f, 0f),
        PresetTier.PREMIUM, PresetCategory.STAGE, PresetAvailability.PLANNED,
        setOf("graphic-eq", "validated-os-ultra-renderer")
    ),
    CINEMA_SPATIAL(
        "cinema-spatial", "Cinema Spatial", "EQ component only · requires a validated spatial renderer",
        listOf(-1f, 0f, 0f, 0f, 1f, 1f, 1f, 0f, 0f, -1f),
        PresetTier.PREMIUM, PresetCategory.CINEMA, PresetAvailability.PLANNED,
        setOf("graphic-eq", "validated-os-ultra-renderer")
    ),
    CUSTOM_SIGNATURE(
        "custom-signature", "Custom Signature", "User-defined advanced signature · managed in Personal presets",
        List(TenBandPresetConstants.BAND_COUNT) { 0f },
        PresetTier.PREMIUM, PresetCategory.PERSONAL, PresetAvailability.PERSONAL_ONLY,
        setOf("personal-preset-editor")
    );

    val isSelectable: Boolean
        get() = tier == PresetTier.FREE && availability == PresetAvailability.AVAILABLE
}

private object TenBandPresetConstants {
    const val BAND_COUNT = 10
}
