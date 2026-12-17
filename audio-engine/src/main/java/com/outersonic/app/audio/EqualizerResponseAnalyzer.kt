package com.outersonic.app.audio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.min

import androidx.media3.common.util.UnstableApi

/**
 * Deterministic small-signal response analysis for the Internal Player EQ cascade.
 *
 * The analyzer rebuilds the same biquad stages used by [TenBandEqualizerProcessor],
 * calculates automatic headroom over the engine's 2,048-interval logarithmic scan,
 * then samples the headroom-adjusted cascade for a report. Run this diagnostic off
 * the real-time audio callback.
 *
 * The result excludes the input-dependent sample-peak limiter and soft clipper:
 * those nonlinear stages cannot be represented by one fixed linear frequency curve.
 */
@OptIn(UnstableApi::class)
object EqualizerResponseAnalyzer {
    const val DEFAULT_POINT_COUNT = 4_097
    const val MIN_POINT_COUNT = 16
    const val MAX_POINT_COUNT = 32_769
    const val MIN_FREQUENCY_HZ = 20.0
    const val MAX_FREQUENCY_HZ = 20_000.0
    const val AUTO_HEADROOM_SCAN_INTERVALS = 2_048
    const val AUTO_HEADROOM_MARGIN_DB = 1.0
    const val AUTO_HEADROOM_FLOOR_DB = -96.0

    data class Point(
        val frequencyHz: Double,
        val gainDb: Double
    )

    data class Report(
        val sampleRateHz: Int,
        val effectivePreampDb: Double,
        val automaticHeadroomDb: Double,
        val minimumGainDb: Double,
        val minimumAtHz: Double,
        val maximumGainDb: Double,
        val maximumAtHz: Double,
        val points: List<Point>,
        val includesSamplePeakLimiter: Boolean = false,
        val includesSoftClipper: Boolean = false
    ) {
        /** CSV for deterministic offline review; this is not an acoustic measurement. */
        fun toCsv(): String = buildString {
            append("frequency_hz,gain_db\n")
            points.forEach { point ->
                append(point.frequencyHz)
                append(',')
                append(point.gainDb)
                append('\n')
            }
        }
    }

    /**
     * Analyze a settings snapshot at the specified PCM sample rate.
     *
     * This method sanitizes public settings values independently and recomputes
     * auto-headroom, rather than trusting the snapshot's cached headroom field.
     */
    fun analyze(
        settings: TenBandEqualizerProcessor.Settings,
        sampleRateHz: Int,
        pointCount: Int = DEFAULT_POINT_COUNT
    ): Report {
        require(sampleRateHz > 0) { "Sample rate must be positive." }
        require(pointCount in MIN_POINT_COUNT..MAX_POINT_COUNT) {
            "Point count must be between $MIN_POINT_COUNT and $MAX_POINT_COUNT."
        }

        val maximumFrequencyHz = min(MAX_FREQUENCY_HZ, sampleRateHz * 0.475)
        require(maximumFrequencyHz > MIN_FREQUENCY_HZ) {
            "Sample rate is too low for the 20 Hz response-analysis range."
        }

        if (!settings.enabled) {
            val points = createPoints(
                sampleRateHz = sampleRateHz,
                minimumFrequencyHz = MIN_FREQUENCY_HZ,
                maximumFrequencyHz = maximumFrequencyHz,
                pointCount = pointCount,
                filters = emptyList(),
                effectivePreampDb = 0.0
            )
            return createReport(sampleRateHz, 0.0, 0.0, points)
        }

        val safePreampDb = finiteClamp(
            settings.preampDb,
            TenBandEqualizerProcessor.MIN_PREAMP_DB,
            TenBandEqualizerProcessor.MAX_PREAMP_DB,
            fallback = 0f
        ).toDouble()
        val filters = createFilterCascade(settings, sampleRateHz)
        val automaticHeadroomDb = if (settings.autoHeadroomEnabled) {
            calculateAutomaticHeadroomDb(
                filters = filters,
                sampleRateHz = sampleRateHz,
                maximumFrequencyHz = maximumFrequencyHz
            )
        } else {
            0.0
        }
        val effectivePreampDb = safePreampDb + automaticHeadroomDb
        val points = createPoints(
            sampleRateHz = sampleRateHz,
            minimumFrequencyHz = MIN_FREQUENCY_HZ,
            maximumFrequencyHz = maximumFrequencyHz,
            pointCount = pointCount,
            filters = filters,
            effectivePreampDb = effectivePreampDb
        )
        return createReport(
            sampleRateHz = sampleRateHz,
            effectivePreampDb = effectivePreampDb,
            automaticHeadroomDb = automaticHeadroomDb,
            points = points
        )
    }

