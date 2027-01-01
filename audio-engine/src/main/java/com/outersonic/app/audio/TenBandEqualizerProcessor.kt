package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteOrder
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import com.outersonic.app.device.OutputDevice
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

@UnstableApi
class TenBandEqualizerProcessor : BaseAudioProcessor() {
    data class Settings(
        val enabled: Boolean = true,
        val gainsDb: List<Float> = List(BAND_COUNT) { 0f },
        val bassDb: Float = 0f,
        val trebleDb: Float = 0f,
        val vocalDb: Float = 0f,
        val preampDb: Float = 0f,
        val autoHeadroomEnabled: Boolean = true,
        val parametricFilters: List<ParametricEqBand> = ParametricEqDefaults.create(),
        internal val calculatedAutoHeadroomDb: Float = 0f
    )

    companion object {
        const val BAND_COUNT = 10
        const val PARAMETRIC_BAND_COUNT = ParametricEqDefaults.BAND_COUNT
        const val MIN_GAIN_DB = -12f
        const val MAX_GAIN_DB = 12f
        const val MIN_TONE_ENHANCEMENT_DB = -9f
        const val MAX_TONE_ENHANCEMENT_DB = 9f
        const val BASS_SHELF_HZ = 100f
        const val TREBLE_SHELF_HZ = 8_000f
        const val VOCAL_CENTER_HZ = 2_500f
        const val VOCAL_FILTER_Q = 0.85f
        const val MIN_PREAMP_DB = -24f
        const val MAX_PREAMP_DB = 12f
        const val PEAK_LIMITER_CEILING = 0.95f
        const val PEAK_LIMITER_RELEASE_MS = 80f
        const val PARAMETER_SMOOTHING_MS = 20f
        const val AUTO_HEADROOM_MARGIN_DB = 1f
        // Leave room for the maximum supported combined filter cascade and
        // sample narrowly peaked PEQ responses with a sufficiently dense log grid.
        private const val AUTO_HEADROOM_MIN_DB = -96.0
        private const val HEADROOM_SCAN_POINTS = 2_048
        val FREQUENCIES_HZ = listOf(
            31.25f, 62.5f, 125f, 250f, 500f,
            1_000f, 2_000f, 4_000f, 8_000f, 16_000f
        )
    }

    private val settings = AtomicReference(Settings())
    private val settingsUpdateLock = Any()
    @Volatile private var sampleRate = 0
    private var channelCount = 0
    private var headroomCosOmega = DoubleArray(0)
    private var headroomSinOmega = DoubleArray(0)
    private var headroomCosDoubleOmega = DoubleArray(0)
    private var headroomSinDoubleOmega = DoubleArray(0)
    private var states: Array<Array<FilterState>> = emptyArray()
    private var enhancerStates: Array<Array<FilterState>> = emptyArray()
    private var parametricStates: Array<Array<FilterState>> = emptyArray()
    private var smoothedParametricCoefficients =
        Array(PARAMETRIC_BAND_COUNT) { MutableBiquad() }
    private var processingParametricBands = BooleanArray(PARAMETRIC_BAND_COUNT)
    private var smoothedParametricTypes =
        Array(PARAMETRIC_BAND_COUNT) { ParametricFilterType.PEAK }
    private var smoothedParametricFrequencyHz =
        FloatArray(PARAMETRIC_BAND_COUNT) { ParametricEqBand.DEFAULT_FREQUENCY_HZ }
    private var smoothedParametricQ =
        FloatArray(PARAMETRIC_BAND_COUNT) { ParametricEqBand.DEFAULT_Q }
    private var smoothedParametricGainDb = FloatArray(PARAMETRIC_BAND_COUNT)
    private var coefficients = Array(BAND_COUNT) { MutableBiquad() }
    private var smoothedCoefficients = Array(BAND_COUNT) { MutableBiquad() }
    private var activeBands = BooleanArray(BAND_COUNT)
    private var processingBands = BooleanArray(BAND_COUNT)
    private var cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
    private var smoothedGainsDb = FloatArray(BAND_COUNT)
    private var bassCoefficient = MutableBiquad()
    private var trebleCoefficient = MutableBiquad()
    private var vocalCoefficient = MutableBiquad()
    private var smoothedBassCoefficient = MutableBiquad()
    private var smoothedTrebleCoefficient = MutableBiquad()
    private var smoothedVocalCoefficient = MutableBiquad()
    private var smoothedBassDb = 0f
    private var smoothedTrebleDb = 0f
    private var smoothedVocalDb = 0f
    private var coefficientUpdateIntervalFrames = 1
    private var framesUntilCoefficientUpdate = 0
    private var parameterSmoothingAlpha = 0f
    private var targetPreampLinear = 1f
    private var smoothedPreampLinear = 1f
    private var cachedEffectivePreampDb = Float.NaN
    private var bassActive = false
    private var trebleActive = false
    private var vocalActive = false
    private var cachedBassDb = Float.NaN
    private var cachedTrebleDb = Float.NaN
    private var cachedVocalDb = Float.NaN
    private var frameSamples = FloatArray(0)
    private var limiterGain = 1f
    private var limiterReleaseCoefficient = 0f

    @Volatile var autoHeadroomDb: Float = 0f
        private set
    @Volatile var effectivePreampDb: Float = 0f
        private set
    @Volatile var limiterGainReductionDb: Float = 0f
        private set

    @Volatile var hasProcessedAudio: Boolean = false
        private set
    @Volatile var supportsCurrentPcmFormat: Boolean = false
        private set
    @Volatile var processedFrameCount: Long = 0L
        private set

    fun snapshot(): Settings = settings.get()

    /** Called after a complete immutable DSP settings snapshot is published. */
    @Volatile
    var onSettingsChanged: ((Settings) -> Unit)? = null

    fun setEnabled(enabled: Boolean) {
        updateSettings { it.copy(enabled = enabled) }
    }

    fun setBandGainDb(index: Int, gainDb: Float) {
        require(index in 0 until BAND_COUNT)
        val safeGain = clampFiniteGain(gainDb, MIN_GAIN_DB, MAX_GAIN_DB)
        updateSettings { old ->
            old.copy(gainsDb = old.gainsDb.toMutableList().also { it[index] = safeGain })
        }
    }

