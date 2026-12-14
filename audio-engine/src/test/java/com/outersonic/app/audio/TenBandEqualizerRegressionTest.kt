package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class TenBandEqualizerRegressionTest {

    @Test
    fun unsupportedPcmFormatClearsPreviousLimiterGainReductionTelemetry() {
        val sampleRate = 48_000
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.setPreampDb(TenBandEqualizerProcessor.MAX_PREAMP_DB)
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT))
        processor.flush()

        val frames = 4_800
        val input = ByteBuffer.allocateDirect(frames * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(frames) { input.putShort(30_000.toShort()) }
        input.flip()

        processor.queueInput(input)
        processor.getOutput()
        assertTrue(
            "The high input level and preamp boost should engage the sample-peak limiter",
            processor.limiterGainReductionDb < -2f
        )

        val unsupported = processor.configure(
            AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_FLOAT)
        )

        assertEquals(AudioProcessor.AudioFormat.NOT_SET, unsupported)
        assertEquals(0f, processor.limiterGainReductionDb, 0.0001f)
        assertEquals(0f, processor.effectivePreampDb, 0.0001f)
    }

    @Test
    fun automaticHeadroomCoversNarrowCombinedPeaksBetweenLogScanPoints() {
        val sampleRate = 48_000
        // Exercise both a gap in the former 256-point grid and a worst-case
        // half-step in the denser production grid.
        val peakCenters = listOf(
            midpointBetweenLogScanPoints(sampleRate, 256, 1_000.0),
            midpointBetweenLogScanPoints(sampleRate, 2_048, 1_000.0)
        )

        peakCenters.forEach { peakCenterHz ->
            val processor = TenBandEqualizerProcessor()
            processor.configure(
                AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
            )
            processor.applySettingsSnapshot(
                TenBandEqualizerProcessor.Settings(
                    enabled = true,
                    gainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) {
                        TenBandEqualizerProcessor.MAX_GAIN_DB
                    },
                    bassDb = TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB,
                    trebleDb = TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB,
                    vocalDb = TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB,
                    parametricFilters = List(TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT) {
                        ParametricEqBand(
                            enabled = true,
                            type = ParametricFilterType.PEAK,
                            frequencyHz = peakCenterHz.toFloat(),
                            q = ParametricEqBand.MAX_PEAK_Q,
                            gainDb = ParametricEqBand.MAX_GAIN_DB
                        )
                    }
                )
            )

            val settings = processor.snapshot()
            val measuredPeakDb = denseCombinedResponsePeakDb(settings, sampleRate)

            assertTrue(
                "Auto-headroom must not saturate at the former -48 dB floor",
                settings.calculatedAutoHeadroomDb < -48f
            )
            assertTrue(
                "Auto-headroom must cover the dense response sweep; " +
                    "peak=$measuredPeakDb dB, headroom=${settings.calculatedAutoHeadroomDb} dB, " +
                    "center=${peakCenterHz} Hz",
                measuredPeakDb + settings.calculatedAutoHeadroomDb <= 0.05
            )
        }
    }

    private fun midpointBetweenLogScanPoints(
        sampleRate: Int,
        points: Int,
        nearFrequencyHz: Double
    ): Double {
        val minimumFrequency = 20.0
        val maximumFrequency = minOf(20_000.0, sampleRate * 0.475)
        val logRange = ln(maximumFrequency / minimumFrequency)
        val position = ln(nearFrequencyHz / minimumFrequency) / logRange * points
        val lowerIndex = position.toInt().coerceIn(0, points - 1)
        val lower = minimumFrequency * exp(logRange * lowerIndex / points)
        val upper = minimumFrequency * exp(logRange * (lowerIndex + 1) / points)
        return sqrt(lower * upper)
    }

    private fun denseCombinedResponsePeakDb(
        settings: TenBandEqualizerProcessor.Settings,
        sampleRate: Int
    ): Double {
        if (!settings.enabled) return 0.0

        val cascade = buildList {
            settings.gainsDb.forEachIndexed { index, gain ->
                if (abs(gain) >= 0.001f) {
                    add(
                        EqualizerMath.peaking(
                            sampleRate,
                            TenBandEqualizerProcessor.FREQUENCIES_HZ[index],
                            gain,
                            1f
                        )
                    )
                }
            }

            if (abs(settings.bassDb) >= 0.001f) {
                add(EqualizerMath.lowShelf(sampleRate, TenBandEqualizerProcessor.BASS_SHELF_HZ, settings.bassDb))
            }
            if (abs(settings.vocalDb) >= 0.001f) {
                add(
                    EqualizerMath.peaking(
                        sampleRate,
                        TenBandEqualizerProcessor.VOCAL_CENTER_HZ,
                        settings.vocalDb,
                        TenBandEqualizerProcessor.VOCAL_FILTER_Q
                    )
                )
            }
            if (abs(settings.trebleDb) >= 0.001f) {
                add(
                    EqualizerMath.highShelf(
                        sampleRate,
                        TenBandEqualizerProcessor.TREBLE_SHELF_HZ,
                        settings.trebleDb
                    )
                )
            }

            settings.parametricFilters.forEach { configured ->
                val filter = configured.sanitized()
                if (!filter.enabled || abs(filter.gainDb) < 0.001f) return@forEach

                val maximumFilterFrequency = minOf(
                    ParametricEqBand.MAX_FREQUENCY_HZ,
                    sampleRate * 0.45f
                )
                val frequency = filter.frequencyHz.coerceIn(
                    ParametricEqBand.MIN_FREQUENCY_HZ,
                    maximumFilterFrequency
                )
                add(
                    when (filter.type) {
                        ParametricFilterType.PEAK ->
                            EqualizerMath.peaking(sampleRate, frequency, filter.gainDb, filter.q)
                        ParametricFilterType.LOW_SHELF ->
                            EqualizerMath.lowShelf(sampleRate, frequency, filter.gainDb, filter.q)
                        ParametricFilterType.HIGH_SHELF ->
                            EqualizerMath.highShelf(sampleRate, frequency, filter.gainDb, filter.q)
                    }
                )
            }
        }

        val minimumFrequency = 20.0
        val maximumFrequency = minOf(20_000.0, sampleRate * 0.475)
        val sweepPoints = 16_384
        val logRange = ln(maximumFrequency / minimumFrequency)
        var maximumMagnitude = 1.0

        for (index in 0..sweepPoints) {
            val frequency = minimumFrequency * exp(logRange * index / sweepPoints)
            var magnitude = 1.0
            cascade.forEach { filter ->
                magnitude *= filter.magnitudeAt(sampleRate, frequency)
            }
            if (magnitude.isFinite() && magnitude > maximumMagnitude) {
                maximumMagnitude = magnitude
            }
        }

        return 20.0 * log10(maximumMagnitude)
    }
}
