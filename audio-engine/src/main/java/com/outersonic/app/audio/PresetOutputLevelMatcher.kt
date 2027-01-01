package com.outersonic.app.audio

import java.util.concurrent.ConcurrentHashMap
import androidx.media3.common.util.UnstableApi
import kotlin.math.log10
import kotlin.math.pow

@UnstableApi
/**
 * Static preset gain trim derived from a deterministic, equal-energy-per-octave
 * (pink-noise) estimate of the same small-signal response used by the DSP engine.
 *
 * This is a reference level match, not programme-aware LUFS normalization,
 * device calibration, or an acoustic measurement. Auto-headroom remains enabled.
 */
object PresetOutputLevelMatcher {
    data class Measurement(
        val pinkNoiseLevelBeforeTrimDb: Double,
        val outputTrimDb: Float,
        val pinkNoiseLevelAfterTrimDb: Double,
        val maximumResponseBeforeTrimDb: Double,
        val maximumResponseAfterTrimDb: Double
    )

    const val REFERENCE_SAMPLE_RATE_HZ = 48_000
    const val RESPONSE_POINT_COUNT = 2_049
    const val TARGET_PINK_NOISE_LEVEL_DB = -4.0
    const val MIN_OUTPUT_TRIM_DB = -12.0
    const val MAX_POSITIVE_TRIM_DB = 0.75

    private val measurements = ConcurrentHashMap<String, Measurement>()

    fun outputTrimDb(preset: EqualizerPreset): Float = measurement(preset).outputTrimDb

    fun measurement(preset: EqualizerPreset): Measurement =
        measurements.computeIfAbsent(preset.id) { calculateMeasurement(preset) }

    internal fun calculateMeasurement(preset: EqualizerPreset): Measurement {
        val settings = TenBandEqualizerProcessor.Settings(
            enabled = true,
            gainsDb = preset.gainsDb,
            parametricFilters = preset.parametricFilters,
            autoHeadroomEnabled = true
        )
        val report = EqualizerResponseAnalyzer.analyze(
            settings = settings,
            sampleRateHz = REFERENCE_SAMPLE_RATE_HZ,
            pointCount = RESPONSE_POINT_COUNT
        )
        val meanPower = report.points
            .asSequence()
            .map { point -> 10.0.pow(point.gainDb / 10.0) }
            .average()
            .coerceAtLeast(1.0e-12)
        val pinkNoiseLevelDb = 10.0 * log10(meanPower)
        val trimDb = (TARGET_PINK_NOISE_LEVEL_DB - pinkNoiseLevelDb)
            .coerceIn(MIN_OUTPUT_TRIM_DB, MAX_POSITIVE_TRIM_DB)
        return Measurement(
            pinkNoiseLevelBeforeTrimDb = pinkNoiseLevelDb,
            outputTrimDb = trimDb.toFloat(),
            pinkNoiseLevelAfterTrimDb = pinkNoiseLevelDb + trimDb,
            maximumResponseBeforeTrimDb = report.maximumGainDb,
            maximumResponseAfterTrimDb = report.maximumGainDb + trimDb
        )
    }
}
