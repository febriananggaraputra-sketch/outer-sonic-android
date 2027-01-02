package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class TenBandEqualizerProcessorTest {

    @Test
    fun availableBuiltInPresetsStayPinkNoiseLevelMatchedAcrossSpatialStates() {
        val presets = EqualizerPreset.entries.filter {
            it.availability == PresetAvailability.AVAILABLE
        }
        assertTrue("The available built-in catalogue must not be empty.", presets.isNotEmpty())
        assertEquals(
            "Matcher trim floor must match the processor's supported preamp floor.",
            TenBandEqualizerProcessor.MIN_PREAMP_DB,
            PresetOutputLevelMatcher.MIN_OUTPUT_TRIM_DB.toFloat(),
            0.0001f
        )

        val spatialProfiles = listOf<OsUltraOutputProfile?>(null) + OsUltraOutputProfile.entries
        presets.forEach { preset ->
            spatialProfiles.forEach { profile ->
                val manualIntensityPercent = preset.osUltraIntensityPercent
                    ?: OsVirtualSurroundProcessor.DEFAULT_INTENSITY_PERCENT
                val measurement = PresetOutputLevelMatcher.measurement(
                    preset = preset,
                    spatialOutputProfile = profile,
                    spatialIntensityPercent = manualIntensityPercent
                )
                val stateLabel = profile?.name ?: "NO_SPATIAL"

                assertEquals(
                    "${preset.id} / $stateLabel must reach the pink-noise target (before=${measurement.pinkNoiseLevelBeforeTrimDb} dB, trim=${measurement.outputTrimDb} dB, after=${measurement.pinkNoiseLevelAfterTrimDb} dB).",
                    PresetOutputLevelMatcher.TARGET_PINK_NOISE_LEVEL_DB,
                    measurement.pinkNoiseLevelAfterTrimDb,
                    0.15
                )
                assertTrue(
                    "${preset.id} / $stateLabel trim must remain bounded: ${measurement.outputTrimDb} dB.",
                    measurement.outputTrimDb in
                        PresetOutputLevelMatcher.MIN_OUTPUT_TRIM_DB.toFloat()..
                        PresetOutputLevelMatcher.MAX_POSITIVE_TRIM_DB.toFloat()
                )
                assertTrue(
                    "${preset.id} / $stateLabel matched response must retain a small peak reserve.",
                    measurement.maximumEqResponseAfterTrimDb <= -0.20
                )
            }
        }
    }

    @Test
    fun manualSpatialIntensityAndDisabledStateAreReflectedInPresetTrim() {
        val preset = EqualizerPreset.HIP_HOP_STUDIO_PRO
        val noSpatial = PresetOutputLevelMatcher.measurement(
            preset,
            spatialOutputProfile = null,
            spatialIntensityPercent = 0f
        )
        val lowSpatial = PresetOutputLevelMatcher.measurement(
            preset,
            OsUltraOutputProfile.GENERAL_STEREO,
            spatialIntensityPercent = 10f
        )
        val highSpatial = PresetOutputLevelMatcher.measurement(
            preset,
            OsUltraOutputProfile.GENERAL_STEREO,
            spatialIntensityPercent = 90f
        )

        listOf(noSpatial, lowSpatial, highSpatial).forEach { measurement ->
            assertEquals(
                PresetOutputLevelMatcher.TARGET_PINK_NOISE_LEVEL_DB,
                measurement.pinkNoiseLevelAfterTrimDb,
                0.15
            )
        }
        assertTrue("Enabling spatial widening must account for its output energy.", lowSpatial.outputTrimDb < noSpatial.outputTrimDb)
        assertTrue("Higher spatial intensity must use greater output compensation.", highSpatial.outputTrimDb < lowSpatial.outputTrimDb)
    }

    @Test
    fun karaokeStudioProAddsControlledBassWithLowShelfAndKeepsSubBandsRestrained() {
        val preset = EqualizerPreset.KARAOKE_STUDIO_PRO
        val lowShelf = preset.parametricFilters.first {
            it.enabled && it.type == ParametricFilterType.LOW_SHELF
        }

        assertEquals(72f, lowShelf.frequencyHz, 0.001f)
        assertEquals(1.6f, lowShelf.gainDb, 0.001f)
        assertTrue(preset.gainsDb[0] <= 0f)
        assertTrue(preset.gainsDb[1] <= 0f)
        assertTrue(preset.gainsDb[3] < 0f)
        assertTrue(preset.gainsDb[4] < 0f)
        assertTrue(preset.gainsDb[6] > 0f)
        assertTrue(preset.gainsDb[7] > 0f)
    }

    @Test
    fun externalAudioPresetMatchingExcludesInternalPlayerSpatialProcessing() {
        val preset = EqualizerPreset.HIP_HOP_STUDIO_PRO
        val external = PresetOutputLevelMatcher.measurement(preset, spatialOutputProfile = null)
        val internalGeneral = PresetOutputLevelMatcher.measurement(
            preset,
            OsUltraOutputProfile.GENERAL_STEREO
        )

        assertEquals(
            PresetOutputLevelMatcher.TARGET_PINK_NOISE_LEVEL_DB,
            external.pinkNoiseLevelAfterTrimDb,
            0.15
        )
        assertEquals(
            PresetOutputLevelMatcher.TARGET_PINK_NOISE_LEVEL_DB,
            internalGeneral.pinkNoiseLevelAfterTrimDb,
            0.15
        )
        assertTrue(
            "OS ULTRA's nominal stereo contribution must be accounted for by the Internal Player trim.",
            internalGeneral.outputTrimDb < external.outputTrimDb
        )
    }

    @Test
    fun applyingBuiltInPresetPublishesItsMatchedOutputTrim() {
        val processor = TenBandEqualizerProcessor()
        val preset = EqualizerPreset.HIP_HOP_STUDIO_PRO

        processor.applyPreset(
            preset,
            hasOsUltraAccess = true,
            spatialOutputProfile = OsUltraOutputProfile.GENERAL_STEREO,
            spatialIntensityPercent = 24f
        )

        assertEquals(
            PresetOutputLevelMatcher.outputTrimDb(
                preset,
                OsUltraOutputProfile.GENERAL_STEREO,
                spatialIntensityPercent = 24f
            ),
            processor.snapshot().preampDb,
            0.0001f
        )
        assertTrue(processor.snapshot().autoHeadroomEnabled)
    }

    @Test
    fun presetOutputLevelMatcherDefaultsToNoSpatialProcessing() {
        val preset = EqualizerPreset.HIP_HOP_STUDIO_PRO
        val defaultMeasurement = PresetOutputLevelMatcher.measurement(preset)
        val noSpatialMeasurement = PresetOutputLevelMatcher.measurement(
            preset,
            spatialOutputProfile = null,
            spatialIntensityPercent = 0f
        )
        val explicitSpatialMeasurement = PresetOutputLevelMatcher.measurement(
            preset,
            spatialOutputProfile = OsUltraOutputProfile.GENERAL_STEREO
        )

        assertEquals(
            noSpatialMeasurement.outputTrimDb,
            defaultMeasurement.outputTrimDb,
            0.0001f
        )
        assertTrue(
            "Spatial output compensation must only be included when an output profile is explicit.",
            explicitSpatialMeasurement.outputTrimDb < defaultMeasurement.outputTrimDb
        )
    }

    @Test
    fun applyingPresetWithoutSpatialContextUsesNonSpatialOutputTrim() {
        val preset = EqualizerPreset.HIP_HOP_GROOVE
        val processor = TenBandEqualizerProcessor()

        processor.applyPreset(preset)

        assertEquals(
            PresetOutputLevelMatcher.outputTrimDb(preset, spatialOutputProfile = null),
            processor.snapshot().preampDb,
            0.0001f
        )
        assertTrue(processor.snapshot().autoHeadroomEnabled)
    }

    @Test
    fun inPlaceCoefficientBuildersMatchReferenceBiquads() {
        val sampleRate = 48_000
        val mutable = MutableBiquad()
        listOf(
            Triple(125f, 6f, 1f),
            Triple(2_500f, -9f, 0.85f),
            Triple(8_000f, 3f, 1.5f)
        ).forEach { (frequency, gain, q) ->
            EqualizerMath.peakingInto(sampleRate, frequency, gain, q, mutable)
            val expected = EqualizerMath.peaking(sampleRate, frequency, gain, q)
            assertEquals(expected.b0, mutable.b0, 0.000001f)
            assertEquals(expected.b1, mutable.b1, 0.000001f)
            assertEquals(expected.b2, mutable.b2, 0.000001f)
            assertEquals(expected.a1, mutable.a1, 0.000001f)
            assertEquals(expected.a2, mutable.a2, 0.000001f)
        }
        listOf(100f to 6f, 8_000f to -6f).forEach { (frequency, gain) ->
            EqualizerMath.lowShelfInto(sampleRate, frequency, gain, 1f, mutable)
            val expectedLow = EqualizerMath.lowShelf(sampleRate, frequency, gain)
            assertEquals(expectedLow.b0, mutable.b0, 0.000001f)
            assertEquals(expectedLow.b1, mutable.b1, 0.000001f)
            assertEquals(expectedLow.b2, mutable.b2, 0.000001f)
            assertEquals(expectedLow.a1, mutable.a1, 0.000001f)
            assertEquals(expectedLow.a2, mutable.a2, 0.000001f)

            EqualizerMath.highShelfInto(sampleRate, frequency, gain, 1f, mutable)
            val expectedHigh = EqualizerMath.highShelf(sampleRate, frequency, gain)
            assertEquals(expectedHigh.b0, mutable.b0, 0.000001f)
            assertEquals(expectedHigh.b1, mutable.b1, 0.000001f)
            assertEquals(expectedHigh.b2, mutable.b2, 0.000001f)
            assertEquals(expectedHigh.a1, mutable.a1, 0.000001f)
            assertEquals(expectedHigh.a2, mutable.a2, 0.000001f)
        }
    }

    @Test
    fun zeroGainReturnsIdentityCoefficients() {
        val result = EqualizerMath.peaking(48_000, 1_000f, 0f, 1f)
        assertEquals(Biquad.IDENTITY, result)
    }

    @Test
    fun coefficientsRemainFiniteAtCommonSampleRates() {
        listOf(32_000, 44_100, 48_000, 88_200, 96_000).forEach { sampleRate ->
            val result = EqualizerMath.peaking(sampleRate, 8_000f, 9f, 1f)
            assertTrue(result.b0.isFinite())
            assertTrue(result.b1.isFinite())
            assertTrue(result.b2.isFinite())
            assertTrue(result.a1.isFinite())
            assertTrue(result.a2.isFinite())
        }
    }

    @Test
    fun smoothedGainParameterTrajectoryProducesStableBiquadCoefficients() {
        val sampleRate = 48_000
        val intervalFrames = sampleRate / 1_000
        val alpha = (1.0 - kotlin.math.exp(
            -intervalFrames.toDouble() /
                (TenBandEqualizerProcessor.PARAMETER_SMOOTHING_MS.toDouble() / 1_000.0 * sampleRate)
        )).toFloat()
        var gainDb = 0f
        var firstStep = 0f

        repeat(1_000) { step ->
            val next = gainDb + (12f - gainDb) * alpha
            gainDb = if (abs(12f - next) <= 0.001f) 12f else next
            val filter = EqualizerMath.peaking(sampleRate, 125f, gainDb, 1f)
            assertTrue(
                "Biquad denominator must stay within the Schur stability region",
                filter.a2 > -1f &&
                    filter.a2 < 1f &&
                    1f + filter.a1 + filter.a2 > 0f &&
                    1f - filter.a1 + filter.a2 > 0f
            )
            if (step == 0) firstStep = gainDb
        }

        assertTrue("The gain parameter should begin with a gradual step", firstStep in 0f..1f)
        assertEquals(12f, gainDb, 0.001f)
    }

    @Test
    fun preampChangesAreSmoothedAcrossAudioFrames() {
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT))
        processor.flush()

        val baseline = processConstantPcm(processor, 3_000, 64)
        assertTrue(baseline.all { it in 2_990..3_010 })

        processor.setPreampDb(12f)
        val ramped = processConstantPcm(processor, 3_000, 4_800)
        assertTrue(
            "The first audio frame should remain close to the previous gain",
            abs(ramped.first() - 3_000) < 200
        )
        assertTrue(
            "The gain should approach the new preamp value over the smoothing window",
            ramped.last() > 11_000
        )
    }

    private fun processConstantPcm(
        processor: TenBandEqualizerProcessor,
        sample: Int,
        frameCount: Int
    ): ShortArray {
        val input = ByteBuffer.allocateDirect(frameCount * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(frameCount) { input.putShort(sample.toShort()) }
        input.flip()
        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        return ShortArray(output.remaining() / Short.SIZE_BYTES) { output.short }
    }

    @Test
    fun graphicEqChangesAreSmoothedInTheLivePcmChain() {
        val sampleRate = 48_000
        val frequencyHz = 125.0
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT))
        processor.flush()

        val warmFrames = 3_840 // Ten cycles at 125 Hz.
        val warmInput = ShortArray(warmFrames) { index ->
            (5_000.0 * sin(2.0 * PI * frequencyHz * index / sampleRate)).toInt().toShort()
        }
        processPcm16(processor, warmInput)

        processor.setBandGainDb(2, 12f)
        val transitionFrames = 4_800
        val transitionInput = ShortArray(transitionFrames) { index ->
            (5_000.0 * sin(2.0 * PI * frequencyHz * (warmFrames + index) / sampleRate))
                .toInt().toShort()
        }
        val transitionOutput = processPcm16(processor, transitionInput)

        val earlyInputRms = rms(transitionInput, 0, 48)
        val earlyOutputRms = rms(transitionOutput, 0, 48)
        val settledInputRms = rms(transitionInput, transitionFrames - 960, transitionFrames)
        val settledOutputRms = rms(transitionOutput, transitionFrames - 960, transitionFrames)

        assertTrue("The first millisecond should not jump to the full EQ boost", earlyOutputRms < earlyInputRms * 1.5)
        assertTrue("The EQ should approach its target after the smoothing interval", settledOutputRms > settledInputRms * 2.5)
    }

    private fun processPcm16(
        processor: TenBandEqualizerProcessor,
        samples: ShortArray
    ): ShortArray {
        val input = ByteBuffer.allocateDirect(samples.size * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        samples.forEach(input::putShort)
        input.flip()
        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        return ShortArray(output.remaining() / Short.SIZE_BYTES) { output.short }
    }

    private fun rms(samples: ShortArray, start: Int, end: Int): Double {
        var energy = 0.0
        for (index in start until end) {
            val sample = samples[index].toDouble()
            energy += sample * sample
        }
        return sqrt(energy / (end - start))
    }

    @Test
    fun bypassPreservesPcmSamplesExactly() {
        val processor = TenBandEqualizerProcessor()
        processor.setEnabled(false)
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val expected = shortArrayOf(0, 1, -1, 4_000, -4_000, 20_000, -20_000, 12_345)
        val input = ByteBuffer.allocateDirect(expected.size * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        expected.forEach(input::putShort)
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val actual = ShortArray(expected.size) { output.short }

        assertTrue(expected.contentEquals(actual))
        assertTrue(processor.hasProcessedAudio)
    }

    @Test
    fun unsupportedFormatKeepsAutomaticHeadroomNeutralAfterSettingChanges() {
        val processor = TenBandEqualizerProcessor()
        val result = processor.configure(
            AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)
        )
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, result)

        processor.setBandGainDb(2, 12f)
        processor.setBassDb(6f)

        assertEquals(0f, processor.autoHeadroomDb, 0.0001f)
        assertEquals(0f, processor.snapshot().calculatedAutoHeadroomDb, 0.0001f)
    }

    @Test
    fun unsupportedFormatReconfigurationClearsPreviousProcessingStatus() {
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val input = ByteBuffer.allocateDirect(4 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .putShort(1_000)
            .putShort((-1_000).toShort())
            .putShort(1_000)
            .putShort((-1_000).toShort())
        input.flip()
        processor.queueInput(input)
        processor.getOutput()

        assertTrue(processor.hasProcessedAudio)
        assertTrue(processor.processedFrameCount > 0L)

        val result = processor.configure(
            AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)
        )

        assertEquals(AudioProcessor.AudioFormat.NOT_SET, result)
        assertTrue(!processor.supportsCurrentPcmFormat)
        assertTrue(!processor.hasProcessedAudio)
        assertEquals(0L, processor.processedFrameCount)
    }

    @Test
    fun lowShelfBoostsLowFrequencies() {
        val filter = EqualizerMath.lowShelf(48_000, 100f, 6f)
        val dcGain = (filter.b0 + filter.b1 + filter.b2) /
            (1f + filter.a1 + filter.a2)
        assertTrue("Expected low shelf to boost DC/low frequencies", dcGain > 1.8f)
    }

    @Test
    fun highShelfBoostsHighFrequencies() {
        val filter = EqualizerMath.highShelf(48_000, 8_000f, 6f)
        val nyquistGain = (filter.b0 - filter.b1 + filter.b2) /
            (1f - filter.a1 + filter.a2)
        assertTrue("Expected high shelf to boost Nyquist/high frequencies", nyquistGain > 1.8f)
    }

    @Test
    fun toneEnhancerControlsClampToSafeRange() {
        val processor = TenBandEqualizerProcessor()
        processor.setBassDb(20f)
        processor.setTrebleDb(-20f)
        processor.setVocalDb(4f)
        val settings = processor.snapshot()

        assertEquals(9f, settings.bassDb)
        assertEquals(-9f, settings.trebleDb)
        assertEquals(4f, settings.vocalDb)
    }

    @Test
    fun nonFiniteGainValuesFallBackToNeutralOrClampSafely() {
        val processor = TenBandEqualizerProcessor()
        processor.setBandGainDb(0, Float.NaN)
        processor.setBassDb(Float.NaN)
        processor.setTrebleDb(Float.POSITIVE_INFINITY)
        processor.setVocalDb(Float.NEGATIVE_INFINITY)

        val settings = processor.snapshot()
        assertEquals(0f, settings.gainsDb[0])
        assertEquals(0f, settings.bassDb)
        assertEquals(0f, settings.trebleDb)
        assertEquals(0f, settings.vocalDb)
        assertTrue(settings.gainsDb.all { it.isFinite() })
    }

    @Test
    fun applyingProfileSanitizesNonFiniteEqAndToneValues() {
        val processor = TenBandEqualizerProcessor()
        val profile = DeviceAudioProfile(
            id = "test",
            name = "Test profile",
            description = "Test only",
            reason = "Test non-finite input handling",
            equalizerGainsDb = listOf(
                Float.NaN,
                Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY
            ) + List(7) { 0f },
            bassDb = Float.NaN,
            trebleDb = Float.POSITIVE_INFINITY,
            vocalDb = Float.NEGATIVE_INFINITY
        )

        processor.applyDeviceProfile(profile)
        val settings = processor.snapshot()

        assertEquals(0f, settings.gainsDb[0])
        assertEquals(0f, settings.gainsDb[1])
        assertEquals(0f, settings.gainsDb[2])
        assertEquals(0f, settings.bassDb)
        assertEquals(0f, settings.trebleDb)
        assertEquals(0f, settings.vocalDb)
        assertTrue(settings.gainsDb.all { it.isFinite() })
    }

    @Test
    fun applyingProfileClampsFiniteOutOfRangeEqAndToneValues() {
        val processor = TenBandEqualizerProcessor()
        val profile = DeviceAudioProfile(
            id = "out-of-range",
            name = "Out of range",
            description = "Test only",
            reason = "Finite values must clamp to supported DSP limits",
            equalizerGainsDb = listOf(20f, -20f) + List(8) { 0f },
            bassDb = 20f,
            trebleDb = -20f,
            vocalDb = 30f
        )

        processor.applyDeviceProfile(profile)
        val settings = processor.snapshot()

        assertEquals(TenBandEqualizerProcessor.MAX_GAIN_DB, settings.gainsDb[0])
        assertEquals(TenBandEqualizerProcessor.MIN_GAIN_DB, settings.gainsDb[1])
        assertEquals(TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB, settings.bassDb)
        assertEquals(TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB, settings.trebleDb)
        assertEquals(TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB, settings.vocalDb)
    }

    @Test
    fun boostsToneNearSelectedBandCenter() {
        val sampleRate = 48_000
        val frequency = 125.0
        val frames = 7_200
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.setAutoHeadroomEnabled(false)
        processor.setBandGainDb(2, 9f)

        val input = ByteBuffer.allocateDirect(frames * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        val inputSamples = ShortArray(frames)
        for (i in 0 until frames) {
            val sample = (5_000.0 * sin(2.0 * PI * frequency * i / sampleRate)).toInt().toShort()
            inputSamples[i] = sample
            input.putShort(sample)
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())

        var inputEnergy = 0.0
        var outputEnergy = 0.0
        var measured = 0
        for (i in 600 until frames) {
            val before = inputSamples[i].toDouble()
            val after = output.short.toDouble()
            inputEnergy += before * before
            outputEnergy += after * after
            measured++
        }

        val inputRms = kotlin.math.sqrt(inputEnergy / measured)
        val outputRms = kotlin.math.sqrt(outputEnergy / measured)
        assertTrue("Expected the 125 Hz band boost to raise RMS", outputRms > inputRms * 1.6)
    }
    @Test
    fun builtInPresetLibraryContainsFifteenFreeAndFifteenPremiumRecipes() {
        assertEquals(30, EqualizerPreset.entries.size)
        assertEquals(15, EqualizerPreset.entries.count { it.tier == PresetTier.FREE })
        assertEquals(15, EqualizerPreset.entries.count { it.tier == PresetTier.PREMIUM })
        assertEquals(EqualizerPreset.entries.size, EqualizerPreset.entries.map { it.id }.distinct().size)
        assertEquals(EqualizerPreset.entries.size, EqualizerPreset.entries.map { it.label }.distinct().size)
        assertEquals(PresetCategory.HIP_HOP, EqualizerPreset.HIP_HOP_GROOVE.category)
        assertEquals(PresetCategory.HIP_HOP, EqualizerPreset.HIP_HOP_STUDIO_PRO.category)
        assertEquals(PresetCategory.KARAOKE, EqualizerPreset.KARAOKE_CLEAN.category)
        assertEquals(PresetCategory.KARAOKE, EqualizerPreset.KARAOKE_STUDIO_PRO.category)
        assertEquals(PresetCategory.REMIX, EqualizerPreset.REMIX_PULSE.category)
        assertEquals(PresetCategory.REMIX, EqualizerPreset.REMIX_PULSE_PRO.category)
        assertTrue(EqualizerPreset.REMIX_PULSE.isSelectable)
        assertTrue(!EqualizerPreset.REMIX_PULSE_PRO.isSelectable)
        assertEquals(PresetAvailability.AVAILABLE, EqualizerPreset.REMIX_PULSE_PRO.availability)
        assertTrue(EqualizerPreset.REMIX_PULSE.parametricFilters.none { it.enabled })
        assertEquals(TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT, EqualizerPreset.REMIX_PULSE_PRO.parametricFilters.size)
        assertTrue(EqualizerPreset.REMIX_PULSE_PRO.parametricFilters.all { it.enabled })
        assertTrue(EqualizerPreset.REMIX_PULSE.description.contains("Lampung-style remix"))
        assertTrue(EqualizerPreset.KARAOKE_CLEAN.isSelectable)
        assertTrue(!EqualizerPreset.KARAOKE_STUDIO_PRO.isSelectable)
        assertEquals(PresetAvailability.AVAILABLE, EqualizerPreset.KARAOKE_STUDIO_PRO.availability)
        assertTrue(EqualizerPreset.KARAOKE_CLEAN.parametricFilters.none { it.enabled })
        assertEquals(5, EqualizerPreset.KARAOKE_STUDIO_PRO.parametricFilters.size)
        assertTrue(EqualizerPreset.KARAOKE_STUDIO_PRO.parametricFilters.all { it.enabled })
        assertTrue(EqualizerPreset.KARAOKE_CLEAN.description.contains("backing-track playback"))
        assertTrue(EqualizerPreset.KARAOKE_STUDIO_PRO.description.contains("no microphone processing"))
        assertTrue(EqualizerPreset.HIP_HOP_GROOVE.isSelectable)
        assertTrue(!EqualizerPreset.HIP_HOP_STUDIO_PRO.isSelectable)
        assertEquals(PresetAvailability.AVAILABLE, EqualizerPreset.HIP_HOP_STUDIO_PRO.availability)
        assertTrue(EqualizerPreset.HIP_HOP_GROOVE.gainsDb != EqualizerPreset.HIP_HOP_STUDIO_PRO.gainsDb)
        assertTrue(EqualizerPreset.HIP_HOP_GROOVE.parametricFilters.none { it.enabled })
        assertEquals(
            TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT,
            EqualizerPreset.HIP_HOP_STUDIO_PRO.parametricFilters.size
        )
        assertTrue(EqualizerPreset.HIP_HOP_STUDIO_PRO.parametricFilters.all { it.enabled })

        EqualizerPreset.entries.forEach { preset ->
            assertEquals(TenBandEqualizerProcessor.BAND_COUNT, preset.gainsDb.size)
            assertEquals(TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT, preset.parametricFilters.size)
            assertTrue(preset.parametricFilters.all { it == it.sanitized() })
            assertTrue(preset.requiredModules.isNotEmpty())
            assertEquals(1, preset.version)
            assertTrue(
                preset.gainsDb.all {
                    it.isFinite() &&
                        it in TenBandEqualizerProcessor.MIN_GAIN_DB..TenBandEqualizerProcessor.MAX_GAIN_DB
                }
            )
        }
        assertTrue(EqualizerPreset.entries.filter { it.tier == PresetTier.FREE }.all { it.isSelectable })
        assertTrue(EqualizerPreset.entries.filter { it.tier == PresetTier.PREMIUM }.none { it.isSelectable })
        assertEquals(
            PresetAvailability.PLANNED,
            EqualizerPreset.NIGHT_LISTENING.availability
        )
        assertEquals(
            PresetAvailability.PLANNED,
            EqualizerPreset.LIVE_STAGE.availability
        )
        assertEquals(
            PresetAvailability.PLANNED,
            EqualizerPreset.CINEMA_SPATIAL.availability
        )
        assertEquals(
            PresetAvailability.PERSONAL_ONLY,
            EqualizerPreset.CUSTOM_SIGNATURE.availability
        )
    }

    @Test
    fun applyingFreeHipHopPresetLoadsItsCurveAndKeepsAutomaticHeadroomEnabled() {
        val processor = TenBandEqualizerProcessor()
        processor.applyPreset(EqualizerPreset.HIP_HOP_GROOVE)

        val settings = processor.snapshot()
        assertTrue(settings.enabled)
        assertTrue(settings.autoHeadroomEnabled)
        assertEquals(EqualizerPreset.HIP_HOP_GROOVE.gainsDb, settings.gainsDb)
        assertEquals(0f, settings.bassDb)
        assertEquals(0f, settings.trebleDb)
        assertEquals(0f, settings.vocalDb)
    }

    @Test
    fun applyingHipHopStudioProCandidatePreservesFiveBandPeqAndAutomaticHeadroom() {
        val preset = EqualizerPreset.HIP_HOP_STUDIO_PRO
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.applySettingsSnapshot(
            TenBandEqualizerProcessor.Settings(
                enabled = true,
                gainsDb = preset.gainsDb,
                autoHeadroomEnabled = true,
                parametricFilters = preset.parametricFilters
            )
        )

        val settings = processor.snapshot()
        assertEquals(preset.gainsDb, settings.gainsDb)
        assertEquals(preset.parametricFilters, settings.parametricFilters)
        assertTrue(settings.autoHeadroomEnabled)
        assertTrue("Premium combined EQ should request finite negative headroom", processor.autoHeadroomDb.isFinite())
        assertTrue("Premium combined EQ should reserve headroom for its boosts", processor.autoHeadroomDb < 0f)
    }

    @Test
    fun hipHopCurvesEmphasizeKickAndVocalPresenceWithoutExcessiveTopEnd() {
        listOf(
            EqualizerPreset.HIP_HOP_GROOVE,
            EqualizerPreset.HIP_HOP_STUDIO_PRO
        ).forEach { preset ->
            val gains = preset.gainsDb
            assertTrue(gains[0] > 0f && gains[1] > 0f && gains[2] > 0f)
            assertTrue(gains[3] < 0f && gains[4] < 0f)
            assertTrue(gains[6] > 0f && gains[7] > 0f)
            assertTrue(gains[8] <= 1f && gains[9] <= 0.5f)
        }
    }

    @Test
    fun applyingFreeRemixPulseLoadsItsCurveAndKeepsAutomaticHeadroomEnabled() {
        val processor = TenBandEqualizerProcessor()
        processor.applyPreset(EqualizerPreset.REMIX_PULSE)

        val settings = processor.snapshot()
        assertTrue(settings.enabled)
        assertTrue(settings.autoHeadroomEnabled)
        assertEquals(EqualizerPreset.REMIX_PULSE.gainsDb, settings.gainsDb)
        assertTrue(settings.parametricFilters.none { it.enabled })
    }

    @Test
    fun applyingRemixPulseProCandidatePreservesFiveBandPeqAndAutomaticHeadroom() {
        val preset = EqualizerPreset.REMIX_PULSE_PRO
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.applySettingsSnapshot(
            TenBandEqualizerProcessor.Settings(
                enabled = true,
                gainsDb = preset.gainsDb,
                autoHeadroomEnabled = true,
                parametricFilters = preset.parametricFilters
            )
        )

        val settings = processor.snapshot()
        assertEquals(preset.gainsDb, settings.gainsDb)
        assertEquals(preset.parametricFilters, settings.parametricFilters)
        assertTrue(settings.autoHeadroomEnabled)
        assertTrue("Remix Premium response must have finite headroom", processor.autoHeadroomDb.isFinite())
        assertTrue("Remix Premium boosts must reserve headroom", processor.autoHeadroomDb < 0f)
    }

    @Test
    fun remixCurvesBalanceKickWeightLowMidControlAndClearLeadsWithoutSharpTreble() {
        listOf(
            EqualizerPreset.REMIX_PULSE,
            EqualizerPreset.REMIX_PULSE_PRO
        ).forEach { preset ->
            val gains = preset.gainsDb
            assertTrue(gains[0] > 0f && gains[1] >= 2.5f && gains[2] > 0f)
            assertTrue(gains[3] < 0f && gains[4] < 0f)
            assertTrue(gains[6] >= 1f && gains[7] >= 1f)
            assertTrue(gains[8] <= 1f && gains[9] <= 0.5f)
        }
    }

    @Test
    fun applyingFreeKaraokePresetLoadsItsCurveAndKeepsAutomaticHeadroomEnabled() {
        val processor = TenBandEqualizerProcessor()
        processor.applyPreset(EqualizerPreset.KARAOKE_CLEAN)

        val settings = processor.snapshot()
        assertTrue(settings.enabled)
        assertTrue(settings.autoHeadroomEnabled)
        assertEquals(EqualizerPreset.KARAOKE_CLEAN.gainsDb, settings.gainsDb)
        assertTrue(settings.parametricFilters.none { it.enabled })
    }

    @Test
    fun applyingKaraokeStudioProCandidatePreservesFiveBandPeqAndAutomaticHeadroom() {
        val preset = EqualizerPreset.KARAOKE_STUDIO_PRO
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.applySettingsSnapshot(
            TenBandEqualizerProcessor.Settings(
                enabled = true,
                gainsDb = preset.gainsDb,
                autoHeadroomEnabled = true,
                parametricFilters = preset.parametricFilters
            )
        )

        val settings = processor.snapshot()
        assertEquals(preset.gainsDb, settings.gainsDb)
        assertEquals(preset.parametricFilters, settings.parametricFilters)
        assertTrue(settings.autoHeadroomEnabled)
        assertTrue("Karaoke Premium response must have finite headroom", processor.autoHeadroomDb.isFinite())
        assertTrue("Karaoke Premium boosts must reserve headroom", processor.autoHeadroomDb < 0f)
    }

    @Test
    fun karaokeCurvesPrioritizePresenceWithoutLargeBassOrTrebleBoosts() {
        listOf(
            EqualizerPreset.KARAOKE_CLEAN,
            EqualizerPreset.KARAOKE_STUDIO_PRO
        ).forEach { preset ->
            val gains = preset.gainsDb
            assertTrue(gains[0] <= 0f && gains[1] <= 0f)
            assertTrue(gains[3] < 0f && gains[4] < 0f)
            assertTrue(gains[6] > 0f && gains[7] > 0f)
            assertTrue(gains[8] <= 0.5f && gains[9] <= 0f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun premiumPreviewCannotBeAppliedWithoutEntitlementImplementation() {
        TenBandEqualizerProcessor().applyPreset(EqualizerPreset.STUDIO_REFERENCE)
    }

    @Test
    fun applyingBuiltInPresetEnablesEqualizerAndLoadsItsCurve() {
        val processor = TenBandEqualizerProcessor()
        val preset = EqualizerPreset.DEEP_BASS
        processor.applyPreset(preset)

        val settings = processor.snapshot()
        assertTrue(settings.enabled)
        assertEquals(preset.gainsDb, settings.gainsDb)
        assertEquals(0f, settings.bassDb)
        assertEquals(0f, settings.trebleDb)
        assertEquals(0f, settings.vocalDb)
    }


    @Test
    fun flatCurveDoesNotApplyAutomaticHeadroomAttenuation() {
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        val input = ByteBuffer.allocateDirect(2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .putShort(2_000)
            .putShort(2_000)
        input.flip()
        processor.queueInput(input)
        processor.getOutput()
        assertEquals(0f, processor.autoHeadroomDb, 0.05f)
        assertEquals(0f, processor.effectivePreampDb, 0.05f)
    }

    @Test
    fun automaticHeadroomIsPublishedWhenFilterSettingsChange() {
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))

        processor.setBandGainDb(2, 8f)
        processor.setBandGainDb(3, 6f)
        processor.setBassDb(4f)

        val expectedHeadroom = processor.snapshot().calculatedAutoHeadroomDb
        assertTrue("Headroom should be ready before the next PCM buffer", expectedHeadroom < -1f)
        assertEquals(expectedHeadroom, processor.autoHeadroomDb, 0.0001f)

        processor.setPreampDb(-6f)
        assertEquals(
            "Manual preamp changes must preserve the filter-response estimate",
            expectedHeadroom,
            processor.autoHeadroomDb,
            0.0001f
        )
    }

    @Test
    fun automaticHeadroomReducesPreampForCombinedFilterBoosts() {
        val processor = TenBandEqualizerProcessor()
        processor.setBandGainDb(2, 8f)
        processor.setBandGainDb(3, 6f)
        processor.setBassDb(4f)
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        val input = ByteBuffer.allocateDirect(2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .putShort(1_000)
            .putShort(1_000)
        input.flip()
        processor.queueInput(input)
        processor.getOutput()
        assertTrue("Expected positive filter response to create negative headroom", processor.autoHeadroomDb < -1f)
        assertTrue(processor.effectivePreampDb < -1f)
    }

    @Test
    fun samplePeakLimiterAppliesSharedGainToQuieterStereoChannel() {
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.setPreampDb(TenBandEqualizerProcessor.MAX_PREAMP_DB)
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val frames = 4_800
        val input = ByteBuffer.allocateDirect(frames * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(frames) { index ->
            val quiet = (3_000.0 * sin(2.0 * PI * 125.0 * index / 48_000)).toInt()
            input.putShort(quiet.toShort())
            input.putShort((quiet * 10).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        var largestQuietChannelSample = 0
        var correspondingLoudChannelSample = 0
        while (output.remaining() >= 2 * Short.SIZE_BYTES) {
            val quiet = output.short.toInt()
            val loud = output.short.toInt()
            if (kotlin.math.abs(quiet) > largestQuietChannelSample) {
                largestQuietChannelSample = kotlin.math.abs(quiet)
                correspondingLoudChannelSample = kotlin.math.abs(loud)
            }
        }

        assertTrue("The linked limiter must engage on the louder channel", processor.limiterGainReductionDb < -10f)
        assertTrue("The quiet channel must retain measurable output", largestQuietChannelSample > 0)
        val channelRatio = largestQuietChannelSample.toFloat() / correspondingLoudChannelSample
        assertTrue(
            "The quieter channel must receive the same gain envelope; observed ratio=$channelRatio",
            channelRatio in 0.085f..0.115f
        )
    }

    @Test
    fun samplePeakLimiterReleaseRecoversWithConfiguredEightyMillisecondTimeConstant() {
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.setPreampDb(TenBandEqualizerProcessor.MAX_PREAMP_DB)
        processor.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT))
        processor.flush()

        processConstantPcm(processor, 30_000, 4_800)
        val initialGainReductionDb = processor.limiterGainReductionDb
        assertTrue(
            "The high-level block must engage the limiter before release is measured",
            initialGainReductionDb < -10f
        )

        val recoveryStepsDb = List(4) {
            processConstantPcm(processor, 1_000, 960) // 20 ms per step at 48 kHz.
            processor.limiterGainReductionDb
        }

        assertTrue(
            "Limiter gain reduction must recover monotonically during a below-ceiling signal: " +
                recoveryStepsDb,
            recoveryStepsDb.zipWithNext().all { (previous, next) -> next > previous }
        )
        assertTrue(
            "An 80 ms release should retain measurable attenuation after the first 20 ms",
            recoveryStepsDb.first() < -5f
        )
        assertTrue(
            "After one 80 ms time constant, release should be progressing but not fully open: " +
                recoveryStepsDb.last(),
            recoveryStepsDb.last() in -4.5f..-2f
        )

        processConstantPcm(processor, 1_000, 24_000) // Five additional release time constants.
        assertTrue(
            "The limiter should return close to unity after sustained below-ceiling audio",
            processor.limiterGainReductionDb > -0.2f
        )
    }

    @Test
    fun samplePeakLimiterKeepsLinkedStereoOutputWithinCeiling() {
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.setBandGainDb(2, 12f)
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        val frames = 4_800
        val input = ByteBuffer.allocateDirect(frames * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(frames) { index ->
            val sample = (29_000.0 * sin(2.0 * PI * 125.0 * index / 48_000)).toInt().toShort()
            input.putShort(sample)
            input.putShort((sample / 2).toShort())
        }
        input.flip()
        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        var peak = 0
        while (output.remaining() >= Short.SIZE_BYTES) {
            peak = maxOf(peak, kotlin.math.abs(output.short.toInt()))
        }
        val ceilingSamples = (TenBandEqualizerProcessor.PEAK_LIMITER_CEILING * Short.MAX_VALUE).toInt()
        assertTrue("Peak output must respect limiter ceiling", peak <= ceilingSamples + 1)
        assertTrue("Limiter should report gain reduction", processor.limiterGainReductionDb < 0f)
    }

    @Test
    fun preampAndHeadroomSettingsAreClampedAndAppliedFromDeviceProfiles() {
        val processor = TenBandEqualizerProcessor()
        processor.setPreampDb(30f)
        processor.setAutoHeadroomEnabled(false)
        assertEquals(TenBandEqualizerProcessor.MAX_PREAMP_DB, processor.snapshot().preampDb)
        assertEquals(false, processor.snapshot().autoHeadroomEnabled)
        val profile = DeviceAudioProfile(
            id = "preamp-profile",
            name = "Preamp profile",
            description = "Test",
            reason = "Test",
            equalizerGainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) { 0f },
            bassDb = 0f,
            trebleDb = 0f,
            vocalDb = 0f,
            preampDb = -5f,
            autoHeadroomEnabled = false
        )
        processor.applyDeviceProfile(profile)
        assertEquals(-5f, processor.snapshot().preampDb)
        assertEquals(false, processor.snapshot().autoHeadroomEnabled)
    }



    @Test
    fun parametricPeakFilterChangesLivePcmAtItsCenterFrequency() {
        val sampleRate = 48_000
        val frequency = 1_000.0
        val frames = 9_600
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.setParametricFilter(
            0, ParametricEqBand(true, ParametricFilterType.PEAK, frequency.toFloat(), 1f, 6f)
        )
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT))
        processor.flush()
        val input = ShortArray(frames) { index ->
            (2_000.0 * sin(2.0 * PI * frequency * index / sampleRate)).toInt().toShort()
        }
        val output = processPcm16(processor, input)
        assertTrue(
            "PEAK band should boost its configured center frequency",
            rms(output, 1_000, frames) > rms(input, 1_000, frames) * 1.7
        )
    }

    @Test
    fun parametricLowAndHighShelvesChangeTheirIntendedFrequencyRegions() {
        assertParametricGain(
            ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 120f, 0.7f, 6f),
            45.0
        )
        assertParametricGain(
            ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 8_000f, 0.7f, 6f),
            11_000.0
        )
    }

    private fun assertParametricGain(filter: ParametricEqBand, toneFrequencyHz: Double) {
        val sampleRate = 48_000
        val frames = 9_600
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.setParametricFilter(0, filter)
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT))
        processor.flush()
        val input = ShortArray(frames) { index ->
            (1_500.0 * sin(2.0 * PI * toneFrequencyHz * index / sampleRate)).toInt().toShort()
        }
        val output = processPcm16(processor, input)
        assertTrue(
            "Expected ${filter.type} to boost its intended frequency region",
            rms(output, 1_000, frames) > rms(input, 1_000, frames) * 1.4
        )
    }

    @Test
    fun automaticHeadroomIncludesParametricFilterBoosts() {
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.setParametricFilter(
            0, ParametricEqBand(true, ParametricFilterType.PEAK, 1_000f, 1f, 8f)
        )
        assertTrue(
            "PEQ boosts must be included in combined filter headroom",
            processor.snapshot().calculatedAutoHeadroomDb < -5f
        )
    }

    @Test
    fun parametricFilterParameterChangesAreSmoothedInLivePcm() {
        val sampleRate = 48_000
        val frequency = 1_000.0
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT))
        processor.flush()
        val warm = ShortArray(2_400) { index ->
            (2_000.0 * sin(2.0 * PI * frequency * index / sampleRate)).toInt().toShort()
        }
        processPcm16(processor, warm)
        processor.setParametricFilter(
            0, ParametricEqBand(true, ParametricFilterType.PEAK, frequency.toFloat(), 1f, 12f)
        )
        val transition = ShortArray(4_800) { index ->
            (2_000.0 * sin(2.0 * PI * frequency * (2_400 + index) / sampleRate)).toInt().toShort()
        }
        val output = processPcm16(processor, transition)
        assertTrue(
            "PEQ must not jump immediately to full gain",
            rms(output, 0, 48) < rms(transition, 0, 48) * 1.5
        )
        assertTrue(
            "PEQ should approach its target after the smoothing window",
            rms(output, 3_840, 4_800) > rms(transition, 3_840, 4_800) * 2.5
        )
    }

    @Test
    fun parametricFilterParametersAreClampedBeforePublishing() {
        val processor = TenBandEqualizerProcessor()
        processor.setParametricFilter(
            0, ParametricEqBand(true, ParametricFilterType.PEAK, Float.NaN, 50f, Float.POSITIVE_INFINITY)
        )
        val filter = processor.snapshot().parametricFilters[0]
        assertEquals(ParametricEqBand.DEFAULT_FREQUENCY_HZ, filter.frequencyHz)
        assertEquals(ParametricEqBand.MAX_PEAK_Q, filter.q)
        assertEquals(0f, filter.gainDb)
    }

    @Test
    fun parametricSettingsAreLoadedFromDeviceProfiles() {
        val filters = ParametricEqDefaults.create().toMutableList()
        filters[1] = ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 7_500f, 0.8f, 4f)
        val profile = DeviceAudioProfile(
            id = "peq-profile",
            name = "PEQ profile",
            description = "Test",
            reason = "Test",
            equalizerGainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) { 0f },
            bassDb = 0f,
            trebleDb = 0f,
            vocalDb = 0f,
            parametricFilters = filters
        )
        val processor = TenBandEqualizerProcessor()
        processor.applyDeviceProfile(profile)
        assertEquals(filters, processor.snapshot().parametricFilters)
    }


    @Test
    fun switchingToDisabledZeroGainFilterClearsPreviousTopology() {
        val sampleRate = 48_000
        val frequency = 1_000.0
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.setParametricFilter(
            0, ParametricEqBand(true, ParametricFilterType.PEAK, frequency.toFloat(), 1f, 6f)
        )
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT))
        processor.flush()

        val firstInput = ShortArray(4_800) { index ->
            (2_000.0 * sin(2.0 * PI * frequency * index / sampleRate)).toInt().toShort()
        }
        val boosted = processPcm16(processor, firstInput)
        assertTrue(rms(boosted, 1_000, 4_800) > rms(firstInput, 1_000, 4_800) * 1.6)

        processor.setParametricFilter(
            0, ParametricEqBand(
                enabled = false,
                type = ParametricFilterType.HIGH_SHELF,
                frequencyHz = 8_000f,
                q = 1f,
                gainDb = 0f
            )
        )
        val secondInput = ShortArray(9_600) { index ->
            (2_000.0 * sin(2.0 * PI * frequency * (4_800 + index) / sampleRate)).toInt().toShort()
        }
        val bypassed = processPcm16(processor, secondInput)
        assertTrue(
            "A zero-gain topology switch must not retain the previous PEAK coefficients",
            rms(bypassed, 4_800, 9_600) < rms(secondInput, 4_800, 9_600) * 1.1
        )
    }



    @Test
    fun parametricBiquadsRemainStableAcrossSampleRatesAndExtremeControls() {
        val sampleRates = listOf(32_000, 44_100, 48_000, 96_000, 192_000)
        sampleRates.forEach { sampleRate ->
            val frequency = minOf(18_000f, sampleRate * 0.4f)
            ParametricFilterType.entries.forEach { type ->
                val qValues = if (type == ParametricFilterType.PEAK) {
                    listOf(ParametricEqBand.MIN_Q, ParametricEqBand.MAX_PEAK_Q)
                } else {
                    listOf(ParametricEqBand.MIN_SHELF_SLOPE, ParametricEqBand.MAX_SHELF_SLOPE)
                }
                listOf(-12f, 12f).forEach { gain ->
                    qValues.forEach { q ->
                        val coefficients = when (type) {
                            ParametricFilterType.PEAK ->
                                EqualizerMath.peaking(sampleRate, frequency, gain, q)
                            ParametricFilterType.LOW_SHELF ->
                                EqualizerMath.lowShelf(sampleRate, frequency, gain, q)
                            ParametricFilterType.HIGH_SHELF ->
                                EqualizerMath.highShelf(sampleRate, frequency, gain, q)
                        }
                        assertTrue(
                            "${type.name} coefficients must remain finite at ${sampleRate} Hz, gain ${gain} dB and Q/S ${q}",
                            coefficients.b0.isFinite() &&
                                coefficients.b1.isFinite() &&
                                coefficients.b2.isFinite() &&
                                coefficients.a1.isFinite() &&
                                coefficients.a2.isFinite()
                        )
                        assertTrue(
                            "${type.name} denominator must remain in the Schur stability region at ${sampleRate} Hz",
                            coefficients.a2 > -1f &&
                                coefficients.a2 < 1f &&
                                1f + coefficients.a1 + coefficients.a2 > 0f &&
                                1f - coefficients.a1 + coefficients.a2 > 0f
                        )
                    }
                }
            }
        }
    }

    @Test
    fun parametricCutsReduceTheirConfiguredFrequencyRegions() {
        assertParametricCut(
            ParametricEqBand(true, ParametricFilterType.PEAK, 1_000f, 1f, -6f),
            1_000.0
        )
        assertParametricCut(
            ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 120f, 0.7f, -6f),
            45.0
        )
        assertParametricCut(
            ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 8_000f, 0.7f, -6f),
            11_000.0
        )
    }

    @Test
    fun osUltraSceneMetadataIsLimitedToAvailablePremiumStereoCandidates() {
        val expectedSceneNames = setOf(
            "HIP_HOP_STUDIO_PRO",
            "KARAOKE_STUDIO_PRO",
            "REMIX_PULSE_PRO",
            "ELECTRONIC_IMPACT",
            "CINEMATIC_DIALOGUE",
            "ORCHESTRAL_DEPTH",
            "ACOUSTIC_DETAIL_PRO",
            "VOCAL_PRESENCE_PRO",
            "GAMING_CLARITY"
        )
        val scenes = EqualizerPreset.entries.filter { it.osUltraIntensityPercent != null }
        assertEquals(expectedSceneNames, scenes.map { it.name }.toSet())
        assertEquals(9, scenes.size)
        scenes.forEach { preset ->
            val intensity = preset.osUltraIntensityPercent
            assertEquals(PresetTier.PREMIUM, preset.tier)
            assertEquals(PresetAvailability.AVAILABLE, preset.availability)
            assertTrue(intensity != null && intensity.isFinite() && intensity in 0f..35f)
            assertTrue("OS ULTRA v1 module missing for ${preset.name}",
                "os-ultra-v1-stereo" in preset.requiredModules)
        }
        assertEquals(null, EqualizerPreset.LIVE_STAGE.osUltraIntensityPercent)
        assertEquals(null, EqualizerPreset.CINEMA_SPATIAL.osUltraIntensityPercent)
    }

    @Test
    fun verifiedPremiumEntitlementAppliesAvailableMemberPresetImmediately() {
        val processor = TenBandEqualizerProcessor()

        processor.applyPreset(
            EqualizerPreset.REMIX_PULSE_PRO,
            hasOsUltraAccess = true
        )

        assertEquals(EqualizerPreset.REMIX_PULSE_PRO.gainsDb, processor.snapshot().gainsDb)
        assertTrue(processor.snapshot().enabled)
        assertEquals(
            EqualizerPreset.REMIX_PULSE_PRO.parametricFilters,
            processor.snapshot().parametricFilters
        )
    }

    @Test
    fun premiumPresetWithoutVerifiedEntitlementIsRejected() {
        val processor = TenBandEqualizerProcessor()
        var rejected = false
        try {
            processor.applyPreset(EqualizerPreset.REMIX_PULSE_PRO)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("Premium preset must require verified entitlement", rejected)
    }

    private fun assertParametricCut(filter: ParametricEqBand, toneFrequencyHz: Double) {
        val sampleRate = 48_000
        val frames = 9_600
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.setParametricFilter(0, filter)
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT))
        processor.flush()
        val input = ShortArray(frames) { index ->
            (2_500.0 * sin(2.0 * PI * toneFrequencyHz * index / sampleRate)).toInt().toShort()
        }
        val output = processPcm16(processor, input)
        assertTrue(
            "Expected ${filter.type} cut to reduce energy in the configured frequency region",
            rms(output, 1_000, frames) < rms(input, 1_000, frames) * 0.8
        )
    }

    @Test
    fun stereoParametricProcessingDoesNotLeakFilterStateBetweenChannels() {
        val sampleRate = 48_000
        val frames = 9_600
        val frequency = 1_000.0
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        processor.setParametricFilter(
            0, ParametricEqBand(true, ParametricFilterType.PEAK, frequency.toFloat(), 1f, 9f)
        )
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val input = ShortArray(frames * 2)
        for (frame in 0 until frames) {
            input[frame * 2] =
                (4_000.0 * sin(2.0 * PI * frequency * frame / sampleRate)).toInt().toShort()
            input[frame * 2 + 1] = 0
        }
        val inputBuffer = ByteBuffer.allocateDirect(input.size * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        input.forEach(inputBuffer::putShort)
        inputBuffer.flip()
        processor.queueInput(inputBuffer)
        val outputBuffer = processor.getOutput().order(ByteOrder.nativeOrder())
        val output = ShortArray(outputBuffer.remaining() / Short.SIZE_BYTES) { outputBuffer.short }

        assertTrue(
            "The untouched right channel must remain silent",
            (1 until output.size step 2).all { output[it] == 0.toShort() }
        )
        assertTrue(
            "The left channel must contain the enabled parametric response",
            rms(output.filterIndexed { index, _ -> index % 2 == 0 }.toShortArray(), 1_000, frames) >
                4_000.0 / kotlin.math.sqrt(2.0) * 1.5
        )
    }

    @Test
    fun combinedGraphicToneAndParametricBoostsStayInsidePcmLimiterCeiling() {
        val sampleRate = 48_000
        val frames = 96_000
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        repeat(TenBandEqualizerProcessor.BAND_COUNT) { band ->
            processor.setBandGainDb(band, TenBandEqualizerProcessor.MAX_GAIN_DB)
        }
        processor.setBassDb(TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB)
        processor.setTrebleDb(TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB)
        processor.setVocalDb(TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB)
        processor.setPreampDb(TenBandEqualizerProcessor.MAX_PREAMP_DB)

        val parametricFilters = listOf(
            ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 60f, 0.3f, 12f),
            ParametricEqBand(true, ParametricFilterType.PEAK, 125f, 10f, 12f),
            ParametricEqBand(true, ParametricFilterType.PEAK, 1_000f, 0.3f, 12f),
            ParametricEqBand(true, ParametricFilterType.PEAK, 5_000f, 10f, 12f),
            ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 15_000f, 0.3f, 12f)
        )
        parametricFilters.forEachIndexed(processor::setParametricFilter)

        val input = ShortArray(frames * 2)
        for (frame in 0 until frames) {
            val time = frame.toDouble() / sampleRate
            val sample = (
                9_000.0 * sin(2.0 * PI * 55.0 * time) +
                    7_000.0 * sin(2.0 * PI * 440.0 * time) +
                    6_000.0 * sin(2.0 * PI * 1_000.0 * time) +
                    5_000.0 * sin(2.0 * PI * 8_000.0 * time)
                ).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            input[frame * 2] = sample
            input[frame * 2 + 1] = sample
        }
        val inputBuffer = ByteBuffer.allocateDirect(input.size * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        input.forEach(inputBuffer::putShort)
        inputBuffer.flip()
        processor.queueInput(inputBuffer)
        val outputBuffer = processor.getOutput().order(ByteOrder.nativeOrder())
        val output = ShortArray(outputBuffer.remaining() / Short.SIZE_BYTES) { outputBuffer.short }
        val limiterCeiling = (TenBandEqualizerProcessor.PEAK_LIMITER_CEILING * Short.MAX_VALUE).toInt()

        assertTrue("Combined automatic headroom must remain finite", processor.autoHeadroomDb.isFinite())
        assertTrue("Effective preamp must remain finite", processor.effectivePreampDb.isFinite())
        assertTrue(
            "Combined maximum boosts must remain below the documented PCM sample-peak ceiling",
            output.all { it.toInt() in -limiterCeiling..limiterCeiling }
        )
    }

    @Test
    fun automaticHeadroomIncludesMultipleParametricBandsAlongsideGraphicAndToneFilters() {
        val processor = TenBandEqualizerProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.setBandGainDb(2, 8f)
        processor.setBassDb(6f)
        processor.setParametricFilter(
            0, ParametricEqBand(true, ParametricFilterType.PEAK, 100f, 1.5f, 8f)
        )
        processor.setParametricFilter(
            1, ParametricEqBand(true, ParametricFilterType.PEAK, 110f, 1.5f, 6f)
        )
        assertTrue(
            "Headroom must account for the overlapping response of the full filter cascade",
            processor.snapshot().calculatedAutoHeadroomDb < -12f
        )
    }
}