    fun setBassDb(gainDb: Float) {
        val safe = clampFiniteGain(gainDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
        updateSettings { it.copy(bassDb = safe) }
    }

    fun setTrebleDb(gainDb: Float) {
        val safe = clampFiniteGain(gainDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
        updateSettings { it.copy(trebleDb = safe) }
    }

    fun setVocalDb(gainDb: Float) {
        val safe = clampFiniteGain(gainDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
        updateSettings { it.copy(vocalDb = safe) }
    }

    fun setParametricFilter(index: Int, filter: ParametricEqBand) {
        require(index in 0 until PARAMETRIC_BAND_COUNT)
        val safeFilter = filter.sanitized()
        updateSettings { old ->
            val updated = MutableList(PARAMETRIC_BAND_COUNT) { band ->
                old.parametricFilters.getOrNull(band)?.sanitized() ?: ParametricEqBand()
            }
            updated[index] = safeFilter
            old.copy(parametricFilters = updated)
        }
    }

    fun setPreampDb(gainDb: Float) {
        val safe = clampFiniteGain(gainDb, MIN_PREAMP_DB, MAX_PREAMP_DB)
        updateSettings(recalculateHeadroom = false) { it.copy(preampDb = safe) }
    }

    fun setAutoHeadroomEnabled(enabled: Boolean) {
        updateSettings(recalculateHeadroom = false) { it.copy(autoHeadroomEnabled = enabled) }
    }

    fun applyPreset(
        preset: EqualizerPreset,
        hasOsUltraAccess: Boolean = false,
        spatialOutputProfile: OsUltraOutputProfile? = OsUltraOutputProfile.GENERAL_STEREO,
        spatialIntensityPercent: Float = preset.osUltraIntensityPercent ?: 0f
    ) {
        val tierAllowed = preset.tier == PresetTier.FREE ||
            (preset.tier == PresetTier.PREMIUM && hasOsUltraAccess)
        require(preset.availability == PresetAvailability.AVAILABLE && tierAllowed) {
            "This preset requires an available recipe and verified Premium entitlement."
        }
        updateSettings {
            Settings(
                enabled = true,
                gainsDb = preset.gainsDb,
                preampDb = PresetOutputLevelMatcher.outputTrimDb(preset, spatialOutputProfile, spatialIntensityPercent),
                autoHeadroomEnabled = true,
                parametricFilters = preset.parametricFilters
            )
        }
    }

    fun applySettingsSnapshot(snapshot: Settings) {
        val safeSettings = Settings(
            enabled = snapshot.enabled,
            gainsDb = List(BAND_COUNT) { index ->
                snapshot.gainsDb.getOrNull(index)
                    ?.let { clampFiniteGain(it, MIN_GAIN_DB, MAX_GAIN_DB) } ?: 0f
            },
            bassDb = clampFiniteGain(snapshot.bassDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB),
            trebleDb = clampFiniteGain(snapshot.trebleDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB),
            vocalDb = clampFiniteGain(snapshot.vocalDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB),
            preampDb = clampFiniteGain(snapshot.preampDb, MIN_PREAMP_DB, MAX_PREAMP_DB),
            autoHeadroomEnabled = snapshot.autoHeadroomEnabled,
            parametricFilters = List(PARAMETRIC_BAND_COUNT) { index ->
                snapshot.parametricFilters.getOrNull(index)?.sanitized() ?: ParametricEqBand()
            }
        )
        updateSettings { safeSettings }
    }

    fun applyDeviceProfile(profile: DeviceAudioProfile) {
        updateSettings {
            Settings(
                enabled = profile.enabled,
                gainsDb = List(BAND_COUNT) { index ->
                    profile.equalizerGainsDb.getOrNull(index)
                        ?.let { clampFiniteGain(it, MIN_GAIN_DB, MAX_GAIN_DB) } ?: 0f
                },
                bassDb = clampFiniteGain(profile.bassDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB),
                trebleDb = clampFiniteGain(profile.trebleDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB),
                vocalDb = clampFiniteGain(profile.vocalDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB),
                preampDb = clampFiniteGain(profile.preampDb, MIN_PREAMP_DB, MAX_PREAMP_DB),
                autoHeadroomEnabled = profile.autoHeadroomEnabled,
                parametricFilters = List(PARAMETRIC_BAND_COUNT) { index ->
                    profile.parametricFilters.getOrNull(index)?.sanitized() ?: ParametricEqBand()
                }
            )
        }
    }

    fun resetToFlat() {
        updateSettings { Settings() }
    }

    /**
     * Publishes an immutable settings snapshot. The combined response is scanned
     * during settings changes/configuration, never from queueInput().
     */
    private fun updateSettings(
        recalculateHeadroom: Boolean = true,
        transform: (Settings) -> Settings
    ) {
        val published = synchronized(settingsUpdateLock) {
            val previous = settings.get()
            val updated = transform(previous)
            val headroom = if (recalculateHeadroom && supportsCurrentPcmFormat) {
                calculateAutoHeadroomDb(updated, sampleRate)
            } else if (recalculateHeadroom) {
                0f
            } else {
                previous.calculatedAutoHeadroomDb
            }
            updated.copy(calculatedAutoHeadroomDb = headroom).also {
                settings.set(it)
                autoHeadroomDb = headroom
            }
        }
        // Run persistence observers outside the settings lock. They must never
        // execute from queueInput() or block the realtime audio callback.
        onSettingsChanged?.invoke(published)
    }

    private fun clampFiniteGain(value: Float, min: Float, max: Float): Float =
        if (value.isFinite()) value.coerceIn(min, max) else 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val initialSettings = synchronized(settingsUpdateLock) {
            sampleRate = inputAudioFormat.sampleRate
            channelCount = inputAudioFormat.channelCount
            supportsCurrentPcmFormat =
                inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
                    channelCount > 0 && sampleRate > 0
            rebuildHeadroomFrequencyGrid(if (supportsCurrentPcmFormat) sampleRate else 0)
            val current = settings.get()
            val headroom = if (supportsCurrentPcmFormat) {
                calculateAutoHeadroomDb(current, sampleRate)
            } else {
                0f
            }
            current.copy(calculatedAutoHeadroomDb = headroom).also {
                settings.set(it)
                autoHeadroomDb = headroom
            }
        }
        hasProcessedAudio = false
        processedFrameCount = 0L

        if (!supportsCurrentPcmFormat) {
            states = emptyArray()
            enhancerStates = emptyArray()
            parametricStates = emptyArray()
            smoothedParametricCoefficients = Array(PARAMETRIC_BAND_COUNT) { MutableBiquad() }
            processingParametricBands = BooleanArray(PARAMETRIC_BAND_COUNT)
            frameSamples = FloatArray(0)
            coefficients = emptyArray()
            smoothedCoefficients = emptyArray()
            smoothedGainsDb = FloatArray(BAND_COUNT)
            processingBands = BooleanArray(BAND_COUNT)
            effectivePreampDb = 0f
            targetPreampLinear = 1f
            smoothedPreampLinear = 1f
            limiterGain = 1f
            limiterReleaseCoefficient = 0f
            limiterGainReductionDb = 0f
            return AudioProcessor.AudioFormat.NOT_SET
        }

        states = Array(channelCount) { Array(BAND_COUNT) { FilterState() } }
        enhancerStates = Array(channelCount) { Array(3) { FilterState() } }
        parametricStates = Array(channelCount) {
            Array(PARAMETRIC_BAND_COUNT) { FilterState() }
        }
        smoothedParametricCoefficients = Array(PARAMETRIC_BAND_COUNT) { MutableBiquad() }
        processingParametricBands = BooleanArray(PARAMETRIC_BAND_COUNT)
        smoothedParametricTypes = Array(PARAMETRIC_BAND_COUNT) { ParametricFilterType.PEAK }
        smoothedParametricFrequencyHz = FloatArray(PARAMETRIC_BAND_COUNT)
        smoothedParametricQ = FloatArray(PARAMETRIC_BAND_COUNT)
        smoothedParametricGainDb = FloatArray(PARAMETRIC_BAND_COUNT)
        frameSamples = FloatArray(channelCount)
        processingBands = BooleanArray(BAND_COUNT)
        smoothedCoefficients = Array(BAND_COUNT) { MutableBiquad() }
        smoothedGainsDb = FloatArray(BAND_COUNT)
        coefficientUpdateIntervalFrames = maxOf(1, sampleRate / 1_000)
        parameterSmoothingAlpha = (
            1.0 - exp(
                -coefficientUpdateIntervalFrames.toDouble() /
                    (PARAMETER_SMOOTHING_MS.toDouble() / 1_000.0 * sampleRate)
            )
        ).toFloat()
        framesUntilCoefficientUpdate = 0
        limiterGain = 1f
        limiterReleaseCoefficient = exp(
            -1.0 / (PEAK_LIMITER_RELEASE_MS.toDouble() / 1_000.0 * sampleRate)
        ).toFloat()
        limiterGainReductionDb = 0f
        coefficients = Array(BAND_COUNT) { MutableBiquad() }
        activeBands = BooleanArray(BAND_COUNT)
        cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
        bassCoefficient.setIdentity()
        trebleCoefficient.setIdentity()
        vocalCoefficient.setIdentity()
        cachedBassDb = Float.NaN
        cachedTrebleDb = Float.NaN
        cachedVocalDb = Float.NaN
        cachedEffectivePreampDb = Float.NaN
        targetPreampLinear = 1f
        smoothedPreampLinear = 1f
        updateCoefficients(initialSettings)
        for (band in 0 until BAND_COUNT) {
            smoothedGainsDb[band] = if (initialSettings.enabled) {
                initialSettings.gainsDb.getOrNull(band)
                    ?.let { clampFiniteGain(it, MIN_GAIN_DB, MAX_GAIN_DB) } ?: 0f
            } else {
                0f
            }
            EqualizerMath.peakingInto(
                sampleRate, FREQUENCIES_HZ[band], smoothedGainsDb[band], 1f,
                smoothedCoefficients[band]
            )
            processingBands[band] = abs(smoothedGainsDb[band]) >= 0.001f
        }
        smoothedBassDb = if (initialSettings.enabled) initialSettings.bassDb else 0f
        smoothedTrebleDb = if (initialSettings.enabled) initialSettings.trebleDb else 0f
        smoothedVocalDb = if (initialSettings.enabled) initialSettings.vocalDb else 0f
        EqualizerMath.lowShelfInto(sampleRate, BASS_SHELF_HZ, smoothedBassDb, 1f, smoothedBassCoefficient)
        EqualizerMath.highShelfInto(sampleRate, TREBLE_SHELF_HZ, smoothedTrebleDb, 1f, smoothedTrebleCoefficient)
        EqualizerMath.peakingInto(
            sampleRate, VOCAL_CENTER_HZ, smoothedVocalDb, VOCAL_FILTER_Q, smoothedVocalCoefficient
        )
        for (band in 0 until PARAMETRIC_BAND_COUNT) {
            val filter = initialSettings.parametricFilters.getOrNull(band) ?: ParametricEqBand()
            smoothedParametricTypes[band] = filter.type
            smoothedParametricFrequencyHz[band] = filter.frequencyHz
            smoothedParametricQ[band] = filter.q
            smoothedParametricGainDb[band] =
                if (initialSettings.enabled && filter.enabled) filter.gainDb else 0f
            updateParametricCoefficient(band)
            processingParametricBands[band] =
                abs(smoothedParametricGainDb[band]) >= 0.001f &&
                    !smoothedParametricCoefficients[band].isIdentity()
        }
        framesUntilCoefficientUpdate = 0
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val remaining = inputBuffer.remaining()
        val output = replaceOutputBuffer(remaining).order(ByteOrder.nativeOrder())
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val current = settings.get()
        updateCoefficients(current)

        val frameBytes = channelCount * Short.SIZE_BYTES
        if (!supportsCurrentPcmFormat || frameBytes <= 0) {
            output.put(input)
            output.flip()
            return
        }

        // Master bypass remains bit-exact and resets the previous limiter envelope.
        if (!current.enabled) {
            output.put(input)
            output.flip()
            states.forEach { channel -> channel.forEach { it.reset() } }
            enhancerStates.forEach { channel -> channel.forEach { it.reset() } }
            smoothedGainsDb.fill(0f)
            smoothedCoefficients.forEach { it.setIdentity() }
            processingBands.fill(false)
            for (band in 0 until PARAMETRIC_BAND_COUNT) {
                smoothedParametricGainDb[band] = 0f
                smoothedParametricCoefficients[band].setIdentity()
                processingParametricBands[band] = false
            }
            parametricStates.forEach { channel -> channel.forEach { it.reset() } }
            smoothedBassDb = 0f
            smoothedTrebleDb = 0f
            smoothedVocalDb = 0f
            smoothedBassCoefficient.setIdentity()
            smoothedTrebleCoefficient.setIdentity()
            smoothedVocalCoefficient.setIdentity()
            smoothedPreampLinear = 1f
            framesUntilCoefficientUpdate = 0
            limiterGain = 1f
            limiterGainReductionDb = 0f
            processedFrameCount += (remaining / frameBytes).toLong()
            hasProcessedAudio = true
            return
        }

        val limiterPcmCeiling = (PEAK_LIMITER_CEILING * Short.MAX_VALUE).toInt()
        while (input.remaining() >= frameBytes) {
            if (framesUntilCoefficientUpdate <= 0) {
                updateSmoothedParameters(current)
                framesUntilCoefficientUpdate = coefficientUpdateIntervalFrames
            }
            framesUntilCoefficientUpdate -= 1
            val processBass = abs(smoothedBassDb) >= 0.001f
            val processTreble = abs(smoothedTrebleDb) >= 0.001f
            val processVocal = abs(smoothedVocalDb) >= 0.001f

            var framePeak = 0f
            for (channel in 0 until channelCount) {
                var sample = input.short.toFloat() / 32768f
                sample *= smoothedPreampLinear
                if (processBass) {
                    sample = enhancerStates[channel][0].process(sample, smoothedBassCoefficient)
                }
                for (band in 0 until BAND_COUNT) {
                    if (processingBands[band]) {
                        sample = states[channel][band].process(sample, smoothedCoefficients[band])
                    }
                }
                for (band in 0 until PARAMETRIC_BAND_COUNT) {
                    if (processingParametricBands[band]) {
                        sample = parametricStates[channel][band].process(
                            sample,
                            smoothedParametricCoefficients[band]
                        )
                    }
                }
                if (processVocal) {
                    sample = enhancerStates[channel][1].process(sample, smoothedVocalCoefficient)
                }
                if (processTreble) {
                    sample = enhancerStates[channel][2].process(sample, smoothedTrebleCoefficient)
                }
                frameSamples[channel] = sample
                framePeak = maxOf(framePeak, abs(sample))
            }

            // Linked-channel, instant-attack sample-peak limiter with a smoothed release.
            // This is not an oversampled true-peak limiter.
            val targetGain = if (framePeak > PEAK_LIMITER_CEILING) {
                PEAK_LIMITER_CEILING / framePeak
            } else {
                1f
            }
            limiterGain = if (targetGain < limiterGain) {
                targetGain
            } else {
                1f - (1f - limiterGain) * limiterReleaseCoefficient
            }
            limiterGain = limiterGain.coerceIn(0f, 1f)
            limiterGainReductionDb = if (limiterGain < 1f) {
                (20.0 * log10(limiterGain.toDouble())).toFloat()
            } else {
                0f
            }

            for (channel in 0 until channelCount) {
                val limited = softClip(frameSamples[channel] * limiterGain)
                val pcmScale = if (limited >= 0f) Short.MAX_VALUE.toFloat() else 32768f
                val pcm = (limited * pcmScale).roundToInt()
                    .coerceIn(-limiterPcmCeiling, limiterPcmCeiling)
                output.putShort(pcm.toShort())
            }
        }
        while (input.hasRemaining()) output.put(input.get())
        output.flip()

        processedFrameCount += (remaining / frameBytes).toLong()
        hasProcessedAudio = true
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        hasProcessedAudio = false
        processedFrameCount = 0L
        states.forEach { channel -> channel.forEach { it.reset() } }
        enhancerStates.forEach { channel -> channel.forEach { it.reset() } }
        parametricStates.forEach { channel -> channel.forEach { it.reset() } }
        limiterGain = 1f
        limiterGainReductionDb = 0f
    }

    override fun onReset() {
        synchronized(settingsUpdateLock) {
            sampleRate = 0
            headroomCosOmega = DoubleArray(0)
            headroomSinOmega = DoubleArray(0)
            headroomCosDoubleOmega = DoubleArray(0)
            headroomSinDoubleOmega = DoubleArray(0)
            val current = settings.get()
            settings.set(current.copy(calculatedAutoHeadroomDb = 0f))
            autoHeadroomDb = 0f
        }
        channelCount = 0
        states = emptyArray()
        enhancerStates = emptyArray()
        parametricStates = emptyArray()
        smoothedParametricCoefficients = Array(PARAMETRIC_BAND_COUNT) { MutableBiquad() }
        processingParametricBands = BooleanArray(PARAMETRIC_BAND_COUNT)
        smoothedParametricTypes = Array(PARAMETRIC_BAND_COUNT) { ParametricFilterType.PEAK }
        smoothedParametricFrequencyHz = FloatArray(PARAMETRIC_BAND_COUNT)
        smoothedParametricQ = FloatArray(PARAMETRIC_BAND_COUNT)
        smoothedParametricGainDb = FloatArray(PARAMETRIC_BAND_COUNT)
        frameSamples = FloatArray(0)
        smoothedCoefficients = emptyArray()
        processingBands = BooleanArray(0)
        smoothedGainsDb = FloatArray(BAND_COUNT)
        smoothedBassCoefficient.setIdentity()
        smoothedTrebleCoefficient.setIdentity()
        smoothedVocalCoefficient.setIdentity()
        smoothedBassDb = 0f
        smoothedTrebleDb = 0f
        smoothedVocalDb = 0f
        coefficientUpdateIntervalFrames = 1
        framesUntilCoefficientUpdate = 0
        parameterSmoothingAlpha = 0f
        targetPreampLinear = 1f
        smoothedPreampLinear = 1f
        cachedEffectivePreampDb = Float.NaN
        limiterGain = 1f
        limiterReleaseCoefficient = 0f
        autoHeadroomDb = 0f
        effectivePreampDb = 0f
        limiterGainReductionDb = 0f
        coefficients = emptyArray()
        activeBands = BooleanArray(BAND_COUNT)
        cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
        bassCoefficient.setIdentity()
        trebleCoefficient.setIdentity()
        vocalCoefficient.setIdentity()
        bassActive = false
        trebleActive = false
        vocalActive = false
        cachedBassDb = Float.NaN
        cachedTrebleDb = Float.NaN
        cachedVocalDb = Float.NaN
        supportsCurrentPcmFormat = false
        hasProcessedAudio = false
        processedFrameCount = 0L
    }

    private fun updateCoefficients(current: Settings) {
        if (sampleRate <= 0) return
        for (band in 0 until BAND_COUNT) {
            val gain = if (current.enabled) current.gainsDb[band] else 0f
            if (gain != cachedGains[band]) {
                EqualizerMath.peakingInto(
                    sampleRate, FREQUENCIES_HZ[band], gain, 1f, coefficients[band]
                )
                activeBands[band] = abs(gain) >= 0.001f && !coefficients[band].isIdentity()
                cachedGains[band] = gain
            }
        }

        val bass = if (current.enabled) current.bassDb else 0f
        if (bass != cachedBassDb) {
            EqualizerMath.lowShelfInto(sampleRate, BASS_SHELF_HZ, bass, 1f, bassCoefficient)
            bassActive = abs(bass) >= 0.001f && !bassCoefficient.isIdentity()
            cachedBassDb = bass
        }

        val treble = if (current.enabled) current.trebleDb else 0f
        if (treble != cachedTrebleDb) {
            EqualizerMath.highShelfInto(sampleRate, TREBLE_SHELF_HZ, treble, 1f, trebleCoefficient)
            trebleActive = abs(treble) >= 0.001f && !trebleCoefficient.isIdentity()
            cachedTrebleDb = treble
        }

        val vocal = if (current.enabled) current.vocalDb else 0f
        if (vocal != cachedVocalDb) {
            EqualizerMath.peakingInto(
                sampleRate, VOCAL_CENTER_HZ, vocal, VOCAL_FILTER_Q, vocalCoefficient
            )
            vocalActive = abs(vocal) >= 0.001f && !vocalCoefficient.isIdentity()
            cachedVocalDb = vocal
        }

        autoHeadroomDb = current.calculatedAutoHeadroomDb
        val nextEffectivePreampDb = if (current.enabled) {
            current.preampDb + if (current.autoHeadroomEnabled) current.calculatedAutoHeadroomDb else 0f
        } else {
            0f
        }
        effectivePreampDb = nextEffectivePreampDb
        if (nextEffectivePreampDb != cachedEffectivePreampDb) {
            targetPreampLinear = 10.0.pow(nextEffectivePreampDb.toDouble() / 20.0).toFloat()
            cachedEffectivePreampDb = nextEffectivePreampDb
        }
    }

    private fun updateSmoothedParameters(current: Settings) {
        for (band in 0 until BAND_COUNT) {
            val targetGain = if (current.enabled) {
                current.gainsDb.getOrNull(band)
                    ?.let { clampFiniteGain(it, MIN_GAIN_DB, MAX_GAIN_DB) } ?: 0f
            } else {
                0f
            }
            val previousGain = smoothedGainsDb[band]
            val nextGain = smoothValue(previousGain, targetGain, parameterSmoothingAlpha)
            val settledGain = if (abs(targetGain - nextGain) <= 0.001f) targetGain else nextGain
            if (settledGain != previousGain) {
                smoothedGainsDb[band] = settledGain
                EqualizerMath.peakingInto(
                    sampleRate, FREQUENCIES_HZ[band], settledGain, 1f, smoothedCoefficients[band]
                )
                processingBands[band] = abs(settledGain) >= 0.001f
            }
        }

        val targetBass = if (current.enabled) current.bassDb else 0f
        val nextBass = smoothValue(smoothedBassDb, targetBass, parameterSmoothingAlpha)
        val settledBass = if (abs(targetBass - nextBass) <= 0.001f) targetBass else nextBass
        if (settledBass != smoothedBassDb) {
            smoothedBassDb = settledBass
            EqualizerMath.lowShelfInto(
                sampleRate, BASS_SHELF_HZ, settledBass, 1f, smoothedBassCoefficient
            )
        }

        val targetTreble = if (current.enabled) current.trebleDb else 0f
        val nextTreble = smoothValue(smoothedTrebleDb, targetTreble, parameterSmoothingAlpha)
        val settledTreble = if (abs(targetTreble - nextTreble) <= 0.001f) targetTreble else nextTreble
        if (settledTreble != smoothedTrebleDb) {
            smoothedTrebleDb = settledTreble
            EqualizerMath.highShelfInto(
                sampleRate, TREBLE_SHELF_HZ, settledTreble, 1f, smoothedTrebleCoefficient
            )
        }

        val targetVocal = if (current.enabled) current.vocalDb else 0f
        val nextVocal = smoothValue(smoothedVocalDb, targetVocal, parameterSmoothingAlpha)
        val settledVocal = if (abs(targetVocal - nextVocal) <= 0.001f) targetVocal else nextVocal
        if (settledVocal != smoothedVocalDb) {
            smoothedVocalDb = settledVocal
            EqualizerMath.peakingInto(
                sampleRate, VOCAL_CENTER_HZ, settledVocal, VOCAL_FILTER_Q, smoothedVocalCoefficient
            )
        }

        updateSmoothedParametricParameters(current)

        smoothedPreampLinear = smoothValue(
            smoothedPreampLinear,
            targetPreampLinear,
            parameterSmoothingAlpha
        )
    }

    /**
     * Smooths PEQ parameters at the existing approximately 1 ms update cadence.
     * A filter-type change resets only that band's state and fades its gain in
     * from zero to avoid switching topology at full level.
     */
    private fun updateSmoothedParametricParameters(current: Settings) {
        for (band in 0 until PARAMETRIC_BAND_COUNT) {
            val target = current.parametricFilters[band]
            if (target.type != smoothedParametricTypes[band]) {
                smoothedParametricTypes[band] = target.type
                for (channel in 0 until channelCount) parametricStates[channel][band].reset()
                smoothedParametricGainDb[band] = 0f
                smoothedParametricCoefficients[band].setIdentity()
                processingParametricBands[band] = false
                smoothedParametricFrequencyHz[band] = target.frequencyHz
                smoothedParametricQ[band] = target.q
            }

            val targetGain = if (current.enabled && target.enabled) target.gainDb else 0f
            val nextGain = smoothValue(
                smoothedParametricGainDb[band], targetGain, parameterSmoothingAlpha
            )
            val settledGain = if (abs(targetGain - nextGain) <= 0.001f) targetGain else nextGain
            val nextFrequency = smoothValue(
                smoothedParametricFrequencyHz[band], target.frequencyHz, parameterSmoothingAlpha
            )
            val settledFrequency = if (abs(target.frequencyHz - nextFrequency) <= 0.01f) {
                target.frequencyHz
            } else nextFrequency
            val nextQ = smoothValue(
                smoothedParametricQ[band], target.q, parameterSmoothingAlpha
            )
            val settledQ = if (abs(target.q - nextQ) <= 0.001f) target.q else nextQ

            if (settledGain != smoothedParametricGainDb[band] ||
                settledFrequency != smoothedParametricFrequencyHz[band] ||
                settledQ != smoothedParametricQ[band]
            ) {
                smoothedParametricGainDb[band] = settledGain
                smoothedParametricFrequencyHz[band] = settledFrequency
                smoothedParametricQ[band] = settledQ
                updateParametricCoefficient(band)
                processingParametricBands[band] =
                    abs(settledGain) >= 0.001f &&
                        !smoothedParametricCoefficients[band].isIdentity()
            }
        }
    }

    private fun updateParametricCoefficient(index: Int) {
        val safeMaximumFrequency = minOf(ParametricEqBand.MAX_FREQUENCY_HZ, sampleRate * 0.45f)
        val frequency = smoothedParametricFrequencyHz[index]
            .coerceIn(ParametricEqBand.MIN_FREQUENCY_HZ, safeMaximumFrequency)
        val gain = smoothedParametricGainDb[index]
        val q = smoothedParametricQ[index]
        when (smoothedParametricTypes[index]) {
            ParametricFilterType.PEAK -> EqualizerMath.peakingInto(
                sampleRate, frequency, gain, q, smoothedParametricCoefficients[index]
            )
            ParametricFilterType.LOW_SHELF -> EqualizerMath.lowShelfInto(
                sampleRate, frequency, gain, q, smoothedParametricCoefficients[index]
            )
            ParametricFilterType.HIGH_SHELF -> EqualizerMath.highShelfInto(
                sampleRate, frequency, gain, q, smoothedParametricCoefficients[index]
            )
        }
    }

    private fun createParametricBiquad(filter: ParametricEqBand, sampleRate: Int): Biquad {
        val safe = filter.sanitized()
        val safeMaximumFrequency = minOf(ParametricEqBand.MAX_FREQUENCY_HZ, sampleRate * 0.45f)
        val frequency = safe.frequencyHz.coerceIn(
            ParametricEqBand.MIN_FREQUENCY_HZ, safeMaximumFrequency
        )
        return when (safe.type) {
            ParametricFilterType.PEAK -> EqualizerMath.peaking(
                sampleRate, frequency, safe.gainDb, safe.q
            )
            ParametricFilterType.LOW_SHELF -> EqualizerMath.lowShelf(
                sampleRate, frequency, safe.gainDb, safe.q
            )
            ParametricFilterType.HIGH_SHELF -> EqualizerMath.highShelf(
                sampleRate, frequency, safe.gainDb, safe.q
            )
        }
    }

    private fun smoothValue(current: Float, target: Float, alpha: Float): Float {
        val next = current + (target - current) * alpha
        return if (abs(target - next) <= 0.000001f) target else next
    }

    private fun rebuildHeadroomFrequencyGrid(forSampleRate: Int) {
        if (forSampleRate <= 0) {
            headroomCosOmega = DoubleArray(0)
            headroomSinOmega = DoubleArray(0)
            headroomCosDoubleOmega = DoubleArray(0)
            headroomSinDoubleOmega = DoubleArray(0)
            return
        }
        val minFrequency = 20.0
        val maxFrequency = minOf(20_000.0, forSampleRate * 0.475)
        if (maxFrequency <= minFrequency) {
            headroomCosOmega = DoubleArray(0)
            headroomSinOmega = DoubleArray(0)
            headroomCosDoubleOmega = DoubleArray(0)
            headroomSinDoubleOmega = DoubleArray(0)
            return
        }
        val count = HEADROOM_SCAN_POINTS + 1
        val cosOmega = DoubleArray(count)
        val sinOmega = DoubleArray(count)
        val cosDoubleOmega = DoubleArray(count)
        val sinDoubleOmega = DoubleArray(count)
        val logRange = ln(maxFrequency / minFrequency)
        for (index in 0 until count) {
            val frequency = minFrequency * exp(logRange * index / HEADROOM_SCAN_POINTS)
            val omega = 2.0 * PI * frequency / forSampleRate
            cosOmega[index] = cos(omega)
            sinOmega[index] = sin(omega)
            cosDoubleOmega[index] = cos(2.0 * omega)
            sinDoubleOmega[index] = sin(2.0 * omega)
        }
        headroomCosOmega = cosOmega
        headroomSinOmega = sinOmega
        headroomCosDoubleOmega = cosDoubleOmega
        headroomSinDoubleOmega = sinDoubleOmega
    }

    private fun magnitudeAtHeadroomPoint(filter: Biquad, index: Int): Double {
        val cosine = headroomCosOmega[index]
        val sine = headroomSinOmega[index]
        val cosine2 = headroomCosDoubleOmega[index]
        val sine2 = headroomSinDoubleOmega[index]
        val numeratorReal = filter.b0 + filter.b1 * cosine + filter.b2 * cosine2
        val numeratorImaginary = -(filter.b1 * sine + filter.b2 * sine2)
        val denominatorReal = 1.0 + filter.a1 * cosine + filter.a2 * cosine2
        val denominatorImaginary = -(filter.a1 * sine + filter.a2 * sine2)
        val numeratorSquared = numeratorReal * numeratorReal + numeratorImaginary * numeratorImaginary
        val denominatorSquared = denominatorReal * denominatorReal + denominatorImaginary * denominatorImaginary
        if (denominatorSquared < 1e-18) return 1e9
        return sqrt(numeratorSquared / denominatorSquared)
    }

    private fun calculateAutoHeadroomDb(current: Settings, sampleRate: Int): Float {
        if (!current.enabled || sampleRate <= 0 || headroomCosOmega.isEmpty()) return 0f
        val bandCoefficients = Array(BAND_COUNT) { index ->
            val gain = current.gainsDb.getOrNull(index)
                ?.let { clampFiniteGain(it, MIN_GAIN_DB, MAX_GAIN_DB) } ?: 0f
            if (abs(gain) >= 0.001f) {
                EqualizerMath.peaking(sampleRate, FREQUENCIES_HZ[index], gain, 1f)
            } else {
                Biquad.IDENTITY
            }
        }
        val bass = clampFiniteGain(current.bassDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
        val treble = clampFiniteGain(current.trebleDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
        val vocal = clampFiniteGain(current.vocalDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
        val bassFilter = if (abs(bass) >= 0.001f) {
            EqualizerMath.lowShelf(sampleRate, BASS_SHELF_HZ, bass)
        } else Biquad.IDENTITY
        val trebleFilter = if (abs(treble) >= 0.001f) {
            EqualizerMath.highShelf(sampleRate, TREBLE_SHELF_HZ, treble)
        } else Biquad.IDENTITY
        val vocalFilter = if (abs(vocal) >= 0.001f) {
            EqualizerMath.peaking(sampleRate, VOCAL_CENTER_HZ, vocal, VOCAL_FILTER_Q)
        } else Biquad.IDENTITY
        val parametricCoefficients = Array(PARAMETRIC_BAND_COUNT) { index ->
            val filter = current.parametricFilters.getOrNull(index)
            if (filter != null && filter.enabled && abs(filter.gainDb) >= 0.001f) {
                createParametricBiquad(filter, sampleRate)
            } else Biquad.IDENTITY
        }

        var maximumGainDb = 0.0
        for (index in headroomCosOmega.indices) {
            var magnitude = 1.0
            if (abs(bass) >= 0.001f) magnitude *= magnitudeAtHeadroomPoint(bassFilter, index)
            for (band in 0 until BAND_COUNT) {
                if (bandCoefficients[band] != Biquad.IDENTITY) {
                    magnitude *= magnitudeAtHeadroomPoint(bandCoefficients[band], index)
                }
            }
            for (filter in parametricCoefficients) {
                if (filter != Biquad.IDENTITY) magnitude *= magnitudeAtHeadroomPoint(filter, index)
            }
            if (abs(vocal) >= 0.001f) magnitude *= magnitudeAtHeadroomPoint(vocalFilter, index)
            if (abs(treble) >= 0.001f) magnitude *= magnitudeAtHeadroomPoint(trebleFilter, index)
            if (magnitude.isFinite() && magnitude > 0.0) {
                val gainDb = 20.0 * log10(magnitude)
                if (gainDb > maximumGainDb) maximumGainDb = gainDb
            }
        }

        return if (maximumGainDb > 0.05) {
            (-maximumGainDb - AUTO_HEADROOM_MARGIN_DB)
                .coerceAtLeast(AUTO_HEADROOM_MIN_DB)
                .toFloat()
        } else {
            0f
        }
    }

    private fun softClip(value: Float): Float {
        val magnitude = abs(value)
        val threshold = 0.96f
        if (magnitude <= threshold) return value
        val ceiling = 0.999f
        val shaped = threshold + (ceiling - threshold) *
            tanh(((magnitude - threshold) / (ceiling - threshold)).toDouble()).toFloat()
        return if (value < 0f) -shaped else shaped
    }

    private class FilterState {
        private var z1 = 0f
        private var z2 = 0f

        fun process(input: Float, c: MutableBiquad): Float {
            val output = c.b0 * input + z1
            z1 = c.b1 * input - c.a1 * output + z2
            z2 = c.b2 * input - c.a2 * output
            return output
        }

        fun reset() {
            z1 = 0f
            z2 = 0f
        }
    }
}


internal data class Biquad(
    val b0: Float,
    val b1: Float,
    val b2: Float,
    val a1: Float,
    val a2: Float
) {
    fun magnitudeAt(sampleRate: Int, frequencyHz: Double): Double {
        if (sampleRate <= 0) return 1.0
        val omega = 2.0 * PI * frequencyHz / sampleRate
        val cosine = cos(omega)
        val sine = sin(omega)
        val cosine2 = cos(2.0 * omega)
        val sine2 = sin(2.0 * omega)
        val numeratorReal = b0 + b1 * cosine + b2 * cosine2
        val numeratorImaginary = -(b1 * sine + b2 * sine2)
        val denominatorReal = 1.0 + a1 * cosine + a2 * cosine2
        val denominatorImaginary = -(a1 * sine + a2 * sine2)
        val numeratorSquared = numeratorReal * numeratorReal + numeratorImaginary * numeratorImaginary
        val denominatorSquared = denominatorReal * denominatorReal + denominatorImaginary * denominatorImaginary
        if (denominatorSquared < 1e-18) return 1e9
        return sqrt(numeratorSquared / denominatorSquared)
    }

    companion object {
        val IDENTITY = Biquad(1f, 0f, 0f, 0f, 0f)
    }
}

/**
 * Reusable second-order coefficients for the audio callback. Updates mutate
 * primitive fields in place so parameter ramps do not allocate short-lived
 * Biquad objects in the processing path.
 */
internal class MutableBiquad {
    var b0: Float = 1f
        private set
    var b1: Float = 0f
        private set
    var b2: Float = 0f
        private set
    var a1: Float = 0f
        private set
    var a2: Float = 0f
        private set

    fun setCoefficients(b0: Float, b1: Float, b2: Float, a1: Float, a2: Float) {
        this.b0 = b0
        this.b1 = b1
        this.b2 = b2
        this.a1 = a1
        this.a2 = a2
    }

    fun setIdentity() = setCoefficients(1f, 0f, 0f, 0f, 0f)

    fun isIdentity(): Boolean =
        b0 == 1f && b1 == 0f && b2 == 0f && a1 == 0f && a2 == 0f

    fun magnitudeAt(sampleRate: Int, frequencyHz: Double): Double {
        if (sampleRate <= 0) return 1.0
        val omega = 2.0 * PI * frequencyHz / sampleRate
        val cosine = cos(omega)
        val sine = sin(omega)
        val cosine2 = cos(2.0 * omega)
        val sine2 = sin(2.0 * omega)
        val numeratorReal = b0 + b1 * cosine + b2 * cosine2
        val numeratorImaginary = -(b1 * sine + b2 * sine2)
        val denominatorReal = 1.0 + a1 * cosine + a2 * cosine2
        val denominatorImaginary = -(a1 * sine + a2 * sine2)
        val numeratorSquared = numeratorReal * numeratorReal + numeratorImaginary * numeratorImaginary
        val denominatorSquared = denominatorReal * denominatorReal + denominatorImaginary * denominatorImaginary
        if (denominatorSquared < 1e-18) return 1e9
        return sqrt(numeratorSquared / denominatorSquared)
    }
}

internal object EqualizerMath {
    fun lowShelfInto(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        slope: Float,
        target: MutableBiquad
    ) = shelfInto(sampleRate, frequencyHz, gainDb, slope, low = true, target = target)

    fun highShelfInto(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        slope: Float,
        target: MutableBiquad
    ) = shelfInto(sampleRate, frequencyHz, gainDb, slope, low = false, target = target)

    private fun shelfInto(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        slope: Float,
        low: Boolean,
        target: MutableBiquad
    ) {
        if (sampleRate <= 0 || slope <= 0f || abs(gainDb) < 0.0001f ||
            frequencyHz <= 0f || frequencyHz >= sampleRate * 0.475f
        ) {
            target.setIdentity()
            return
        }
        val omega = 2.0 * PI * frequencyHz.toDouble() / sampleRate.toDouble()
        val cosine = cos(omega)
        val sine = sin(omega)
        val amplitude = 10.0.pow(gainDb.toDouble() / 40.0)
        val alpha = sine / 2.0 * kotlin.math.sqrt(
            (amplitude + 1.0 / amplitude) * (1.0 / slope.toDouble() - 1.0) + 2.0
        )
        val beta = 2.0 * kotlin.math.sqrt(amplitude) * alpha
        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double
        if (low) {
            b0 = amplitude * ((amplitude + 1.0) - (amplitude - 1.0) * cosine + beta)
            b1 = 2.0 * amplitude * ((amplitude - 1.0) - (amplitude + 1.0) * cosine)
            b2 = amplitude * ((amplitude + 1.0) - (amplitude - 1.0) * cosine - beta)
            a0 = (amplitude + 1.0) + (amplitude - 1.0) * cosine + beta
            a1 = -2.0 * ((amplitude - 1.0) + (amplitude + 1.0) * cosine)
            a2 = (amplitude + 1.0) + (amplitude - 1.0) * cosine - beta
        } else {
            b0 = amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosine + beta)
            b1 = -2.0 * amplitude * ((amplitude - 1.0) + (amplitude + 1.0) * cosine)
            b2 = amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosine - beta)
            a0 = (amplitude + 1.0) - (amplitude - 1.0) * cosine + beta
            a1 = 2.0 * ((amplitude - 1.0) - (amplitude + 1.0) * cosine)
            a2 = (amplitude + 1.0) - (amplitude - 1.0) * cosine - beta
        }
        target.setCoefficients(
            (b0 / a0).toFloat(),
            (b1 / a0).toFloat(),
            (b2 / a0).toFloat(),
            (a1 / a0).toFloat(),
            (a2 / a0).toFloat()
        )
    }

    fun peakingInto(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        q: Float,
        target: MutableBiquad
    ) {
        if (sampleRate <= 0 || q <= 0f || abs(gainDb) < 0.0001f ||
            frequencyHz <= 0f || frequencyHz >= sampleRate * 0.475f
        ) {
            target.setIdentity()
            return
        }
        val omega = 2.0 * PI * frequencyHz.toDouble() / sampleRate.toDouble()
        val alpha = sin(omega) / (2.0 * q.toDouble())
        val amplitude = 10.0.pow(gainDb.toDouble() / 40.0)
        val cosine = cos(omega)
        val a0 = 1.0 + alpha / amplitude
        target.setCoefficients(
            ((1.0 + alpha * amplitude) / a0).toFloat(),
            ((-2.0 * cosine) / a0).toFloat(),
            ((1.0 - alpha * amplitude) / a0).toFloat(),
            ((-2.0 * cosine) / a0).toFloat(),
            ((1.0 - alpha / amplitude) / a0).toFloat()
        )
    }

    fun lowShelf(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        slope: Float = 1f
    ): Biquad = shelf(sampleRate, frequencyHz, gainDb, slope, low = true)

    fun highShelf(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        slope: Float = 1f
    ): Biquad = shelf(sampleRate, frequencyHz, gainDb, slope, low = false)

    private fun shelf(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        slope: Float,
        low: Boolean
    ): Biquad {
        if (sampleRate <= 0 || slope <= 0f || abs(gainDb) < 0.0001f ||
            frequencyHz <= 0f || frequencyHz >= sampleRate * 0.475f
        ) return Biquad.IDENTITY

        val omega = 2.0 * PI * frequencyHz.toDouble() / sampleRate.toDouble()
        val cosine = cos(omega)
        val sine = sin(omega)
        val amplitude = 10.0.pow(gainDb.toDouble() / 40.0)
        val alpha = sine / 2.0 * kotlin.math.sqrt(
            (amplitude + 1.0 / amplitude) * (1.0 / slope.toDouble() - 1.0) + 2.0
        )
        val beta = 2.0 * kotlin.math.sqrt(amplitude) * alpha

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double

        if (low) {
            b0 = amplitude * ((amplitude + 1.0) - (amplitude - 1.0) * cosine + beta)
            b1 = 2.0 * amplitude * ((amplitude - 1.0) - (amplitude + 1.0) * cosine)
            b2 = amplitude * ((amplitude + 1.0) - (amplitude - 1.0) * cosine - beta)
            a0 = (amplitude + 1.0) + (amplitude - 1.0) * cosine + beta
            a1 = -2.0 * ((amplitude - 1.0) + (amplitude + 1.0) * cosine)
            a2 = (amplitude + 1.0) + (amplitude - 1.0) * cosine - beta
        } else {
            b0 = amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosine + beta)
            b1 = -2.0 * amplitude * ((amplitude - 1.0) + (amplitude + 1.0) * cosine)
            b2 = amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosine - beta)
            a0 = (amplitude + 1.0) - (amplitude - 1.0) * cosine + beta
            a1 = 2.0 * ((amplitude - 1.0) - (amplitude + 1.0) * cosine)
            a2 = (amplitude + 1.0) - (amplitude - 1.0) * cosine - beta
        }

        return Biquad(
            b0 = (b0 / a0).toFloat(),
            b1 = (b1 / a0).toFloat(),
            b2 = (b2 / a0).toFloat(),
            a1 = (a1 / a0).toFloat(),
            a2 = (a2 / a0).toFloat()
        )
    }

    fun peaking(sampleRate: Int, frequencyHz: Float, gainDb: Float, q: Float): Biquad {
        if (sampleRate <= 0 || q <= 0f || abs(gainDb) < 0.0001f ||
            frequencyHz <= 0f || frequencyHz >= sampleRate * 0.475f
        ) return Biquad.IDENTITY

        val omega = 2.0 * PI * frequencyHz.toDouble() / sampleRate.toDouble()
        val alpha = sin(omega) / (2.0 * q.toDouble())
        val a = 10.0.pow(gainDb.toDouble() / 40.0)
        val cosOmega = cos(omega)
        val a0 = 1.0 + alpha / a

        return Biquad(
            b0 = ((1.0 + alpha * a) / a0).toFloat(),
            b1 = ((-2.0 * cosOmega) / a0).toFloat(),
            b2 = ((1.0 - alpha * a) / a0).toFloat(),
            a1 = ((-2.0 * cosOmega) / a0).toFloat(),
            a2 = ((1.0 - alpha / a) / a0).toFloat()
        )
    }
}

@UnstableApi
object OuterSonicAudioEngine {
    @Volatile
    var processor: TenBandEqualizerProcessor? = null
        private set

    @Volatile
    var routedOutputs: List<OutputDevice>? = null
        private set

    @Volatile
    var virtualSurroundProcessor: OsVirtualSurroundProcessor? = null
        private set

    fun updateRoutedOutputs(outputs: List<OutputDevice>?) {
        routedOutputs = outputs?.toList()
    }

    fun attach(processor: TenBandEqualizerProcessor) {
        this.processor = processor
    }

    fun detach(processor: TenBandEqualizerProcessor?) {
        if (this.processor === processor) this.processor = null
    }

    fun attachVirtualSurround(processor: OsVirtualSurroundProcessor) {
        virtualSurroundProcessor = processor
    }

    fun detachVirtualSurround(processor: OsVirtualSurroundProcessor?) {
        if (virtualSurroundProcessor === processor) virtualSurroundProcessor = null
    }
}