    private fun createFilterCascade(
        settings: TenBandEqualizerProcessor.Settings,
        sampleRateHz: Int
    ): List<Biquad> {
        val filters = ArrayList<Biquad>(1 + TenBandEqualizerProcessor.BAND_COUNT +
            TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT + 2)

        val bassDb = finiteClamp(
            settings.bassDb,
            TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
            TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB,
            fallback = 0f
        )
        if (abs(bassDb) >= MIN_ACTIVE_GAIN_DB) {
            filters += EqualizerMath.lowShelf(
                sampleRateHz,
                TenBandEqualizerProcessor.BASS_SHELF_HZ,
                bassDb
            )
        }

        repeat(TenBandEqualizerProcessor.BAND_COUNT) { index ->
            val gainDb = finiteClamp(
                settings.gainsDb.getOrNull(index) ?: 0f,
                TenBandEqualizerProcessor.MIN_GAIN_DB,
                TenBandEqualizerProcessor.MAX_GAIN_DB,
                fallback = 0f
            )
            if (abs(gainDb) >= MIN_ACTIVE_GAIN_DB) {
                filters += EqualizerMath.peaking(
                    sampleRateHz,
                    TenBandEqualizerProcessor.FREQUENCIES_HZ[index],
                    gainDb,
                    GRAPHIC_EQ_Q
                )
            }
        }

        val safeMaximumPeqFrequency = minOf(
            ParametricEqBand.MAX_FREQUENCY_HZ,
            sampleRateHz * PEQ_MAX_SAMPLE_RATE_FRACTION
        )
        repeat(TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT) { index ->
            val requested = settings.parametricFilters.getOrNull(index)
                ?: ParametricEqBand()
            val safe = requested.sanitized()
            if (safe.enabled && abs(safe.gainDb) >= MIN_ACTIVE_GAIN_DB) {
                val frequencyHz = safe.frequencyHz.coerceIn(
                    ParametricEqBand.MIN_FREQUENCY_HZ,
                    safeMaximumPeqFrequency
                )
                val filter = when (safe.type) {
                    ParametricFilterType.PEAK -> EqualizerMath.peaking(
                        sampleRateHz, frequencyHz, safe.gainDb, safe.q
                    )
                    ParametricFilterType.LOW_SHELF -> EqualizerMath.lowShelf(
                        sampleRateHz, frequencyHz, safe.gainDb, safe.q
                    )
                    ParametricFilterType.HIGH_SHELF -> EqualizerMath.highShelf(
                        sampleRateHz, frequencyHz, safe.gainDb, safe.q
                    )
                }
                filters += filter
            }
        }

        val vocalDb = finiteClamp(
            settings.vocalDb,
            TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
            TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB,
            fallback = 0f
        )
        if (abs(vocalDb) >= MIN_ACTIVE_GAIN_DB) {
            filters += EqualizerMath.peaking(
                sampleRateHz,
                TenBandEqualizerProcessor.VOCAL_CENTER_HZ,
                vocalDb,
                TenBandEqualizerProcessor.VOCAL_FILTER_Q
            )
        }

        val trebleDb = finiteClamp(
            settings.trebleDb,
            TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
            TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB,
            fallback = 0f
        )
        if (abs(trebleDb) >= MIN_ACTIVE_GAIN_DB) {
            filters += EqualizerMath.highShelf(
                sampleRateHz,
                TenBandEqualizerProcessor.TREBLE_SHELF_HZ,
                trebleDb
            )
        }
        return filters
    }

