package com.outersonic.app.audio.external

import androidx.media3.common.util.UnstableApi
import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.EqualizerResponseAnalyzer
import com.outersonic.app.audio.PresetAvailability
import com.outersonic.app.audio.PresetOutputLevelMatcher
import com.outersonic.app.audio.TenBandEqualizerProcessor
import kotlin.math.ln

/**
 * Converts an implemented Outer Sonic recipe into a response that Android's
 * device-specific native graphic Equalizer can represent.
 *
 * The Internal Player's ten graphic bands and five PEQ filters are combined
 * before reduction to the native band centers. Five-band output is necessarily
 * an approximation; narrow PEQ detail and spatial processing cannot be reproduced
 * exactly by this external compatibility route.
 */
internal object ExternalGlobalEqualizerPresetMapper {
    const val RESPONSE_SAMPLE_RATE_HZ = 96_000
    const val RESPONSE_POINT_COUNT = 8_193

    fun isMappable(preset: EqualizerPreset): Boolean = preset.availability == PresetAvailability.AVAILABLE

    @UnstableApi
    fun mapPreset(
        preset: EqualizerPreset,
        centerFrequenciesHz: List<Int>,
        minimumLevelMillibels: Int,
        maximumLevelMillibels: Int
    ): MappedGlobalEqualizerCurve {
        require(isMappable(preset)) { "This recipe is planned or personal-only and cannot be mapped to external audio." }
        val settings = TenBandEqualizerProcessor.Settings(
            enabled = true,
            gainsDb = preset.gainsDb,
            preampDb = PresetOutputLevelMatcher.outputTrimDb(preset, spatialOutputProfile = null),
            autoHeadroomEnabled = true,
            parametricFilters = preset.parametricFilters
        )
        return mapSettings(settings, centerFrequenciesHz, minimumLevelMillibels, maximumLevelMillibels)
    }

    @UnstableApi
    internal fun mapSettings(
        settings: TenBandEqualizerProcessor.Settings,
        centerFrequenciesHz: List<Int>,
        minimumLevelMillibels: Int,
        maximumLevelMillibels: Int
    ): MappedGlobalEqualizerCurve {
        val report = EqualizerResponseAnalyzer.analyze(
            settings = settings.copy(enabled = true),
            sampleRateHz = RESPONSE_SAMPLE_RATE_HZ,
            pointCount = RESPONSE_POINT_COUNT
        )
        val sampledTenBandCurve = GlobalEqualizerBandMapper.targetFrequenciesHz.map { frequencyHz ->
            sampleLogResponse(report.points, frequencyHz.toDouble()).toFloat()
        }
        return GlobalEqualizerBandMapper.map(
            gainsDb = sampledTenBandCurve,
            centerFrequenciesHz = centerFrequenciesHz,
            minimumLevelMillibels = minimumLevelMillibels,
            maximumLevelMillibels = maximumLevelMillibels
        )
    }

    @UnstableApi
    private fun sampleLogResponse(points: List<EqualizerResponseAnalyzer.Point>, frequencyHz: Double): Double {
        require(points.isNotEmpty() && frequencyHz > 0.0) { "A non-empty response and positive target frequency are required." }
        val upperResult = points.binarySearch { point -> point.frequencyHz.compareTo(frequencyHz) }
        if (upperResult >= 0) return points[upperResult].gainDb
        val upperIndex = -upperResult - 1
        if (upperIndex <= 0) return points.first().gainDb
        if (upperIndex >= points.size) return points.last().gainDb
        val lower = points[upperIndex - 1]
        val upper = points[upperIndex]
        val fraction = (ln(frequencyHz) - ln(lower.frequencyHz)) / (ln(upper.frequencyHz) - ln(lower.frequencyHz))
        return lower.gainDb + (upper.gainDb - lower.gainDb) * fraction
    }
}
