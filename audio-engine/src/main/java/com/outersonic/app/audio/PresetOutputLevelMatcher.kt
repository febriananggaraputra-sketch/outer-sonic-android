package com.outersonic.app.audio

import androidx.media3.common.util.UnstableApi
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Static preset gain trim derived from an equal-energy-per-octave (pink-noise)
 * estimate of the Internal Player's small-signal chain.
 *
 * The estimate includes the EQ cascade and the nominal linear mid/side widening
 * plus 5 ms side reflection for the selected OS ULTRA output profile. It does
 * not model the input-dependent side limiter, final sample-peak limiter, soft
 * clipping, programme loudness, device response or acoustic room/headphone response.
 * This is a deterministic level reference, not LUFS normalization or calibration.
 */
@UnstableApi
object PresetOutputLevelMatcher {
    data class Measurement(
        val pinkNoiseLevelBeforeTrimDb: Double,
        val outputTrimDb: Float,
        val pinkNoiseLevelAfterTrimDb: Double,
        val maximumEqResponseBeforeTrimDb: Double,
        val maximumEqResponseAfterTrimDb: Double
    )

    const val REFERENCE_SAMPLE_RATE_HZ = 48_000
    const val RESPONSE_POINT_COUNT = 2_049
    const val TARGET_PINK_NOISE_LEVEL_DB = -4.0
    const val MIN_OUTPUT_TRIM_DB = -12.0
    const val MAX_POSITIVE_TRIM_DB = 0.75

    private const val OS_ULTRA_REFLECTION_DELAY_MS = 5.0

    private val measurements = ConcurrentHashMap<String, Measurement>()

    /**
     * Pass null for an external native-EQ mapping, where OS ULTRA spatial
     * processing is intentionally unavailable.
     */
    fun outputTrimDb(
        preset: EqualizerPreset,
        spatialOutputProfile: OsUltraOutputProfile? = OsUltraOutputProfile.GENERAL_STEREO,
        spatialIntensityPercent: Float = preset.osUltraIntensityPercent ?: 0f
    ): Float = measurement(
        preset = preset,
        spatialOutputProfile = spatialOutputProfile,
        spatialIntensityPercent = spatialIntensityPercent
    ).outputTrimDb

    fun measurement(
        preset: EqualizerPreset,
        spatialOutputProfile: OsUltraOutputProfile? = OsUltraOutputProfile.GENERAL_STEREO,
        spatialIntensityPercent: Float = preset.osUltraIntensityPercent ?: 0f
    ): Measurement {
        // Use a 1% cache step so UI intensity changes remain bounded in memory.
        val safeIntensityPercent = if (spatialOutputProfile == null) {
            0
        } else {
            spatialIntensityPercent.takeIf(Float::isFinite)
                ?.roundToInt()
                ?.coerceIn(
                    OsVirtualSurroundProcessor.MIN_INTENSITY_PERCENT.roundToInt(),
                    OsVirtualSurroundProcessor.MAX_INTENSITY_PERCENT.roundToInt()
                ) ?: 0
        }
        val profileKey = spatialOutputProfile?.name ?: "NO_SPATIAL"
        return measurements.computeIfAbsent("${preset.id}:$profileKey:$safeIntensityPercent") {
            calculateMeasurement(preset, spatialOutputProfile, safeIntensityPercent.toFloat())
        }
    }

    internal fun calculateMeasurement(
        preset: EqualizerPreset,
        spatialOutputProfile: OsUltraOutputProfile?,
        spatialIntensityPercent: Float = preset.osUltraIntensityPercent ?: 0f
    ): Measurement {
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
        val intensity = if (spatialOutputProfile != null && spatialIntensityPercent.isFinite()) {
            spatialIntensityPercent.coerceIn(
                OsVirtualSurroundProcessor.MIN_INTENSITY_PERCENT,
                OsVirtualSurroundProcessor.MAX_INTENSITY_PERCENT
            ) / 100.0
        } else {
            0.0
        }
        val widthAddition = (spatialOutputProfile?.maxStereoWidthAddition ?: 0f) * intensity
        val reflection = (spatialOutputProfile?.maxEarlyReflection ?: 0f) * intensity
        val delayFrames = (REFERENCE_SAMPLE_RATE_HZ * OS_ULTRA_REFLECTION_DELAY_MS / 1_000.0)
            .roundToInt()
            .coerceAtLeast(1)

        // For uncorrelated stereo programme material, mid and side carry equal
        // expected power. OS ULTRA leaves mid linear and applies this transfer
        // function only to side: H(f) = (1 + width) + reflection * exp(-j*w*tau).
        // Averaging on the analyzer's log-frequency grid models equal energy/octave.
        val meanPower = report.points
            .asSequence()
            .map { point ->
                val phase = 2.0 * PI * point.frequencyHz * delayFrames / REFERENCE_SAMPLE_RATE_HZ
                val sideReal = 1.0 + widthAddition + reflection * cos(phase)
                val sideImaginary = -reflection * kotlin.math.sin(phase)
                val sidePowerRatio = sideReal * sideReal + sideImaginary * sideImaginary
                val stereoPowerRatio = (1.0 + sidePowerRatio) * 0.5
                10.0.pow(point.gainDb / 10.0) * stereoPowerRatio
            }
            .average()
            .coerceAtLeast(1.0e-12)
        val pinkNoiseLevelDb = 10.0 * log10(meanPower)
        val trimDb = (TARGET_PINK_NOISE_LEVEL_DB - pinkNoiseLevelDb)
            .coerceIn(MIN_OUTPUT_TRIM_DB, MAX_POSITIVE_TRIM_DB)
        return Measurement(
            pinkNoiseLevelBeforeTrimDb = pinkNoiseLevelDb,
            outputTrimDb = trimDb.toFloat(),
            pinkNoiseLevelAfterTrimDb = pinkNoiseLevelDb + trimDb,
            maximumEqResponseBeforeTrimDb = report.maximumGainDb,
            maximumEqResponseAfterTrimDb = report.maximumGainDb + trimDb
        )
    }
}