    private fun calculateAutomaticHeadroomDb(
        filters: List<Biquad>,
        sampleRateHz: Int,
        maximumFrequencyHz: Double
    ): Double {
        if (filters.isEmpty()) return 0.0
        var maximumFilterGainDb = 0.0
        val logRange = ln(maximumFrequencyHz / MIN_FREQUENCY_HZ)
        for (index in 0..AUTO_HEADROOM_SCAN_INTERVALS) {
            val frequencyHz = MIN_FREQUENCY_HZ *
                exp(logRange * index / AUTO_HEADROOM_SCAN_INTERVALS)
            val gainDb = cascadeGainDb(filters, sampleRateHz, frequencyHz)
            if (gainDb.isFinite() && gainDb > maximumFilterGainDb) {
                maximumFilterGainDb = gainDb
            }
        }
        return if (maximumFilterGainDb > HEADROOM_ACTIVATION_DB) {
            (-maximumFilterGainDb - AUTO_HEADROOM_MARGIN_DB)
                .coerceAtLeast(AUTO_HEADROOM_FLOOR_DB)
        } else {
            0.0
        }
    }

    private fun createPoints(
        sampleRateHz: Int,
        minimumFrequencyHz: Double,
        maximumFrequencyHz: Double,
        pointCount: Int,
        filters: List<Biquad>,
        effectivePreampDb: Double
    ): List<Point> {
        val points = ArrayList<Point>(pointCount)
        val logRange = ln(maximumFrequencyHz / minimumFrequencyHz)
        repeat(pointCount) { index ->
            val fraction = index.toDouble() / (pointCount - 1)
            val frequencyHz = minimumFrequencyHz * exp(logRange * fraction)
            points += Point(
                frequencyHz = frequencyHz,
                gainDb = effectivePreampDb +
                    cascadeGainDb(filters, sampleRateHz, frequencyHz)
            )
        }
        return points
    }

    private fun cascadeGainDb(
        filters: List<Biquad>,
        sampleRateHz: Int,
        frequencyHz: Double
    ): Double {
        var gainDb = 0.0
        filters.forEach { filter ->
            val magnitude = filter.magnitudeAt(sampleRateHz, frequencyHz)
            if (!magnitude.isFinite() || magnitude <= 0.0) return Double.NaN
            gainDb += 20.0 * log10(magnitude)
        }
        return gainDb
    }

    private fun createReport(
        sampleRateHz: Int,
        effectivePreampDb: Double,
        automaticHeadroomDb: Double,
        points: List<Point>
    ): Report {
        val minimum = points.minBy { it.gainDb }
        val maximum = points.maxBy { it.gainDb }
        return Report(
            sampleRateHz = sampleRateHz,
            effectivePreampDb = effectivePreampDb,
            automaticHeadroomDb = automaticHeadroomDb,
            minimumGainDb = minimum.gainDb,
            minimumAtHz = minimum.frequencyHz,
            maximumGainDb = maximum.gainDb,
            maximumAtHz = maximum.frequencyHz,
            points = points
        )
    }

    private fun finiteClamp(
        value: Float,
        minimum: Float,
        maximum: Float,
        fallback: Float
    ): Float = if (value.isFinite()) value.coerceIn(minimum, maximum) else fallback

    private const val GRAPHIC_EQ_Q = 1f
    private const val PEQ_MAX_SAMPLE_RATE_FRACTION = 0.45f
    private const val MIN_ACTIVE_GAIN_DB = 0.001f
    private const val HEADROOM_ACTIVATION_DB = 0.05
}
