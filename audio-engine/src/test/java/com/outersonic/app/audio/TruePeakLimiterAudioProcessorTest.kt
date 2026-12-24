package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class TruePeakLimiterAudioProcessorTest {

    private data class Tone(
        val frequencyHz: Double,
        val amplitude: Double,
        val phaseRadians: Double
    )

    private data class Fixture(
        val name: String,
        val mid: List<Tone>,
        val side: List<Tone>
    )

    private data class EqStressScene(
        val name: String,
        val gainsDb: List<Float>,
        val bassDb: Float,
        val vocalDb: Float,
        val trebleDb: Float,
        val autoHeadroomEnabled: Boolean,
        val parametricFilters: List<ParametricEqBand>
    )

    private data class MatchedWindowDiagnostic(
        val windowCount: Int,
        val maximumUnderReadDb: Double,
        val percentile95UnderReadDb: Double,
        val maximumLocalFourTimesPeak: Float,
        val maximumReferenceSixtyFourTimesPeak: Float
    )

    @Test
    fun streamingOutputControlsCompositeOsUltraTruePeakAcrossFiveFixtures() {
        compositeFixtures().forEach { fixture ->
            val osUltraPcm = renderOsUltra(fixture)
            val resultProcessor = configuredLimiter()
            val limited = processChunks(
                resultProcessor,
                osUltraPcm,
                intArrayOf(1, 13, 2, 127, 31, 509)
            )
            val reading = measureTruePeak(limited)
            val crossCheckSixteenTimes = measureSixteenTimesWindowedSincPeak(limited)

            assertEquals("${fixture.name}: streaming output must preserve frame count",
                osUltraPcm.size, limited.size)
            assertTrue(
                "${fixture.name}: the streaming limiter did not apply gain reduction",
                resultProcessor.maximumGainReductionDb > 0f
            )
            assertTrue(
                "${fixture.name}: output sample peak exceeded the test ceiling: ${reading.samplePeak}",
                reading.samplePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
            )
            assertTrue(
                "${fixture.name}: output true peak exceeded the streaming ceiling: ${reading.truePeak}",
                reading.truePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
            )
            assertTrue(
                "${fixture.name}: test-only 16x/32-tap estimate exceeded the nominal ceiling: " + crossCheckSixteenTimes,
                crossCheckSixteenTimes <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
            )
        }
    }

    @Test
    fun candidateTruePeakChainBoundsFullEqAndOsUltraOutputAcrossProfilesAndScenes() {
        val scenes = listOf(
            EqStressScene(
                name = "balanced-detail",
                gainsDb = listOf(1f, 2f, 1f, 0f, -1f, 0f, 1f, 2f, 2f, 1f),
                bassDb = 2.5f,
                vocalDb = 1.5f,
                trebleDb = 1.5f,
                autoHeadroomEnabled = true,
                parametricFilters = listOf(
                    ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 72f, 0.7f, 1.5f),
                    ParametricEqBand(true, ParametricFilterType.PEAK, 2_700f, 1f, 2f),
                    ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 10_000f, 0.7f, 1f)
                )
            ),
            EqStressScene(
                name = "impact-presence-manual",
                gainsDb = listOf(6f, 6f, 4f, 2f, 1f, 2f, 4f, 6f, 5f, 3f),
                bassDb = 6f,
                vocalDb = 4f,
                trebleDb = 5f,
                autoHeadroomEnabled = false,
                parametricFilters = listOf(
                    ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 90f, 0.7f, 3f),
                    ParametricEqBand(true, ParametricFilterType.PEAK, 3_100f, 1f, 3f),
                    ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 11_500f, 0.7f, 2f)
                )
            )
        )
        val fixtures = compositeFixtures().filter { fixture ->
            fixture.name == "wide high-frequency" ||
                fixture.name == "high side near headroom" ||
                fixture.name == "dense mixed"
        }
        val profiles = OsUltraOutputProfile.values().toList()
        val chunkPattern = intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
        val ceiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        var maximumPreLimiterSixteenTimes = 0f
        var maximumPostLimiterSixteenTimes = 0f
        var maximumGainReductionDb = 0f
        var scenarioCount = 0

        fixtures.forEach { fixture ->
            scenes.forEach { scene ->
                profiles.forEach { profile ->
                    val eqOsUltraPcm = renderEqualizerAndOsUltra(
                        fixture = fixture,
                        scene = scene,
                        outputProfile = profile,
                        chunkPattern = chunkPattern,
                        frameCount = 4_096
                    )
                    val preLimiterEstimate = measureSixteenTimesWindowedSincPeak(eqOsUltraPcm)
                    maximumPreLimiterSixteenTimes = maxOf(
                        maximumPreLimiterSixteenTimes,
                        preLimiterEstimate
                    )

                    val limiter = configuredLimiter()
                    val limited = processChunks(limiter, eqOsUltraPcm, chunkPattern)
                    val fourTimesReading = measureTruePeak(limited)
                    val sixteenTimesReading = measureSixteenTimesWindowedSincPeak(limited)
                    maximumPostLimiterSixteenTimes = maxOf(
                        maximumPostLimiterSixteenTimes,
                        sixteenTimesReading
                    )
                    maximumGainReductionDb = maxOf(
                        maximumGainReductionDb,
                        limiter.maximumGainReductionDb
                    )

                    assertEquals(
                        "${fixture.name}/${scene.name}/${profile.name}: EQ + OS ULTRA + candidate limiter must preserve frames",
                        eqOsUltraPcm.size,
                        limited.size
                    )
                    assertTrue(
                        "${fixture.name}/${scene.name}/${profile.name}: 4x output estimate exceeded the nominal ceiling: ${fourTimesReading.truePeak}",
                        fourTimesReading.truePeak <= ceiling + 0.0015f
                    )
                    assertTrue(
                        "${fixture.name}/${scene.name}/${profile.name}: test-only 16x/32-tap output estimate exceeded the nominal ceiling: $sixteenTimesReading",
                        sixteenTimesReading <= ceiling + 0.0015f
                    )
                    scenarioCount++
                }
            }
        }

        assertEquals("The full candidate chain must cover every planned fixture/scene/profile combination", 18, scenarioCount)
        assertTrue(
            "At least one full-chain scenario must exercise true-peak gain reduction",
            maximumGainReductionDb > 0f
        )
        System.out.println("EQ_OS_ULTRA_CHAIN_SCENARIOS=$scenarioCount")
        System.out.println("EQ_OS_ULTRA_CHAIN_PRE_LIMITER_WORST_16X=$maximumPreLimiterSixteenTimes")
        System.out.println("EQ_OS_ULTRA_CHAIN_POST_LIMITER_WORST_16X=$maximumPostLimiterSixteenTimes")
        System.out.println("EQ_OS_ULTRA_CHAIN_MAX_GAIN_REDUCTION_DB=$maximumGainReductionDb")
    }

    @Test
    fun fullEqOsUltraOutputsCompare16xAndConverged32x64TapPeakReferences() {
        val scene = EqStressScene(
            name = "impact-presence-manual",
            gainsDb = listOf(6f, 6f, 4f, 2f, 1f, 2f, 4f, 6f, 5f, 3f),
            bassDb = 6f,
            vocalDb = 4f,
            trebleDb = 5f,
            autoHeadroomEnabled = false,
            parametricFilters = listOf(
                ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 90f, 0.7f, 3f),
                ParametricEqBand(true, ParametricFilterType.PEAK, 3_100f, 1f, 3f),
                ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 11_500f, 0.7f, 2f)
            )
        )
        val fixtures = compositeFixtures().filter { fixture ->
            fixture.name == "wide high-frequency" ||
                fixture.name == "high side near headroom" ||
                fixture.name == "dense mixed"
        }
        val profiles = OsUltraOutputProfile.values().toList()
        val renderChunks = intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
        val limiterChunks = intArrayOf(1, 13, 2, 127, 31, 509)
        val nominalCeiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        val guardTarget = nominalCeiling *
            TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_GUARD_FACTOR
        var scenarioCount = 0
        var maximumPreFourTimes = 0f
        var maximumPreSixteenTimes = 0f
        var maximumPreThirtyTwoTimes = 0f
        var maximumPostFourTimes = 0f
        var maximumPostSixteenTimes = 0f
        var maximumPostThirtyTwoTimes = 0f
        var maximumPostReferenceDeltaDb = 0.0
        var postNominalPasses = 0
        var postGuardTargetPasses = 0

        fixtures.forEach { fixture ->
            profiles.forEach { profile ->
                val label = "${fixture.name}/${profile.name}"
                val source = renderEqualizerAndOsUltra(
                    fixture = fixture,
                    scene = scene,
                    outputProfile = profile,
                    chunkPattern = renderChunks,
                    frameCount = 2_048
                )
                val preFourTimes = measureTruePeak(source).truePeak
                val preSixteenTimes = measureSixteenTimesWindowedSincPeak(source)
                val preThirtyTwoTimes = measureThirtyTwoTimesSixtyFourTapPeak(source)

                val limiter = configuredLimiter()
                val limited = processChunks(limiter, source, limiterChunks)
                val postFourTimes = measureTruePeak(limited).truePeak
                val postSixteenTimes = measureSixteenTimesWindowedSincPeak(limited)
                val postThirtyTwoTimes = measureThirtyTwoTimesSixtyFourTapPeak(limited)
                val referenceDeltaDb = kotlin.math.abs(
                    20.0 * kotlin.math.log10(
                        postSixteenTimes.toDouble() / postThirtyTwoTimes.toDouble()
                    )
                )

                assertEquals(
                    "$label: candidate limiter must preserve every stereo sample",
                    source.size,
                    limited.size
                )
                assertEquals(
                    "$label: candidate limiter frame count must be complete",
                    2_048L,
                    limiter.processedFrameCount
                )
                assertTrue("$label: pre-limiter 4x reading must be finite", preFourTimes.isFinite())
                assertTrue("$label: pre-limiter 16x reading must be finite", preSixteenTimes.isFinite())
                assertTrue("$label: pre-limiter 32x reading must be finite", preThirtyTwoTimes.isFinite())
                assertTrue("$label: post-limiter 4x reading must be finite", postFourTimes.isFinite())
                assertTrue("$label: post-limiter 16x reading must be finite", postSixteenTimes.isFinite())
                assertTrue("$label: post-limiter 32x reading must be finite", postThirtyTwoTimes.isFinite())
                assertTrue("$label: 16x/32x reference delta is unexpectedly large: $referenceDeltaDb dB",
                    referenceDeltaDb <= 0.12)

                maximumPreFourTimes = maxOf(maximumPreFourTimes, preFourTimes)
                maximumPreSixteenTimes = maxOf(maximumPreSixteenTimes, preSixteenTimes)
                maximumPreThirtyTwoTimes = maxOf(maximumPreThirtyTwoTimes, preThirtyTwoTimes)
                maximumPostFourTimes = maxOf(maximumPostFourTimes, postFourTimes)
                maximumPostSixteenTimes = maxOf(maximumPostSixteenTimes, postSixteenTimes)
                maximumPostThirtyTwoTimes = maxOf(maximumPostThirtyTwoTimes, postThirtyTwoTimes)
                maximumPostReferenceDeltaDb = maxOf(maximumPostReferenceDeltaDb, referenceDeltaDb)
                if (postThirtyTwoTimes <= nominalCeiling + 0.0015f) postNominalPasses++
                if (postThirtyTwoTimes <= guardTarget + 0.0015f) postGuardTargetPasses++

                System.out.println(
                    "TRUE_PEAK_FULL_CHAIN_REFERENCE " +
                        "scenario=$label " +
                        "pre4x=$preFourTimes pre16x=$preSixteenTimes pre32x64=$preThirtyTwoTimes " +
                        "post4x=$postFourTimes post16x=$postSixteenTimes post32x64=$postThirtyTwoTimes " +
                        "post16to32DeltaDb=$referenceDeltaDb"
                )
                scenarioCount++
            }
        }

        assertEquals("Reference convergence matrix must cover 3 fixtures × 3 profiles", 9, scenarioCount)
        assertTrue(
            "All full-chain outputs must stay below the nominal ceiling in the 32x/64-tap cross-check",
            maximumPostThirtyTwoTimes <= nominalCeiling + 0.0015f
        )
        System.out.println(
            "TRUE_PEAK_FULL_CHAIN_REFERENCE_SUMMARY " +
                "scenarios=$scenarioCount " +
                "preMax4x=$maximumPreFourTimes preMax16x=$maximumPreSixteenTimes preMax32x64=$maximumPreThirtyTwoTimes " +
                "postMax4x=$maximumPostFourTimes postMax16x=$maximumPostSixteenTimes postMax32x64=$maximumPostThirtyTwoTimes " +
                "max16to32DeltaDb=$maximumPostReferenceDeltaDb " +
                "nominalPass=$postNominalPasses guardTargetPass=$postGuardTargetPasses guardTarget=$guardTarget"
        )
    }

    @Test
    fun nearNyquistLimiterDetectorWindowIsComparedWithTimeAligned64xReference() {
        val frameCount = 2_048
        val source = renderEqualizerAndOsUltra(
            fixture = nearNyquistFullChainFixture(seed = 23),
            scene = EqStressScene(
                name = "impact-presence-manual",
                gainsDb = listOf(6f, 6f, 4f, 2f, 1f, 2f, 4f, 6f, 5f, 3f),
                bassDb = 6f,
                vocalDb = 4f,
                trebleDb = 5f,
                autoHeadroomEnabled = false,
                parametricFilters = listOf(
                    ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 90f, 0.7f, 3f),
                    ParametricEqBand(true, ParametricFilterType.PEAK, 3_100f, 1f, 3f),
                    ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 11_500f, 0.7f, 2f)
                )
            ),
            outputProfile = OsUltraOutputProfile.GENERAL_STEREO,
            chunkPattern = intArrayOf(1, 7, 13, 29, 3, 64, 5, 127),
            frameCount = frameCount
        )

        // Each 4x meter output for detector frame n represents the interval
        // [n - 6, n - 5]. The limiter evaluates detector frames k + 3..k + 10
        // for pending output frame k, so the exactly aligned reference window
        // is the union of source intervals k - 3..k + 4.
        val referencePeakByInterval = measureWindowedSincPeakPerFrameInInterior(
            samples = source,
            oversamplingFactor = 64,
            tapCount = 96
        )
        val detectorMeter = OversampledTruePeakMeter(channelCount = 2)
        val detectorPeakByFrame = FloatArray(frameCount + TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES)
        repeat(frameCount) { frame ->
            detectorPeakByFrame[frame] = detectorMeter.processStereoFrame(
                source[frame * 2].toFloat() / 32_768f,
                source[frame * 2 + 1].toFloat() / 32_768f
            )
        }
        repeat(TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES) { tailFrame ->
            detectorPeakByFrame[frameCount + tailFrame] = detectorMeter.processStereoFrame(0f, 0f)
        }

        val underReadDb = ArrayList<Double>(frameCount)
        var maximumLocalFourTimes = 0f
        var maximumAlignedSixtyFourTimes = 0f
        var maximumUnderReadDb = Double.NEGATIVE_INFINITY
        val firstOutputFrame = 50
        val endOutputFrameExclusive = frameCount - 52
        for (outputFrame in firstOutputFrame until endOutputFrameExclusive) {
            var localFourTimesPeak = 0f
            for (detectorFrame in outputFrame + 3..outputFrame + 10) {
                localFourTimesPeak = maxOf(localFourTimesPeak, detectorPeakByFrame[detectorFrame])
            }

            var alignedSixtyFourTimesPeak = 0f
            for (referenceFrame in outputFrame - 3..outputFrame + 4) {
                alignedSixtyFourTimesPeak = maxOf(
                    alignedSixtyFourTimesPeak,
                    referencePeakByInterval[referenceFrame]
                )
            }

            assertTrue("The aligned 4x detector window must be finite and positive",
                localFourTimesPeak.isFinite() && localFourTimesPeak > 0f)
            assertTrue("The aligned 64x reference window must be finite and positive",
                alignedSixtyFourTimesPeak.isFinite() && alignedSixtyFourTimesPeak > 0f)
            val windowUnderReadDb = 20.0 * kotlin.math.log10(
                alignedSixtyFourTimesPeak.toDouble() / localFourTimesPeak.toDouble()
            )
            assertTrue("The matched-window comparison must be finite", windowUnderReadDb.isFinite())
            underReadDb.add(windowUnderReadDb)
            maximumLocalFourTimes = maxOf(maximumLocalFourTimes, localFourTimesPeak)
            maximumAlignedSixtyFourTimes = maxOf(maximumAlignedSixtyFourTimes, alignedSixtyFourTimesPeak)
            maximumUnderReadDb = maxOf(maximumUnderReadDb, windowUnderReadDb)
        }

        assertTrue("The matched-window diagnostic must cover safe interior frames", underReadDb.isNotEmpty())
        val sortedUnderReadDb = underReadDb.sorted()
        val percentile95Index = (kotlin.math.ceil(sortedUnderReadDb.size * 0.95).toInt() - 1)
            .coerceIn(0, sortedUnderReadDb.lastIndex)
        val percentile95UnderReadDb = sortedUnderReadDb[percentile95Index]
        System.out.println(
            "TRUE_PEAK_MATCHED_WINDOW_4X_VS_64X " +
                "seed=23 profile=GENERAL_STEREO " +
                "windows=${underReadDb.size} " +
                "maxUnderReadDb=$maximumUnderReadDb " +
                "p95UnderReadDb=$percentile95UnderReadDb " +
                "maxLocal4x=$maximumLocalFourTimes " +
                "maxReference64x=$maximumAlignedSixtyFourTimes"
        )
    }

    @Test
    fun matchedWindowDetectorUnderReadIsCharacterizedAcrossAdditionalSeedsAndTransientBursts() {
        val scene = EqStressScene(
            name = "impact-presence-manual",
            gainsDb = listOf(6f, 6f, 4f, 2f, 1f, 2f, 4f, 6f, 5f, 3f),
            bassDb = 6f,
            vocalDb = 4f,
            trebleDb = 5f,
            autoHeadroomEnabled = false,
            parametricFilters = listOf(
                ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 90f, 0.7f, 3f),
                ParametricEqBand(true, ParametricFilterType.PEAK, 3_100f, 1f, 3f),
                ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 11_500f, 0.7f, 2f)
            )
        )
        val renderChunks = intArrayOf(127, 509, 31, 257)
        val cases = ArrayList<Pair<String, ShortArray>>()

        // Expand near-Nyquist coverage to another seed and every OS ULTRA profile.
        listOf(OsUltraOutputProfile.GENERAL_STEREO,
            OsUltraOutputProfile.HEADPHONES_TWS,
            OsUltraOutputProfile.STEREO_SPEAKERS
        ).forEach { profile ->
            val source = renderEqualizerAndOsUltra(
                fixture = nearNyquistFullChainFixture(seed = 31),
                scene = scene,
                outputProfile = profile,
                chunkPattern = intArrayOf(1, 7, 13, 29, 3, 64, 5, 127),
                frameCount = 2_048
            )
            cases += "near-Nyquist seed 31 / ${profile.name}" to source
        }

        // Render each full programme-like signal through EQ + OS ULTRA before
        // extracting local burst windows. This preserves filter history leading
        // into each burst while keeping the high-resolution reference cost bounded.
        val programmeFrameCount = 16_384
        val burstCenters = intArrayOf(2_048, 6_144, 10_240, 14_336)
        val burstContextFrames = 256
        intArrayOf(3, 11).forEach { seed ->
            val programme = programmeLikeStressFixture(programmeFrameCount, seed)
            val preEqPeak = programme.maxOf {
                kotlin.math.abs(it.toInt()).toFloat() / 32_768f
            }
            assertTrue(
                "Programme-like seed $seed must include near-full-scale input: $preEqPeak",
                preEqPeak >= 0.97f
            )
            val rendered = renderEqualizerAndOsUltraPcm(
                samples = programme,
                scene = scene,
                outputProfile = OsUltraOutputProfile.GENERAL_STEREO,
                chunkPattern = renderChunks
            )
            burstCenters.forEachIndexed { burstIndex, center ->
                val startFrame = center - burstContextFrames
                val endFrame = center + burstContextFrames
                val startSample = startFrame * TruePeakLimiterAudioProcessor.CHANNEL_COUNT
                val endSample = endFrame * TruePeakLimiterAudioProcessor.CHANNEL_COUNT
                cases += "programme transient seed $seed / burst ${burstIndex + 1}" to
                    rendered.copyOfRange(startSample, endSample)
            }
        }

        var maximumUnderReadDb = Double.NEGATIVE_INFINITY
        var maximumPercentile95UnderReadDb = Double.NEGATIVE_INFINITY
        var maximumLocalFourTimesPeak = 0f
        var maximumReferenceSixtyFourTimesPeak = 0f
        var totalWindows = 0

        cases.forEach { (label, samples) ->
            val measured = measureMatchedWindowDetectorUnderRead(samples)
            assertTrue("$label must produce safe interior windows", measured.windowCount > 0)
            assertTrue("$label maximum under-read must be finite", measured.maximumUnderReadDb.isFinite())
            assertTrue("$label p95 under-read must be finite", measured.percentile95UnderReadDb.isFinite())
            maximumUnderReadDb = maxOf(maximumUnderReadDb, measured.maximumUnderReadDb)
            maximumPercentile95UnderReadDb =
                maxOf(maximumPercentile95UnderReadDb, measured.percentile95UnderReadDb)
            maximumLocalFourTimesPeak = maxOf(
                maximumLocalFourTimesPeak,
                measured.maximumLocalFourTimesPeak
            )
            maximumReferenceSixtyFourTimesPeak = maxOf(
                maximumReferenceSixtyFourTimesPeak,
                measured.maximumReferenceSixtyFourTimesPeak
            )
            totalWindows += measured.windowCount
            System.out.println(
                "TRUE_PEAK_MATCHED_WINDOW_CORPUS " +
                    "case=$label " +
                    "windows=${measured.windowCount} " +
                    "maxUnderReadDb=${measured.maximumUnderReadDb} " +
                    "p95UnderReadDb=${measured.percentile95UnderReadDb} " +
                    "maxLocal4x=${measured.maximumLocalFourTimesPeak} " +
                    "maxReference64x=${measured.maximumReferenceSixtyFourTimesPeak}"
            )
        }

        assertEquals("Corpus must cover 3 near-Nyquist profiles and 8 transient bursts", 11, cases.size)
        assertTrue("Expanded corpus must contain at least 8,000 matched windows", totalWindows >= 8_000)
        System.out.println(
            "TRUE_PEAK_MATCHED_WINDOW_CORPUS_SUMMARY " +
                "cases=${cases.size} windows=$totalWindows " +
                "maxUnderReadDb=$maximumUnderReadDb " +
                "maxCaseP95UnderReadDb=$maximumPercentile95UnderReadDb " +
                "maxLocal4x=$maximumLocalFourTimesPeak " +
                "maxReference64x=$maximumReferenceSixtyFourTimesPeak"
        )
    }

    @Test
    fun matchedWindowHighResolutionReferencesAreComparedOnIdenticalDetectorIntervals() {
        val scene = EqStressScene(
            name = "impact-presence-manual",
            gainsDb = listOf(6f, 6f, 4f, 2f, 1f, 2f, 4f, 6f, 5f, 3f),
            bassDb = 6f,
            vocalDb = 4f,
            trebleDb = 5f,
            autoHeadroomEnabled = false,
            parametricFilters = listOf(
                ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 90f, 0.7f, 3f),
                ParametricEqBand(true, ParametricFilterType.PEAK, 3_100f, 1f, 3f),
                ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 11_500f, 0.7f, 2f)
            )
        )
        val sourceChunkPattern = intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
        val cases = ArrayList<Pair<String, ShortArray>>()

        cases += "near-Nyquist seed 23 / General Stereo" to renderEqualizerAndOsUltra(
            fixture = nearNyquistFullChainFixture(seed = 23),
            scene = scene,
            outputProfile = OsUltraOutputProfile.GENERAL_STEREO,
            chunkPattern = sourceChunkPattern,
            frameCount = 2_048
        )
        cases += "near-Nyquist seed 31 / Stereo Speakers" to renderEqualizerAndOsUltra(
            fixture = nearNyquistFullChainFixture(seed = 31),
            scene = scene,
            outputProfile = OsUltraOutputProfile.STEREO_SPEAKERS,
            chunkPattern = sourceChunkPattern,
            frameCount = 2_048
        )

        cases += "near-Nyquist seed 17 / Headphones TWS" to renderEqualizerAndOsUltra(
            fixture = nearNyquistFullChainFixture(seed = 17),
            scene = scene,
            outputProfile = OsUltraOutputProfile.HEADPHONES_TWS,
            chunkPattern = sourceChunkPattern,
            frameCount = 2_048
        )
        cases += "near-Nyquist seed 41 / Stereo Speakers" to renderEqualizerAndOsUltra(
            fixture = nearNyquistFullChainFixture(seed = 41),
            scene = scene,
            outputProfile = OsUltraOutputProfile.STEREO_SPEAKERS,
            chunkPattern = sourceChunkPattern,
            frameCount = 2_048
        )

        // Render the full programme first so the EQ and spatial filters retain
        // their history, then inspect the complete local context of burst 3.
        val programme = programmeLikeStressFixture(frameCount = 16_384, seed = 3)
        val renderedProgramme = renderEqualizerAndOsUltraPcm(
            samples = programme,
            scene = scene,
            outputProfile = OsUltraOutputProfile.GENERAL_STEREO,
            chunkPattern = intArrayOf(127, 509, 31, 257)
        )
        val burstCenter = 10_240
        val contextFrames = 256
        cases += "programme transient seed 3 / burst 3" to renderedProgramme.copyOfRange(
            (burstCenter - contextFrames) * 2,
            (burstCenter + contextFrames) * 2
        )

        assertEquals(5, cases.size)
        cases.forEach { (label, samples) ->
            measureMatchedWindowReferenceConvergence(label, samples)
        }
    }

    /**
     * Cross-checks selected high-under-read windows using 64x, 128x, and 256x
     * local windowed-sinc estimates on exactly the same sample intervals.
     * High-resolution work is limited to eight selected output windows per fixture.
     */
    private fun measureMatchedWindowReferenceConvergence(
        label: String,
        samples: ShortArray
    ) {
        require(samples.size % TruePeakLimiterAudioProcessor.CHANNEL_COUNT == 0) {
            "Matched-window input must contain complete stereo frames."
        }
        val frameCount = samples.size / TruePeakLimiterAudioProcessor.CHANNEL_COUNT
        val reference64ByInterval = measureWindowedSincPeakPerFrameInInterior(
            samples = samples,
            oversamplingFactor = 64,
            tapCount = 96
        )
        val detectorPeakByFrame = FloatArray(
            frameCount + TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES
        )
        val detectorMeter = OversampledTruePeakMeter(channelCount = 2)
        repeat(frameCount) { frame ->
            detectorPeakByFrame[frame] = detectorMeter.processStereoFrame(
                samples[frame * 2].toFloat() / 32_768f,
                samples[frame * 2 + 1].toFloat() / 32_768f
            )
        }
        repeat(TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES) { tailFrame ->
            detectorPeakByFrame[frameCount + tailFrame] = detectorMeter.processStereoFrame(0f, 0f)
        }

        // The widest 256x/384-tap reference requires 191 complete samples of
        // context on both sides. Restrict all candidate windows to that interior.
        val referenceTapCount = 384
        val firstOutputFrame = referenceTapCount / 2 - 1 + 3
        val endOutputFrameExclusive = frameCount - referenceTapCount / 2 - 4
        require(firstOutputFrame < endOutputFrameExclusive) {
            "$label is too short for 256x/384-tap matched-window comparison."
        }

        data class CandidateWindow(
            val outputFrame: Int,
            val localFourTimesPeak: Float,
            val referenceSixtyFourTimesPeak: Float,
            val underReadSixtyFourDb: Double
        )

        val allCandidates = (firstOutputFrame until endOutputFrameExclusive).map { outputFrame ->
            var localFourTimesPeak = 0f
            for (detectorFrame in outputFrame + 3..outputFrame + 10) {
                localFourTimesPeak = maxOf(localFourTimesPeak, detectorPeakByFrame[detectorFrame])
            }
            var referenceSixtyFourTimesPeak = 0f
            for (referenceFrame in outputFrame - 3..outputFrame + 4) {
                referenceSixtyFourTimesPeak = maxOf(
                    referenceSixtyFourTimesPeak,
                    reference64ByInterval[referenceFrame]
                )
            }
            require(localFourTimesPeak.isFinite() && localFourTimesPeak > 0f) {
                "$label 4x detector window must be finite and positive."
            }
            require(referenceSixtyFourTimesPeak.isFinite() && referenceSixtyFourTimesPeak > 0f) {
                "$label 64x reference window must be finite and positive."
            }
            CandidateWindow(
                outputFrame = outputFrame,
                localFourTimesPeak = localFourTimesPeak,
                referenceSixtyFourTimesPeak = referenceSixtyFourTimesPeak,
                underReadSixtyFourDb = 20.0 * kotlin.math.log10(
                    referenceSixtyFourTimesPeak.toDouble() / localFourTimesPeak.toDouble()
                )
            )
        }

        val gapSelectedCandidates = allCandidates
            .sortedByDescending { it.underReadSixtyFourDb }
            .take(8)
        assertEquals("$label gap selection must contain eight windows", 8, gapSelectedCandidates.size)

        // Independent selection: choose the center frame of each of eight equal
        // temporal strata. No signal peak, detector reading, or interpolation
        // candidate value participates in this selection.
        val stratifiedCandidates = (0 until 8).map { stratum ->
            val candidateIndex = (
                ((2L * stratum + 1L) * allCandidates.size) / 16L
            ).toInt().coerceIn(allCandidates.indices)
            allCandidates[candidateIndex]
        }.distinctBy { it.outputFrame }
        assertEquals("$label stratified selection must contain eight unique windows", 8, stratifiedCandidates.size)

        val selectionSets = listOf(
            "64x96-gap-selected" to gapSelectedCandidates,
            "fixed-frame-stratified" to stratifiedCandidates
        )
        selectionSets.forEach { (selectionMode, candidates) ->
            val selectedIntervals = candidates
                .flatMap { (it.outputFrame - 3..it.outputFrame + 4).toList() }
                .toSet()
            // The 8x, 16x, 32x, and 64x candidates below all use 32 taps, so
            // their pairwise deltas isolate phase-grid density at fixed filter length.
            // All candidates use these exact selected detector intervals.
            val reference8ByInterval = measureWindowedSincPeakForIntervalsInInterior(
                samples = samples,
                intervalFrames = selectedIntervals,
                oversamplingFactor = 8,
                tapCount = 32
            )
            val reference16ByInterval = measureWindowedSincPeakForIntervalsInInterior(
                samples = samples,
                intervalFrames = selectedIntervals,
                oversamplingFactor = 16,
                tapCount = 32
            )
            val reference32Tap32ByInterval = measureWindowedSincPeakForIntervalsInInterior(
                samples = samples,
                intervalFrames = selectedIntervals,
                oversamplingFactor = 32,
                tapCount = 32
            )
            val reference64Tap32ByInterval = measureWindowedSincPeakForIntervalsInInterior(
                samples = samples,
                intervalFrames = selectedIntervals,
                oversamplingFactor = 64,
                tapCount = 32
            )
            val reference128ByInterval = measureWindowedSincPeakForIntervalsInInterior(
                samples = samples,
                intervalFrames = selectedIntervals,
                oversamplingFactor = 128,
                tapCount = 192
            )
            val reference256ByInterval = measureWindowedSincPeakForIntervalsInInterior(
                samples = samples,
                intervalFrames = selectedIntervals,
                oversamplingFactor = 256,
                tapCount = 384
            )

            var maximumUnderRead8Db = Double.NEGATIVE_INFINITY
            var maximumUnderRead16Db = Double.NEGATIVE_INFINITY
            var maximumUnderRead32Tap32Db = Double.NEGATIVE_INFINITY
            var maximumUnderRead64Tap32Db = Double.NEGATIVE_INFINITY
            var maximumUnderRead64Db = Double.NEGATIVE_INFINITY
            var maximumUnderRead128Db = Double.NEGATIVE_INFINITY
            var maximumUnderRead256Db = Double.NEGATIVE_INFINITY
            var maximumAbsolute8To16DeltaDb = 0.0
            var maximumAbsolute16To32Tap32DeltaDb = 0.0
            var maximumAbsolute32To64Tap32DeltaDb = 0.0
            var maximumAbsolute64Tap32To64Tap96DeltaDb = 0.0
            var maximumAbsolute16To64DeltaDb = 0.0
            var maximumAbsolute64To128DeltaDb = 0.0
            var maximumAbsolute128To256DeltaDb = 0.0
            var maximumAbsolute64To256DeltaDb = 0.0

            candidates.forEach { candidate ->
                var peak8 = 0f
                var peak16 = 0f
                var peak32Tap32 = 0f
                var peak64Tap32 = 0f
                var peak128 = 0f
                var peak256 = 0f
                for (referenceFrame in candidate.outputFrame - 3..candidate.outputFrame + 4) {
                    peak8 = maxOf(
                        peak8,
                        reference8ByInterval[referenceFrame]
                            ?: error("$label missing 8x reference interval $referenceFrame")
                    )
                    peak16 = maxOf(
                        peak16,
                        reference16ByInterval[referenceFrame]
                            ?: error("$label missing 16x reference interval $referenceFrame")
                    )
                    peak32Tap32 = maxOf(
                        peak32Tap32,
                        reference32Tap32ByInterval[referenceFrame]
                            ?: error("$label missing 32x/32-tap reference interval $referenceFrame")
                    )
                    peak64Tap32 = maxOf(
                        peak64Tap32,
                        reference64Tap32ByInterval[referenceFrame]
                            ?: error("$label missing 64x/32-tap reference interval $referenceFrame")
                    )
                    peak128 = maxOf(
                        peak128,
                        reference128ByInterval[referenceFrame]
                            ?: error("$label missing 128x reference interval $referenceFrame")
                    )
                    peak256 = maxOf(
                        peak256,
                        reference256ByInterval[referenceFrame]
                            ?: error("$label missing 256x reference interval $referenceFrame")
                    )
                }
                require(
                    peak8.isFinite() && peak8 > 0f && peak16.isFinite() && peak16 > 0f &&
                        peak32Tap32.isFinite() && peak32Tap32 > 0f &&
                        peak64Tap32.isFinite() && peak64Tap32 > 0f &&
                        peak128.isFinite() && peak128 > 0f && peak256.isFinite() && peak256 > 0f
                ) {
                    "$label matched-window reference windows must be finite and positive."
                }
                val underRead8Db = 20.0 * kotlin.math.log10(
                    peak8.toDouble() / candidate.localFourTimesPeak.toDouble()
                )
                val underRead16Db = 20.0 * kotlin.math.log10(
                    peak16.toDouble() / candidate.localFourTimesPeak.toDouble()
                )
                val underRead32Tap32Db = 20.0 * kotlin.math.log10(
                    peak32Tap32.toDouble() / candidate.localFourTimesPeak.toDouble()
                )
                val underRead64Tap32Db = 20.0 * kotlin.math.log10(
                    peak64Tap32.toDouble() / candidate.localFourTimesPeak.toDouble()
                )
                val underRead128Db = 20.0 * kotlin.math.log10(
                    peak128.toDouble() / candidate.localFourTimesPeak.toDouble()
                )
                val underRead256Db = 20.0 * kotlin.math.log10(
                    peak256.toDouble() / candidate.localFourTimesPeak.toDouble()
                )
                val delta8To16Db = 20.0 * kotlin.math.log10(peak16.toDouble() / peak8.toDouble())
                val delta16To32Tap32Db = 20.0 * kotlin.math.log10(
                    peak32Tap32.toDouble() / peak16.toDouble()
                )
                val delta32To64Tap32Db = 20.0 * kotlin.math.log10(
                    peak64Tap32.toDouble() / peak32Tap32.toDouble()
                )
                val delta64Tap32To64Tap96Db = 20.0 * kotlin.math.log10(
                    candidate.referenceSixtyFourTimesPeak.toDouble() / peak64Tap32.toDouble()
                )
                val delta16To64Db = 20.0 * kotlin.math.log10(
                    candidate.referenceSixtyFourTimesPeak.toDouble() / peak16.toDouble()
                )
                val delta64To128Db = 20.0 * kotlin.math.log10(
                    peak128.toDouble() / candidate.referenceSixtyFourTimesPeak.toDouble()
                )
                val delta128To256Db = 20.0 * kotlin.math.log10(peak256.toDouble() / peak128.toDouble())
                val delta64To256Db = 20.0 * kotlin.math.log10(
                    peak256.toDouble() / candidate.referenceSixtyFourTimesPeak.toDouble()
                )

                maximumUnderRead8Db = maxOf(maximumUnderRead8Db, underRead8Db)
                maximumUnderRead16Db = maxOf(maximumUnderRead16Db, underRead16Db)
                maximumUnderRead32Tap32Db = maxOf(maximumUnderRead32Tap32Db, underRead32Tap32Db)
                maximumUnderRead64Tap32Db = maxOf(maximumUnderRead64Tap32Db, underRead64Tap32Db)
                maximumUnderRead64Db = maxOf(maximumUnderRead64Db, candidate.underReadSixtyFourDb)
                maximumUnderRead128Db = maxOf(maximumUnderRead128Db, underRead128Db)
                maximumAbsolute8To16DeltaDb = maxOf(maximumAbsolute8To16DeltaDb, kotlin.math.abs(delta8To16Db))
                maximumAbsolute16To32Tap32DeltaDb = maxOf(
                    maximumAbsolute16To32Tap32DeltaDb,
                    kotlin.math.abs(delta16To32Tap32Db)
                )
                maximumAbsolute32To64Tap32DeltaDb = maxOf(
                    maximumAbsolute32To64Tap32DeltaDb,
                    kotlin.math.abs(delta32To64Tap32Db)
                )
                maximumAbsolute64Tap32To64Tap96DeltaDb = maxOf(
                    maximumAbsolute64Tap32To64Tap96DeltaDb,
                    kotlin.math.abs(delta64Tap32To64Tap96Db)
                )
                maximumAbsolute16To64DeltaDb = maxOf(maximumAbsolute16To64DeltaDb, kotlin.math.abs(delta16To64Db))
                maximumUnderRead256Db = maxOf(maximumUnderRead256Db, underRead256Db)
                maximumAbsolute64To128DeltaDb = maxOf(
                    maximumAbsolute64To128DeltaDb,
                    kotlin.math.abs(delta64To128Db)
                )
                maximumAbsolute128To256DeltaDb = maxOf(
                    maximumAbsolute128To256DeltaDb,
                    kotlin.math.abs(delta128To256Db)
                )
                maximumAbsolute64To256DeltaDb = maxOf(
                    maximumAbsolute64To256DeltaDb,
                    kotlin.math.abs(delta64To256Db)
                )
                System.out.println(
                    "TRUE_PEAK_MATCHED_WINDOW_REFERENCE_CANDIDATE " +
                        "case=$label selection=$selectionMode outputFrame=${candidate.outputFrame} " +
                        "underRead8Db=$underRead8Db underRead16Db=$underRead16Db " +
                        "underRead32Tap32Db=$underRead32Tap32Db underRead64Tap32Db=$underRead64Tap32Db " +
                        "underRead64Tap96Db=${candidate.underReadSixtyFourDb} " +
                        "underRead128Db=$underRead128Db underRead256Db=$underRead256Db " +
                        "delta8To16Db=$delta8To16Db delta16To32Tap32Db=$delta16To32Tap32Db " +
                        "delta32To64Tap32Db=$delta32To64Tap32Db " +
                        "delta64Tap32To64Tap96Db=$delta64Tap32To64Tap96Db " +
                        "delta16To64Tap96Db=$delta16To64Db " +
                        "delta64To128Db=$delta64To128Db delta128To256Db=$delta128To256Db"
                )
            }
            assertTrue(maximumUnderRead8Db.isFinite())
            assertTrue(maximumUnderRead16Db.isFinite())
            assertTrue(maximumUnderRead32Tap32Db.isFinite())
            assertTrue(maximumUnderRead64Tap32Db.isFinite())
            assertTrue(maximumUnderRead64Db.isFinite())
            assertTrue(maximumUnderRead128Db.isFinite())
            assertTrue(maximumUnderRead256Db.isFinite())
            assertTrue(maximumAbsolute8To16DeltaDb.isFinite())
            assertTrue(maximumAbsolute16To32Tap32DeltaDb.isFinite())
            assertTrue(maximumAbsolute32To64Tap32DeltaDb.isFinite())
            assertTrue(maximumAbsolute64Tap32To64Tap96DeltaDb.isFinite())
            assertTrue(maximumAbsolute16To64DeltaDb.isFinite())
            assertTrue(maximumAbsolute64To128DeltaDb.isFinite())
            assertTrue(maximumAbsolute128To256DeltaDb.isFinite())
            assertTrue(maximumAbsolute64To256DeltaDb.isFinite())
            System.out.println(
                "TRUE_PEAK_MATCHED_WINDOW_REFERENCE_SUMMARY " +
                    "case=$label selection=$selectionMode selectedWindows=${candidates.size} " +
                    "selectedIntervals=${selectedIntervals.size} " +
                    "maxUnderRead8Db=$maximumUnderRead8Db " +
                    "maxUnderRead16Db=$maximumUnderRead16Db " +
                    "maxUnderRead32Tap32Db=$maximumUnderRead32Tap32Db " +
                    "maxUnderRead64Tap32Db=$maximumUnderRead64Tap32Db " +
                    "maxUnderRead64Tap96Db=$maximumUnderRead64Db " +
                    "maxUnderRead128Db=$maximumUnderRead128Db " +
                    "maxUnderRead256Db=$maximumUnderRead256Db " +
                    "maxAbsDelta8To16Db=$maximumAbsolute8To16DeltaDb " +
                    "maxAbsDelta16To32Tap32Db=$maximumAbsolute16To32Tap32DeltaDb " +
                    "maxAbsDelta32To64Tap32Db=$maximumAbsolute32To64Tap32DeltaDb " +
                    "maxAbsDelta64Tap32To64Tap96Db=$maximumAbsolute64Tap32To64Tap96DeltaDb " +
                    "maxAbsDelta16To64Tap96Db=$maximumAbsolute16To64DeltaDb " +
                    "maxAbsDelta64To128Db=$maximumAbsolute64To128DeltaDb " +
                    "maxAbsDelta128To256Db=$maximumAbsolute128To256DeltaDb " +
                    "maxAbsDelta64To256Db=$maximumAbsolute64To256DeltaDb"
                )
        }
    }

    /**
     * Calculates selected complete sample intervals with the same phase grid
     * and Blackman-windowed sinc construction as the full-stream helper.
     * Only requested intervals are evaluated, with no finite-edge padding.
     */
    private fun measureWindowedSincPeakForIntervalsInInterior(
        samples: ShortArray,
        intervalFrames: Set<Int>,
        oversamplingFactor: Int,
        tapCount: Int
    ): Map<Int, Float> {
        require(samples.size % 2 == 0) { "Stereo PCM16 input must contain whole frames." }
        require(oversamplingFactor > 0 && tapCount >= 4 && tapCount % 2 == 0)
        val frameCount = samples.size / 2
        val firstTapOffset = -(tapCount / 2 - 1)
        val phaseCoefficients = Array(oversamplingFactor) { phase ->
            val fractionalOffset = (phase + 0.5) / oversamplingFactor
            val center = (tapCount - 1) / 2.0 + fractionalOffset - 0.5
            val coefficients = DoubleArray(tapCount) { tap ->
                val distance = tap - center
                val sinc = if (kotlin.math.abs(distance) < 1.0e-12) {
                    1.0
                } else {
                    kotlin.math.sin(PI * distance) / (PI * distance)
                }
                val windowPosition = tap.toDouble() / (tapCount - 1)
                val window = 0.42 -
                    0.5 * cos(2.0 * PI * windowPosition) +
                    0.08 * cos(4.0 * PI * windowPosition)
                sinc * window
            }
            val normalization = coefficients.sum()
            for (tap in coefficients.indices) coefficients[tap] /= normalization
            coefficients
        }
        val firstMeasuredFrame = tapCount / 2 - 1
        val endMeasuredFrameExclusive = frameCount - tapCount / 2
        val result = HashMap<Int, Float>(intervalFrames.size)
        intervalFrames.sorted().forEach { frame ->
            require(frame in firstMeasuredFrame until endMeasuredFrameExclusive) {
                "Interval $frame does not have complete $tapCount-tap context."
            }
            var intervalPeak = 0.0
            for (channel in 0 until 2) {
                val firstEndpoint = kotlin.math.abs(
                    samples[frame * 2 + channel].toInt().toDouble() / 32_768.0
                )
                val secondEndpoint = kotlin.math.abs(
                    samples[(frame + 1) * 2 + channel].toInt().toDouble() / 32_768.0
                )
                intervalPeak = maxOf(intervalPeak, firstEndpoint, secondEndpoint)
                for (coefficients in phaseCoefficients) {
                    var interpolated = 0.0
                    for (tap in 0 until tapCount) {
                        val sampleFrame = frame + firstTapOffset + tap
                        val sample = samples[sampleFrame * 2 + channel].toInt().toDouble() / 32_768.0
                        interpolated += sample * coefficients[tap]
                    }
                    intervalPeak = maxOf(intervalPeak, kotlin.math.abs(interpolated))
                }
            }
            result[frame] = intervalPeak.toFloat()
        }
        return result
    }

    @Test
    fun detectorFrameDelayMatchesIntegerAndFractionalImpulseReferenceIntervals() {
        val frameCount = 1_024
        val events = listOf(
            128 to 0.125,
            320 to 0.375,
            512 to 0.625,
            704 to 0.875
        )
        val samples = ShortArray(frameCount * 2)

        // Build four finite, Blackman-windowed fractional-delay sinc impulses.
        // Alternating channels confirms that the linked detector's frame timing
        // remains correct regardless of which stereo channel contains the event.
        events.forEachIndexed { eventIndex, event ->
            val (centerFrame, fractionalDelay) = event
            val channel = eventIndex % 2
            repeat(96) { tap ->
                val frame = centerFrame - 47 + tap
                val distance = frame - (centerFrame + fractionalDelay)
                val sinc = if (kotlin.math.abs(distance) < 1.0e-12) {
                    1.0
                } else {
                    sin(PI * distance) / (PI * distance)
                }
                val windowPosition = tap.toDouble() / 95.0
                val window = 0.42 -
                    0.5 * cos(2.0 * PI * windowPosition) +
                    0.08 * cos(4.0 * PI * windowPosition)
                val pcm = (0.8 * sinc * window * 32_768.0)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                samples[frame * 2 + channel] = pcm.toShort()
            }
        }

        val referencePeakByInterval = measureWindowedSincPeakPerFrameInInterior(
            samples = samples,
            oversamplingFactor = 64,
            tapCount = 96
        )
        val detectorPeakByFrame = FloatArray(frameCount)
        val detectorMeter = OversampledTruePeakMeter(channelCount = 2)
        repeat(frameCount) { frame ->
            detectorPeakByFrame[frame] = detectorMeter.processStereoFrame(
                samples[frame * 2].toFloat() / 32_768f,
                samples[frame * 2 + 1].toFloat() / 32_768f
            )
        }
        detectorMeter.finish()

        events.forEachIndexed { eventIndex, event ->
            val (centerFrame, fractionalDelay) = event
            val referencePeakInterval = (centerFrame - 4..centerFrame + 4)
                .maxByOrNull { referencePeakByInterval[it] }
                ?: error("Reference search window must not be empty.")
            val detectorPeakFrame = (centerFrame + 1..centerFrame + 11)
                .maxByOrNull { detectorPeakByFrame[it] }
                ?: error("Detector search window must not be empty.")

            assertEquals(
                "Fractional impulse $eventIndex ($fractionalDelay): 64x reference must peak in the interval containing the fractional event",
                centerFrame,
                referencePeakInterval
            )
            assertEquals(
                "Fractional impulse $eventIndex ($fractionalDelay): 4x detector output must be delayed by six frames",
                centerFrame + 6,
                detectorPeakFrame
            )
            assertEquals(
                "Fractional impulse $eventIndex ($fractionalDelay): detector frame n must map to reference interval n-6",
                6,
                detectorPeakFrame - referencePeakInterval
            )

            // Also verify the exact offset relationship used by the limiter:
            // detector k+3..k+10 corresponds to reference intervals k-3..k+4.
            val pendingOutputFrame = centerFrame - 2
            val detectorWindowPeakFrame =
                (pendingOutputFrame + 3..pendingOutputFrame + 10)
                    .maxByOrNull { detectorPeakByFrame[it] }
                    ?: error("Detector look-ahead window must not be empty.")
            val referenceWindowPeakFrame =
                (pendingOutputFrame - 3..pendingOutputFrame + 4)
                    .maxByOrNull { referencePeakByInterval[it] }
                    ?: error("Aligned reference window must not be empty.")

            assertEquals(centerFrame + 6, detectorWindowPeakFrame)
            assertEquals(centerFrame, referenceWindowPeakFrame)
            assertEquals(
                "The limiter's eight-frame detector window and matched 64x window must identify the same impulse",
                6,
                detectorWindowPeakFrame - referenceWindowPeakFrame
            )
            System.out.println(
                "TRUE_PEAK_IMPULSE_ALIGNMENT " +
                    "event=$eventIndex fractionalDelay=$fractionalDelay " +
                    "referenceInterval=$referencePeakInterval detectorFrame=$detectorPeakFrame " +
                    "delayFrames=${detectorPeakFrame - referencePeakInterval} " +
                    "referencePeak=${referencePeakByInterval[referencePeakInterval]} " +
                    "detectorPeak=${detectorPeakByFrame[detectorPeakFrame]}"
            )
        }
    }

    @Test
    fun fullEqOsUltraLimiterOutputIsCrossCheckedAt64x96TapResolution() {
        val scene = EqStressScene(
            name = "impact-presence-manual",
            gainsDb = listOf(6f, 6f, 4f, 2f, 1f, 2f, 4f, 6f, 5f, 3f),
            bassDb = 6f,
            vocalDb = 4f,
            trebleDb = 5f,
            autoHeadroomEnabled = false,
            parametricFilters = listOf(
                ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 90f, 0.7f, 3f),
                ParametricEqBand(true, ParametricFilterType.PEAK, 3_100f, 1f, 3f),
                ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 11_500f, 0.7f, 2f)
            )
        )
        val fixtures = compositeFixtures().filter { fixture ->
            fixture.name == "wide high-frequency" ||
                fixture.name == "high side near headroom" ||
                fixture.name == "dense mixed"
        }
        val profiles = OsUltraOutputProfile.values().toList()
        val renderChunks = intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
        val limiterChunks = intArrayOf(1, 13, 2, 127, 31, 509)
        val nominalCeiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        val guardTarget = nominalCeiling *
            TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_GUARD_FACTOR
        var scenarioCount = 0
        var maximumPostSixteenTimes = 0f
        var maximumPostThirtyTwoTimes = 0f
        var maximumPostSixtyFourTimes = 0f
        var maximumThirtyTwoToSixtyFourDeltaDb = 0.0
        var nominalPasses = 0
        var guardTargetPasses = 0

        fixtures.forEach { fixture ->
            profiles.forEach { profile ->
                val label = "${fixture.name}/${profile.name}"
                val source = renderEqualizerAndOsUltra(
                    fixture = fixture,
                    scene = scene,
                    outputProfile = profile,
                    chunkPattern = renderChunks,
                    frameCount = 2_048
                )
                val limiter = configuredLimiter()
                val limited = processChunks(limiter, source, limiterChunks)
                val postSixteenTimes = measureSixteenTimesWindowedSincPeak(limited)
                val postThirtyTwoTimes = measureThirtyTwoTimesSixtyFourTapPeak(limited)
                val postSixtyFourTimes = measureSixtyFourTimesNinetySixTapPeak(limited)
                val thirtyTwoToSixtyFourDeltaDb = kotlin.math.abs(
                    20.0 * kotlin.math.log10(
                        postThirtyTwoTimes.toDouble() / postSixtyFourTimes.toDouble()
                    )
                )

                assertEquals(
                    "$label: 64x reference case must preserve every stereo frame",
                    source.size,
                    limited.size
                )
                assertEquals(
                    "$label: limiter must report all 2,048 frames",
                    2_048L,
                    limiter.processedFrameCount
                )
                assertTrue("$label: 16x reference must be finite", postSixteenTimes.isFinite())
                assertTrue("$label: 32x reference must be finite", postThirtyTwoTimes.isFinite())
                assertTrue("$label: 64x reference must be finite", postSixtyFourTimes.isFinite())
                assertTrue(
                    "$label: 64x/96-tap estimate exceeded nominal ceiling: $postSixtyFourTimes",
                    postSixtyFourTimes <= nominalCeiling + 0.0015f
                )

                maximumPostSixteenTimes = maxOf(maximumPostSixteenTimes, postSixteenTimes)
                maximumPostThirtyTwoTimes = maxOf(maximumPostThirtyTwoTimes, postThirtyTwoTimes)
                maximumPostSixtyFourTimes = maxOf(maximumPostSixtyFourTimes, postSixtyFourTimes)
                maximumThirtyTwoToSixtyFourDeltaDb = maxOf(
                    maximumThirtyTwoToSixtyFourDeltaDb,
                    thirtyTwoToSixtyFourDeltaDb
                )
                if (postSixtyFourTimes <= nominalCeiling + 0.0015f) nominalPasses++
                if (postSixtyFourTimes <= guardTarget + 0.0015f) guardTargetPasses++

                System.out.println(
                    "TRUE_PEAK_FULL_CHAIN_64X_REFERENCE " +
                        "scenario=$label " +
                        "post16x=$postSixteenTimes " +
                        "post32x64=$postThirtyTwoTimes " +
                        "post64x96=$postSixtyFourTimes " +
                        "delta32to64Db=$thirtyTwoToSixtyFourDeltaDb"
                )
                scenarioCount++
            }
        }

        assertEquals("64x/96-tap matrix must cover 3 fixtures × 3 profiles", 9, scenarioCount)
        assertEquals("Every 64x result must remain below nominal ceiling", 9, nominalPasses)
        System.out.println(
            "TRUE_PEAK_FULL_CHAIN_64X_SUMMARY " +
                "scenarios=$scenarioCount " +
                "postMax16x=$maximumPostSixteenTimes " +
                "postMax32x64=$maximumPostThirtyTwoTimes " +
                "postMax64x96=$maximumPostSixtyFourTimes " +
                "max32to64DeltaDb=$maximumThirtyTwoToSixtyFourDeltaDb " +
                "nominalPass=$nominalPasses " +
                "guardTargetPass=$guardTargetPasses " +
                "guardTarget=$guardTarget"
        )
    }


    @Test
    fun fullEqOsUltraNearNyquistAndTransientProgrammeAreCrossCheckedAt64x() {
        val scene = EqStressScene(
            name = "impact-presence-manual",
            gainsDb = listOf(6f, 6f, 4f, 2f, 1f, 2f, 4f, 6f, 5f, 3f),
            bassDb = 6f,
            vocalDb = 4f,
            trebleDb = 5f,
            autoHeadroomEnabled = false,
            parametricFilters = listOf(
                ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 90f, 0.7f, 3f),
                ParametricEqBand(true, ParametricFilterType.PEAK, 3_100f, 1f, 3f),
                ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 11_500f, 0.7f, 2f)
            )
        )
        val profiles = OsUltraOutputProfile.values().toList()
        val sourceChunkPatterns = listOf(
            intArrayOf(2_048),
            intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
        )
        val limiterChunkPatterns = listOf(
            intArrayOf(4_096),
            intArrayOf(1, 13, 2, 127, 31, 509)
        )
        val nominalCeiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        val guardTarget = nominalCeiling *
            TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_GUARD_FACTOR

        var maximumPostOneTwentyEightTimes = 0f
        var maximumSixtyFourToOneTwentyEightDeltaDb = 0.0
        var oneTwentyEightScenarios = 0
        var oneTwentyEightNominalPasses = 0
        var maximumInteriorOneTwentyEightTimes = 0f
        var maximumInteriorTwoHundredFiftySixTimes = 0f
        var maximumInteriorOneTwentyEightToTwoHundredFiftySixDeltaDb = 0.0
        var interiorHighResolutionScenarios = 0
        var scenarioCount = 0
        var maximumPostSixteenTimes = 0f
        var maximumPostThirtyTwoTimes = 0f
        var maximumPostSixtyFourTimes = 0f
        var maximumThirtyTwoToSixtyFourDeltaDb = 0.0
        var nominalPasses = 0
        var guardTargetPasses = 0

        fun verifyScenario(
            label: String,
            frameCount: Int,
            renderSource: (OsUltraOutputProfile, IntArray) -> ShortArray
        ) {
            profiles.forEach { profile ->
                val scenarioLabel = "$label/${profile.name}"
                val source = renderSource(profile, sourceChunkPatterns[1])
                val referenceSource = renderSource(profile, sourceChunkPatterns[0])
                assertArrayEquals(
                    "$scenarioLabel: EQ + OS ULTRA output must be chunk invariant",
                    referenceSource,
                    source
                )

                val limiter = configuredLimiter()
                val limited = processChunks(limiter, source, limiterChunkPatterns[1])
                val referenceLimited = processChunks(
                    configuredLimiter(),
                    referenceSource,
                    limiterChunkPatterns[0]
                )
                assertArrayEquals(
                    "$scenarioLabel: limiter output must be chunk invariant",
                    referenceLimited,
                    limited
                )
                assertEquals(
                    "$scenarioLabel: full chain must preserve every stereo frame",
                    frameCount * TruePeakLimiterAudioProcessor.CHANNEL_COUNT,
                    limited.size
                )
                assertEquals(
                    "$scenarioLabel: limiter must report all input frames",
                    frameCount.toLong(),
                    limiter.processedFrameCount
                )
                assertTrue(
                    "$scenarioLabel: limiter must engage on the stress programme",
                    limiter.maximumGainReductionDb > 0f
                )

                val postSixteenTimes = measureSixteenTimesWindowedSincPeak(limited)
                val postThirtyTwoTimes = measureThirtyTwoTimesSixtyFourTapPeak(limited)
                val postSixtyFourTimes = measureSixtyFourTimesNinetySixTapPeak(limited)
                val thirtyTwoToSixtyFourDeltaDb = kotlin.math.abs(
                    20.0 * kotlin.math.log10(
                        postThirtyTwoTimes.toDouble() / postSixtyFourTimes.toDouble()
                    )
                )
                val postOneTwentyEightTimes = if (label.startsWith("near-Nyquist")) {
                    measureOneHundredTwentyEightTimesOneHundredNinetyTwoTapPeak(limited)
                } else {
                    null
                }
                val sixtyFourToOneTwentyEightDeltaDb = postOneTwentyEightTimes?.let { reference ->
                    kotlin.math.abs(
                        20.0 * kotlin.math.log10(
                            postSixtyFourTimes.toDouble() / reference.toDouble()
                        )
                    )
                }
                val interiorOneTwentyEightTimes = if (postOneTwentyEightTimes != null) {
                    measureWindowedSincPeakInInterior(
                        limited,
                        oversamplingFactor = 128,
                        tapCount = 192
                    )
                } else {
                    null
                }
                val interiorTwoHundredFiftySixTimes = if (postOneTwentyEightTimes != null) {
                    measureWindowedSincPeakInInterior(
                        limited,
                        oversamplingFactor = 256,
                        tapCount = 384
                    )
                } else {
                    null
                }
                val interiorOneTwentyEightToTwoHundredFiftySixDeltaDb =
                    if (interiorOneTwentyEightTimes != null && interiorTwoHundredFiftySixTimes != null) {
                        kotlin.math.abs(
                            20.0 * kotlin.math.log10(
                                interiorOneTwentyEightTimes.toDouble() /
                                    interiorTwoHundredFiftySixTimes.toDouble()
                            )
                        )
                    } else {
                        null
                    }
                assertTrue("$scenarioLabel: 16x estimate must be finite", postSixteenTimes.isFinite())
                assertTrue("$scenarioLabel: 32x estimate must be finite", postThirtyTwoTimes.isFinite())
                assertTrue("$scenarioLabel: 64x estimate must be finite", postSixtyFourTimes.isFinite())
                assertTrue(
                    "$scenarioLabel: 64x/96-tap estimate exceeded nominal ceiling: $postSixtyFourTimes",
                    postSixtyFourTimes <= nominalCeiling + 0.0015f
                )
                postOneTwentyEightTimes?.let { reference ->
                    assertTrue("$scenarioLabel: 128x/192-tap estimate must be finite", reference.isFinite())
                    assertTrue(
                        "$scenarioLabel: 128x/192-tap estimate exceeded nominal ceiling: $reference",
                        reference <= nominalCeiling + 0.0015f
                    )
                    maximumPostOneTwentyEightTimes = maxOf(maximumPostOneTwentyEightTimes, reference)
                    maximumSixtyFourToOneTwentyEightDeltaDb = maxOf(
                        maximumSixtyFourToOneTwentyEightDeltaDb,
                        requireNotNull(sixtyFourToOneTwentyEightDeltaDb)
                    )
                    oneTwentyEightScenarios++
                    if (reference <= nominalCeiling + 0.0015f) oneTwentyEightNominalPasses++
                    val interior128 = requireNotNull(interiorOneTwentyEightTimes)
                    val interior256 = requireNotNull(interiorTwoHundredFiftySixTimes)
                    val interiorDelta = requireNotNull(interiorOneTwentyEightToTwoHundredFiftySixDeltaDb)
                    assertTrue("$scenarioLabel: interior 128x/192-tap estimate must be finite", interior128.isFinite())
                    assertTrue("$scenarioLabel: interior 256x/384-tap estimate must be finite", interior256.isFinite())
                    assertTrue(
                        "$scenarioLabel: interior 256x/384-tap estimate exceeded nominal ceiling: $interior256",
                        interior256 <= nominalCeiling + 0.0015f
                    )
                    maximumInteriorOneTwentyEightTimes = maxOf(maximumInteriorOneTwentyEightTimes, interior128)
                    maximumInteriorTwoHundredFiftySixTimes = maxOf(maximumInteriorTwoHundredFiftySixTimes, interior256)
                    maximumInteriorOneTwentyEightToTwoHundredFiftySixDeltaDb = maxOf(
                        maximumInteriorOneTwentyEightToTwoHundredFiftySixDeltaDb,
                        interiorDelta
                    )
                    interiorHighResolutionScenarios++
                    System.out.println(
                        "TRUE_PEAK_FULL_CHAIN_INTERIOR_REFERENCE " +
                            "scenario=$scenarioLabel " +
                            "edge128x192=$reference " +
                            "interior128x192=$interior128 " +
                            "interior256x384=$interior256 " +
                            "delta128to256Db=$interiorDelta"
                    )
                    System.out.println(
                        "TRUE_PEAK_FULL_CHAIN_128X_REFERENCE " +
                            "scenario=$scenarioLabel " +
                            "post64x96=$postSixtyFourTimes " +
                            "post128x192=$reference " +
                            "delta64to128Db=$sixtyFourToOneTwentyEightDeltaDb"
                    )
                }

                maximumPostSixteenTimes = maxOf(maximumPostSixteenTimes, postSixteenTimes)
                maximumPostThirtyTwoTimes = maxOf(maximumPostThirtyTwoTimes, postThirtyTwoTimes)
                maximumPostSixtyFourTimes = maxOf(maximumPostSixtyFourTimes, postSixtyFourTimes)
                maximumThirtyTwoToSixtyFourDeltaDb = maxOf(
                    maximumThirtyTwoToSixtyFourDeltaDb,
                    thirtyTwoToSixtyFourDeltaDb
                )
                if (postSixtyFourTimes <= nominalCeiling + 0.0015f) nominalPasses++
                if (postSixtyFourTimes <= guardTarget + 0.0015f) guardTargetPasses++
                System.out.println(
                    "TRUE_PEAK_FULL_CHAIN_STRESS_64X " +
                        "scenario=$scenarioLabel " +
                        "post16x=$postSixteenTimes " +
                        "post32x64=$postThirtyTwoTimes " +
                        "post64x96=$postSixtyFourTimes " +
                        "delta32to64Db=$thirtyTwoToSixtyFourDeltaDb"
                )
                scenarioCount++
            }
        }

        listOf(23, 31).forEach { seed ->
            val fixture = nearNyquistFullChainFixture(seed)
            verifyScenario(fixture.name, 2_048) { profile, chunks ->
                renderEqualizerAndOsUltra(
                    fixture = fixture,
                    scene = scene,
                    outputProfile = profile,
                    chunkPattern = chunks,
                    frameCount = 2_048
                )
            }
        }

        intArrayOf(3, 11).forEach { seed ->
            // The fixture's four transient centres extend through frame 14,336.
            // Render the full 16,384-frame buffer so every burst is included.
            val frameCount = 16_384
            val programme = programmeLikeStressFixture(frameCount, seed)
            val inputSamplePeak = programme.maxOf {
                kotlin.math.abs(it.toInt()).toFloat() / 32_768f
            }
            assertTrue(
                "Programme-like transient seed $seed must reach near full scale: $inputSamplePeak",
                inputSamplePeak >= 0.97f
            )
            verifyScenario("programme-like transient seed $seed", frameCount) { profile, chunks ->
                renderEqualizerAndOsUltraPcm(
                    samples = programme,
                    scene = scene,
                    outputProfile = profile,
                    chunkPattern = chunks
                )
            }
        }

        assertEquals("Stress matrix must cover 2 near-Nyquist + 2 transient seeds × 3 profiles", 12, scenarioCount)
        assertEquals("Every 64x stress estimate must remain below nominal ceiling", 12, nominalPasses)
        assertEquals("Interior high-resolution references must cover both near-Nyquist fixtures × 3 profiles", 6, interiorHighResolutionScenarios)
        System.out.println(
            "TRUE_PEAK_FULL_CHAIN_STRESS_64X_SUMMARY " +
                "scenarios=$scenarioCount " +
                "postMax16x=$maximumPostSixteenTimes " +
                "postMax32x64=$maximumPostThirtyTwoTimes " +
                "postMax64x96=$maximumPostSixtyFourTimes " +
                "max32to64DeltaDb=$maximumThirtyTwoToSixtyFourDeltaDb " +
                "nearNyquist128Scenarios=$oneTwentyEightScenarios " +
                "postMax128x192=$maximumPostOneTwentyEightTimes " +
                "max64to128DeltaDb=$maximumSixtyFourToOneTwentyEightDeltaDb " +
                "128xNominalPass=$oneTwentyEightNominalPasses " +
                "interior128Max=$maximumInteriorOneTwentyEightTimes " +
                "interior256Max=$maximumInteriorTwoHundredFiftySixTimes " +
                "maxInterior128to256DeltaDb=$maximumInteriorOneTwentyEightToTwoHundredFiftySixDeltaDb " +
                "interiorReferenceScenarios=$interiorHighResolutionScenarios " +
                "nominalPass=$nominalPasses " +
                "guardTargetPass=$guardTargetPasses " +
                "guardTarget=$guardTarget"
        )
    }

    @Test
    fun defaultDetectorWindowMatchesExplicitLegacyOffsets() {
        val input = ShortArray(4_096 * 2) { index ->
            val frame = index / 2
            val channelPhase = if (index % 2 == 0) 0.17 else 0.91
            toPcm16(
                0.78 * sin(2.0 * PI * 20_700.0 * frame / 48_000.0 + channelPhase)
            )
        }
        val defaultOutput = processChunks(
            configuredLimiter(),
            input,
            intArrayOf(1, 7, 13, 29, 3, 64)
        )
        val explicitLegacyOutput = processChunks(
            configuredLimiter(
                detectorWindowFirstOffset = 3,
                detectorWindowLastOffset = 10,
                forceInternalWindow = true
            ),
            input,
            intArrayOf(127, 5, 31, 2, 509)
        )

        assertArrayEquals(
            "The default detector offsets must preserve the pre-sweep processor output",
            defaultOutput,
            explicitLegacyOutput
        )
    }

    @Test
    fun detectorWindowConfigurationRejectsOffsetsOutsideLookAhead() {
        val invalidWindows = listOf(
            -1 to 10,
            4 to 3,
            3 to TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES + 1
        )

        invalidWindows.forEach { (firstOffset, lastOffset) ->
            val failure = runCatching {
                TruePeakLimiterAudioProcessor(
                    truePeakCeiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING,
                    releaseMs = TruePeakLimiterAudioProcessor.DEFAULT_RELEASE_MS,
                    initiallyEnabled = true,
                    truePeakGuardFactor = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_GUARD_FACTOR,
                    detectorWindowFirstOffset = firstOffset,
                    detectorWindowLastOffset = lastOffset
                )
            }.exceptionOrNull()
            assertTrue(
                "Invalid detector window $firstOffset..$lastOffset must be rejected",
                failure is IllegalArgumentException
            )
        }
    }

    @Test
    fun fullEqOsUltraGuardFactorAndDetectorWindowSweepCharacterizesPeakMargins() {
        val scene = EqStressScene(
            name = "impact-presence-manual",
            gainsDb = listOf(6f, 6f, 4f, 2f, 1f, 2f, 4f, 6f, 5f, 3f),
            bassDb = 6f,
            vocalDb = 4f,
            trebleDb = 5f,
            autoHeadroomEnabled = false,
            parametricFilters = listOf(
                ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 90f, 0.7f, 3f),
                ParametricEqBand(true, ParametricFilterType.PEAK, 3_100f, 1f, 3f),
                ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 11_500f, 0.7f, 2f)
            )
        )
        val fixtures = compositeFixtures().filter { fixture ->
            fixture.name == "wide high-frequency" ||
                fixture.name == "high side near headroom" ||
                fixture.name == "dense mixed"
        }
        val profiles = OsUltraOutputProfile.values().toList()
        val frameCount = 2_048
        val renderChunks = intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
        val limiterChunks = intArrayOf(1, 13, 2, 127, 31, 509)
        val preparedScenarios = fixtures.flatMap { fixture ->
            profiles.map { profile ->
                val label = "${fixture.name}/${profile.name}"
                label to renderEqualizerAndOsUltra(
                    fixture = fixture,
                    scene = scene,
                    outputProfile = profile,
                    chunkPattern = renderChunks,
                    frameCount = frameCount
                )
            }
        }
        val guardFactors = listOf(0.89f, 0.87f, 0.85f, 0.83f)
        val detectorWindows = listOf(
            0 to 10,
            2 to 10,
            3 to 10,
            3 to 9
        )
        val nominalCeiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        var configurationCount = 0
        var totalScenarioCount = 0

        guardFactors.forEach { guardFactor ->
            detectorWindows.forEach { (firstOffset, lastOffset) ->
                var maximumFourTimes = 0f
                var maximumSixteenTimes = 0f
                var maximumGainReductionDb = 0f
                var nominalCeilingPasses = 0
                var guardedTargetPasses = 0
                val guardedTarget = nominalCeiling * guardFactor

                preparedScenarios.forEach { (label, source) ->
                    val processor = configuredLimiter(
                        guardFactor = guardFactor,
                        detectorWindowFirstOffset = firstOffset,
                        detectorWindowLastOffset = lastOffset
                    )
                    val limited = processChunks(processor, source, limiterChunks)
                    val fourTimes = measureTruePeak(limited).truePeak
                    val sixteenTimes = measureSixteenTimesWindowedSincPeak(limited)

                    assertEquals(
                        "$label/guard=$guardFactor/window=$firstOffset..$lastOffset: frame count changed",
                        source.size,
                        limited.size
                    )
                    assertEquals(
                        "$label/guard=$guardFactor/window=$firstOffset..$lastOffset: processor frame count changed",
                        frameCount.toLong(),
                        processor.processedFrameCount
                    )
                    assertTrue("4x true-peak result must be finite", fourTimes.isFinite())
                    assertTrue("16x cross-check result must be finite", sixteenTimes.isFinite())

                    maximumFourTimes = maxOf(maximumFourTimes, fourTimes)
                    maximumSixteenTimes = maxOf(maximumSixteenTimes, sixteenTimes)
                    maximumGainReductionDb = maxOf(
                        maximumGainReductionDb,
                        processor.maximumGainReductionDb
                    )
                    if (sixteenTimes <= nominalCeiling + 0.0015f) nominalCeilingPasses++
                    if (sixteenTimes <= guardedTarget + 0.0015f) guardedTargetPasses++
                    totalScenarioCount++
                }

                System.out.println(
                    "TRUE_PEAK_GUARD_WINDOW_SWEEP " +
                        "guard=$guardFactor " +
                        "window=$firstOffset..$lastOffset " +
                        "scenarios=${preparedScenarios.size} " +
                        "max4x=$maximumFourTimes " +
                        "max16x=$maximumSixteenTimes " +
                        "nominalPass=$nominalCeilingPasses " +
                        "guardTargetPass=$guardedTargetPasses " +
                        "guardTarget=$guardedTarget " +
                        "maxGainReductionDb=$maximumGainReductionDb"
                )
                configurationCount++
            }
        }

        assertEquals("Sweep must cover every guard/window configuration", 16, configurationCount)
        assertEquals("Sweep must cover all prepared full-chain cases", 144, totalScenarioCount)
    }

    @Test
    fun fullEqOsUltraAndCandidateLimiterChainIsChunkInvariant() {
        val fixture = compositeFixtures().last()
        val scene = EqStressScene(
            name = "impact-presence-manual",
            gainsDb = listOf(6f, 6f, 4f, 2f, 1f, 2f, 4f, 6f, 5f, 3f),
            bassDb = 6f,
            vocalDb = 4f,
            trebleDb = 5f,
            autoHeadroomEnabled = false,
            parametricFilters = listOf(
                ParametricEqBand(true, ParametricFilterType.LOW_SHELF, 90f, 0.7f, 3f),
                ParametricEqBand(true, ParametricFilterType.PEAK, 3_100f, 1f, 3f),
                ParametricEqBand(true, ParametricFilterType.HIGH_SHELF, 11_500f, 0.7f, 2f)
            )
        )
        val wholeChain = renderEqualizerAndOsUltra(
            fixture,
            scene,
            OsUltraOutputProfile.HEADPHONES_TWS,
            intArrayOf(4_096),
            4_096
        )
        val fragmentedChain = renderEqualizerAndOsUltra(
            fixture,
            scene,
            OsUltraOutputProfile.HEADPHONES_TWS,
            intArrayOf(1, 13, 2, 127, 31, 509, 5, 64),
            4_096
        )

        assertArrayEquals(
            "EQ + OS ULTRA digital output must not depend on Media3 input chunk boundaries",
            wholeChain,
            fragmentedChain
        )

        val wholeLimited = processChunks(
            configuredLimiter(),
            wholeChain,
            intArrayOf(4_096)
        )
        val fragmentedLimited = processChunks(
            configuredLimiter(),
            fragmentedChain,
            intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
        )
        assertArrayEquals(
            "The complete EQ + OS ULTRA + candidate limiter output must be chunk-invariant",
            wholeLimited,
            fragmentedLimited
        )
    }

    @Test
    fun outputIsBitIdenticalAcrossWholeAndFragmentedInputBuffers() {
        val source = ShortArray(4_097 * 2) { index ->
            val frame = index / 2
            val phase = if (index % 2 == 0) 0.17 else 1.11
            (29_000.0 * sin(2.0 * PI * 0.231 * frame + phase))
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }

        val whole = processChunks(
            configuredLimiter(),
            source,
            intArrayOf(source.size / 2)
        )
        val fragmented = processChunks(
            configuredLimiter(),
            source,
            intArrayOf(1, 13, 2, 127, 31, 3, 509, 5, 64)
        )

        assertArrayEquals(whole, fragmented)
    }

    @Test
    fun aPeakInOneChannelAppliesTheSameGainEnvelopeToBothStereoChannels() {
        val frameCount = 4_096
        val sampleRateHz = 48_000
        val input = ShortArray(frameCount * 2)

        repeat(frameCount) { frame ->
            val timeSeconds = frame.toDouble() / sampleRateHz
            input[frame * 2] = toPcm16(
                0.99 * sin(2.0 * PI * 19_700.0 * timeSeconds + PI / 4.0)
            )
            input[frame * 2 + 1] = toPcm16(
                0.62 * sin(2.0 * PI * 997.0 * timeSeconds + 0.31)
            )
        }

        val processor = configuredLimiter()
        val output = processChunks(
            processor,
            input,
            intArrayOf(23, 1, 127, 5, 64)
        )

        assertEquals("Linked-gain fixture must preserve every stereo frame", input.size, output.size)
        assertTrue(
            "The near-full-scale left channel must trigger meaningful linked gain reduction",
            processor.maximumGainReductionDb > 0.5f
        )

        var comparedFrames = 0
        repeat(frameCount) { frame ->
            val inputLeft = input[frame * 2].toInt()
            val inputRight = input[frame * 2 + 1].toInt()
            if (
                kotlin.math.abs(inputLeft) >= 16_384 &&
                kotlin.math.abs(inputRight) >= 16_384
            ) {
                val outputLeft = output[frame * 2].toDouble()
                val outputRight = output[frame * 2 + 1].toDouble()
                val leftGain = outputLeft / inputLeft
                val rightGain = outputRight / inputRight

                assertEquals(
                    "A left-channel peak must not create a different right-channel gain at frame $frame",
                    leftGain,
                    rightGain,
                    0.00012
                )
                comparedFrames++
            }
        }

        assertTrue(
            "The fixture must compare enough non-zero samples from both channels: $comparedFrames",
            comparedFrames > frameCount / 32
        )
    }

    @Test
    fun belowGuardedCeilingProgrammeRemainsBitExactAcrossChunksAndEndOfStream() {
        val frameCount = 8_192
        val sampleRateHz = 48_000
        val input = ShortArray(frameCount * 2)

        repeat(frameCount) { frame ->
            val timeSeconds = frame.toDouble() / sampleRateHz
            val left =
                0.47 * sin(2.0 * PI * 997.0 * timeSeconds + 0.37) +
                    0.18 * sin(2.0 * PI * 4_331.0 * timeSeconds + 1.10)
            val right =
                0.44 * sin(2.0 * PI * 7_777.0 * timeSeconds + 0.83) +
                    0.18 * sin(2.0 * PI * 1_331.0 * timeSeconds + 2.00)
            input[frame * 2] = toPcm16(left)
            input[frame * 2 + 1] = toPcm16(right)
        }

        val guardedCeiling =
            TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING *
                TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_GUARD_FACTOR
        val inputEstimate = measureSixteenTimesWindowedSincPeak(input)
        assertTrue(
            "The long stereo fixture must remain below the internal guarded ceiling: " +
                "estimate=$inputEstimate guardedCeiling=$guardedCeiling",
            inputEstimate < guardedCeiling
        )

        val wholeProcessor = configuredLimiter()
        val wholeOutput = processChunks(
            wholeProcessor,
            input,
            intArrayOf(frameCount)
        )
        val fragmentedProcessor = configuredLimiter()
        val fragmentedOutput = processChunks(
            fragmentedProcessor,
            input,
            intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
        )

        assertEquals("Whole-buffer output must preserve every stereo sample", input.size, wholeOutput.size)
        assertEquals("Fragmented output must preserve every stereo sample", input.size, fragmentedOutput.size)
        assertArrayEquals("Below-ceiling whole-buffer audio must remain bit-exact", input, wholeOutput)
        assertArrayEquals("Below-ceiling fragmented audio must remain bit-exact", input, fragmentedOutput)
        assertArrayEquals("Below-ceiling PCM must not depend on input chunk layout", wholeOutput, fragmentedOutput)
        assertEquals("Whole-buffer programme must not trigger gain reduction", 0f, wholeProcessor.maximumGainReductionDb, 0f)
        assertEquals("Fragmented programme must not trigger gain reduction", 0f, fragmentedProcessor.maximumGainReductionDb, 0f)
        assertEquals("Whole-buffer EOS must account for every emitted frame", frameCount.toLong(), wholeProcessor.processedFrameCount)
        assertEquals("Fragmented EOS must account for every emitted frame", frameCount.toLong(), fragmentedProcessor.processedFrameCount)
        assertTrue("Whole-buffer processing must finish after EOS", wholeProcessor.isEnded)
        assertTrue("Fragmented processing must finish after EOS", fragmentedProcessor.isEnded)
    }

    @Test
    fun endOfStreamDrainsShortAndPartialLookAheadStreamsWithoutLosingFrames() {
        intArrayOf(1, 2, 7, 8, 9, 32).forEach { frameCount ->
            val input = ShortArray(frameCount * 2) { index ->
                (index * 173 - 900).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            val processor = configuredLimiter()
            val output = processChunks(processor, input, intArrayOf(1, 2, 3))

            assertEquals("Frame count changed for $frameCount input frames",
                input.size, output.size)
            assertArrayEquals("Quiet stream must remain bit-exact for $frameCount frames",
                input, output)
            assertTrue("End of stream must drain all queued look-ahead frames", processor.isEnded)
        }
    }

    @Test
    fun endOfStreamPreservesOutputAlreadyQueuedButNotYetRead() {
        val input = ShortArray(64 * 2) { index ->
            val frame = index / 2
            (30_000.0 * sin(
                2.0 * PI * 0.237 * frame +
                    if (index % 2 == 0) 0.21 else 0.93
            )).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }

        val reference = processChunks(
            configuredLimiter(),
            input,
            intArrayOf(64)
        )

        val processor = configuredLimiter()
        // Deliberately do not call getOutput() between queueInput() and EOS.
        processor.queueInput(directBuffer(input))
        processor.queueEndOfStream()
        val actual = readShorts(processor.getOutput()).toShortArray()

        assertArrayEquals("EOS must preserve pre-existing output plus the delayed tail", reference, actual)
        assertTrue(processor.isEnded)
    }

    @Test
    fun disablingLimiterDrainsPendingOriginalFramesBeforeBitExactPassthrough() {
        val processor = configuredLimiter()
        val original = shortArrayOf(
            1_000, -1_000, 2_000, -2_000, 3_000, -3_000, 4_000, -4_000
        )
        processor.queueInput(directBuffer(original.copyOfRange(0, 8)))
        val initialOutput = processor.getOutput()
        assertFalse(initialOutput.hasRemaining())

        processor.setEnabled(false)
        val following = shortArrayOf(5_000, -5_000, 6_000, -6_000)
        processor.queueInput(directBuffer(following))
        val drained = readShorts(processor.getOutput())

        assertArrayEquals(original + following, drained.toShortArray())
        processor.queueEndOfStream()
        assertTrue(processor.isEnded)
    }

    @Test
    fun unsupportedFormatsAreNotAdvertisedForProcessing() {
        val unsupported = listOf(
            AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT),
            AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT),
            AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT),
            AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT)
        )

        unsupported.forEach { format ->
            val processor = TruePeakLimiterAudioProcessor()
            assertEquals(AudioProcessor.AudioFormat.NOT_SET, processor.configure(format))
            assertFalse(processor.supportsCurrentPcmFormat)
        }
    }

    @Test
    fun isolatedTransientsAcrossBufferAndStreamBoundariesStayBelowTruePeakCeiling() {
        val totalFrames = 2_048
        val transientFrames = intArrayOf(0, 1, 7, 8, 9, 127, 1_024, 2_038, 2_047)
        val input = ShortArray(totalFrames * 2)

        transientFrames.forEachIndexed { index, frame ->
            val amplitude = if (index % 2 == 0) 32_700 else 32_500
            input[frame * 2] = (if (index % 2 == 0) amplitude else -amplitude).toShort()
            input[frame * 2 + 1] = (if (index % 3 == 0) -amplitude else amplitude).toShort()
        }

        val chunkPatterns = listOf(
            intArrayOf(1),
            intArrayOf(3),
            intArrayOf(8),
            intArrayOf(17),
            intArrayOf(64)
        )
        var referenceOutput: ShortArray? = null

        chunkPatterns.forEach { pattern ->
            val processor = configuredLimiter()
            val output = processChunks(processor, input, pattern)
            val reading = measureTruePeak(output)

            assertEquals("Transient fixture frame count changed", input.size, output.size)
            assertTrue(
                "Transient fixture must trigger actual gain reduction",
                processor.maximumGainReductionDb > 0f
            )
            assertTrue(
                "Transient fixture sample peak exceeded the limiter ceiling: ${reading.samplePeak}",
                reading.samplePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
            )
            assertTrue(
                "Transient fixture true peak exceeded the limiter ceiling: ${reading.truePeak}",
                reading.truePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
            )

            referenceOutput?.let { reference ->
                assertArrayEquals("Transient output changed with chunk size", reference, output)
            } ?: run {
                referenceOutput = output
            }
        }

        val crossCheckSixteenTimes = measureSixteenTimesWindowedSincPeak(
            requireNotNull(referenceOutput) { "Transient fixture did not produce output." }
        )
        assertTrue(
            "Transient fixture 16x/32-tap estimate must remain finite and positive: $crossCheckSixteenTimes",
            crossCheckSixteenTimes.isFinite() && crossCheckSixteenTimes > 0f
        )
        assertTrue(
            "Transient fixture test-only 16x/32-tap estimate exceeded the nominal ceiling: $crossCheckSixteenTimes",
            crossCheckSixteenTimes <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
        )
    }

    @Test
    fun nearNyquistStereoMultitoneAtStreamTailStaysBelowTruePeakCeiling() {
        val frameCount = 8_192
        val sampleRateHz = 48_000
        val baseFrequencyHz = 22_184.935150620466
        val signalScale = 0.8472980774538462
        val input = ShortArray(frameCount * 2)

        repeat(frameCount) { frame ->
            val timeSeconds = frame.toDouble() / sampleRateHz
            val left = signalScale * (
                0.65 * sin(
                    2.0 * PI * baseFrequencyHz * timeSeconds + 6.198906168726214
                ) +
                    0.55 * sin(
                        2.0 * PI * (baseFrequencyHz + 200.0) * timeSeconds +
                            4.3730414295070394
                    )
                )
            val right = signalScale * (
                0.60 * sin(
                    2.0 * PI * baseFrequencyHz * timeSeconds + 5.963703640924377
                ) +
                    0.58 * sin(
                        2.0 * PI * (baseFrequencyHz - 200.0) * timeSeconds +
                            0.033195735871435254
                    )
                )
            input[frame * 2] = toPcm16(left)
            input[frame * 2 + 1] = toPcm16(right)
        }

        val processor = configuredLimiter()
        val output = processChunks(
            processor,
            input,
            intArrayOf(17, 5, 97, 3, 257, 1, 64)
        )
        val reading = measureTruePeak(output)
        val crossCheckSixteenTimes = measureSixteenTimesWindowedSincPeak(output)

        assertEquals("Near-Nyquist tail fixture must preserve frame count", input.size, output.size)
        assertTrue(
            "Near-Nyquist tail fixture must trigger gain reduction",
            processor.maximumGainReductionDb > 0f
        )
        assertTrue(
            "Near-Nyquist tail sample peak exceeded the limiter ceiling: ${reading.samplePeak}",
            reading.samplePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
        )
        assertTrue(
            "Near-Nyquist tail true peak exceeded the limiter ceiling: ${reading.truePeak}",
            reading.truePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
        )
        assertTrue(
            "Near-Nyquist tail test-only 16x/32-tap estimate must remain finite and positive: $crossCheckSixteenTimes",
            crossCheckSixteenTimes.isFinite() && crossCheckSixteenTimes > 0f
        )
        assertTrue(
            "Near-Nyquist tail test-only 16x/32-tap estimate exceeded the nominal ceiling: $crossCheckSixteenTimes",
            crossCheckSixteenTimes <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
        )
    }

    @Test
    fun nearNyquistMultitonePhaseSweepStaysBelowCeilingAcrossChunkPatterns() {
        val sampleRateHz = 48_000
        val frameCount = 8_192
        val phaseSeeds = intArrayOf(0, 1, 5, 9, 13, 17, 23, 31, 39, 47)
        val amplitudes = doubleArrayOf(0.38, 0.33, 0.24, 0.16)
        var worstSixteenTimesPeak = 0f

        phaseSeeds.forEach { seed ->
            val baseFrequencyHz = 16_600.0 + (seed * 137 % 7_000)
            val frequencies = doubleArrayOf(
                baseFrequencyHz,
                minOf(23_900.0, baseFrequencyHz + 80 + (seed * 37 % 260)),
                maxOf(15_000.0, baseFrequencyHz - 100 - (seed * 29 % 180)),
                minOf(23_800.0, baseFrequencyHz + 300 + (seed * 11 % 220))
            )
            val phases = DoubleArray(frequencies.size) { toneIndex ->
                (seed * 0.719 + toneIndex * 1.337) % (2.0 * PI)
            }
            val input = ShortArray(frameCount * 2)

            repeat(frameCount) { frame ->
                val timeSeconds = frame.toDouble() / sampleRateHz
                val left = frequencies.indices.sumOf { toneIndex ->
                    amplitudes[toneIndex] * sin(
                        2.0 * PI * frequencies[toneIndex] * timeSeconds + phases[toneIndex]
                    )
                }
                val right = frequencies.indices.sumOf { toneIndex ->
                    amplitudes[toneIndex] * sin(
                        2.0 * PI * frequencies[toneIndex] * timeSeconds +
                            phases[toneIndex] + 0.17 * (toneIndex + 1)
                    )
                }
                input[frame * 2] = toPcm16(left)
                input[frame * 2 + 1] = toPcm16(right)
            }

            val chunkPatterns = listOf(
                intArrayOf(frameCount),
                intArrayOf(17, 5, 97, 3, 257, 1, 64),
                intArrayOf(127, 31, 8, 3, 64, 5, 1)
            )
            var referenceOutput: ShortArray? = null

            chunkPatterns.forEachIndexed { patternIndex, chunkPattern ->
                val processor = configuredLimiter()
                val output = processChunks(processor, input, chunkPattern)
                val reading = measureTruePeak(output)

                assertEquals(
                    "Phase seed $seed changed the stream frame count for chunk pattern $patternIndex",
                    input.size,
                    output.size
                )
                assertTrue(
                    "Phase seed $seed did not exercise limiter gain reduction for chunk pattern $patternIndex",
                    processor.maximumGainReductionDb > 0f
                )
                assertTrue(
                    "Phase seed $seed sample peak exceeded the limiter ceiling for chunk pattern $patternIndex: ${reading.samplePeak}",
                    reading.samplePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
                )
                assertTrue(
                    "Phase seed $seed true peak exceeded the limiter ceiling for chunk pattern $patternIndex: ${reading.truePeak}",
                    reading.truePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
                )

                referenceOutput?.let { reference ->
                    assertArrayEquals(
                        "Phase seed $seed output changed with chunk pattern $patternIndex",
                        reference,
                        output
                    )
                } ?: run {
                    referenceOutput = output
                }
            }

            // The output is asserted bit-identical across the three chunk layouts;
            // measure its independent 16x estimate once per deterministic phase seed.
            val crossCheckSixteenTimes = measureSixteenTimesWindowedSincPeak(
                requireNotNull(referenceOutput) { "Phase seed $seed did not produce output." }
            )
            worstSixteenTimesPeak = maxOf(worstSixteenTimesPeak, crossCheckSixteenTimes)
            assertTrue(
                "Phase seed $seed test-only 16x/32-tap estimate must remain finite and positive: $crossCheckSixteenTimes",
                crossCheckSixteenTimes.isFinite() && crossCheckSixteenTimes > 0f
            )
            assertTrue(
                "Phase seed $seed test-only 16x/32-tap estimate exceeded the nominal ceiling: $crossCheckSixteenTimes",
                crossCheckSixteenTimes <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
            )
        }
        System.out.println("NEAR_NYQUIST_PHASE_SWEEP_WORST_16X=$worstSixteenTimesPeak")
    }

    @Test
    fun broadbandStereoNoiseStressRemainsBoundedAcrossChunkPatterns() {
        val frameCount = 8_192
        val amplitude = 23_500
        val seeds = intArrayOf(1, 17, 20_261_221)

        seeds.forEach { seed ->
            // java.util.Random has a stable specified sequence for deterministic CI fixtures.
            val random = java.util.Random(seed.toLong())
            val input = ShortArray(frameCount * 2) {
                (random.nextInt(amplitude * 2 + 1) - amplitude).toShort()
            }
            val chunkPatterns = listOf(
                intArrayOf(frameCount),
                intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
            )
            var referenceOutput: ShortArray? = null

            chunkPatterns.forEachIndexed { patternIndex, chunkPattern ->
                val processor = configuredLimiter()
                val output = processChunks(processor, input, chunkPattern)
                val reading = measureTruePeak(output)

                assertEquals(
                    "Broadband seed $seed changed the stream frame count for chunk pattern $patternIndex",
                    input.size,
                    output.size
                )
                assertTrue(
                    "Broadband seed $seed did not exercise meaningful gain reduction: " +
                        processor.maximumGainReductionDb,
                    processor.maximumGainReductionDb > 1f
                )
                assertTrue(
                    "Broadband seed $seed sample peak exceeded the limiter ceiling: " + reading.samplePeak,
                    reading.samplePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
                )
                assertTrue(
                    "Broadband seed $seed true peak exceeded the limiter ceiling: " + reading.truePeak,
                    reading.truePeak <= TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING + 0.0015f
                )

                referenceOutput?.let { reference ->
                    assertArrayEquals(
                        "Broadband seed $seed output changed with chunk pattern $patternIndex",
                        reference,
                        output
                    )
                } ?: run {
                    referenceOutput = output
                }
            }
        }
    }

    @Test
    fun bandLimitedStereoNoiseStressRemainsBoundedAcrossSpectralBandsAndCorrelationModes() {
        val frameCount = 4_096
        data class Scenario(
            val name: String,
            val lowFrequencyHz: Double,
            val highFrequencyHz: Double,
            val correlation: Double,
            val seed: Int
        )
        val scenarios = listOf(
            Scenario("low-band-correlated", 60.0, 600.0, 0.90, 101),
            Scenario("mid-band-uncorrelated", 500.0, 6_000.0, 0.0, 211),
            Scenario("presence-band-wide", 3_000.0, 12_000.0, 0.65, 307),
            Scenario("high-band-inverted", 10_000.0, 23_000.0, -0.80, 401),
            Scenario("near-nyquist-uncorrelated", 17_000.0, 23_500.0, 0.0, 503)
        )
        val ceiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        var worstSixteenTimesPeak = 0f

        scenarios.forEach { scenario ->
            val input = bandLimitedStereoNoiseFixture(
                frameCount = frameCount,
                seed = scenario.seed,
                lowFrequencyHz = scenario.lowFrequencyHz,
                highFrequencyHz = scenario.highFrequencyHz,
                correlation = scenario.correlation
            )
            val inputReading = measureTruePeak(input)
            assertTrue(
                "${scenario.name}: generated fixture must reach the stress level: ${inputReading.samplePeak}",
                inputReading.samplePeak >= 0.97f
            )

            val chunkPatterns = listOf(
                intArrayOf(frameCount),
                intArrayOf(1, 7, 13, 29, 3, 64, 5, 127),
                intArrayOf(31, 127, 8, 3, 257, 5, 64)
            )
            var referenceOutput: ShortArray? = null

            chunkPatterns.forEachIndexed { patternIndex, chunkPattern ->
                val processor = configuredLimiter()
                val output = processChunks(processor, input, chunkPattern)
                val reading = measureTruePeak(output)

                assertEquals(
                    "${scenario.name}: frame count changed for chunk pattern $patternIndex",
                    input.size,
                    output.size
                )
                assertTrue(
                    "${scenario.name}: limiter did not exercise measurable gain reduction",
                    processor.maximumGainReductionDb > 0.1f
                )
                assertTrue(
                    "${scenario.name}: output sample peak exceeded nominal ceiling: ${reading.samplePeak}",
                    reading.samplePeak <= ceiling + 0.0015f
                )
                assertTrue(
                    "${scenario.name}: internal 4x estimate exceeded nominal ceiling: ${reading.truePeak}",
                    reading.truePeak <= ceiling + 0.0015f
                )

                referenceOutput?.let { reference ->
                    assertArrayEquals(
                        "${scenario.name}: output changed with chunk pattern $patternIndex",
                        reference,
                        output
                    )
                } ?: run {
                    referenceOutput = output
                }
            }

            // Every chunk layout is already proven bit-identical above.
            // Cross-check one exact output per scenario with the independent test-only estimator.
            val crossCheckSixteenTimes = measureSixteenTimesWindowedSincPeak(
                requireNotNull(referenceOutput) {
                    "${scenario.name}: no limiter output was generated."
                }
            )
            worstSixteenTimesPeak = maxOf(worstSixteenTimesPeak, crossCheckSixteenTimes)
            assertTrue(
                "${scenario.name}: test-only 16x/32-tap estimate must be finite and positive: $crossCheckSixteenTimes",
                crossCheckSixteenTimes.isFinite() && crossCheckSixteenTimes > 0f
            )
            assertTrue(
                "${scenario.name}: test-only 16x/32-tap estimate exceeded nominal ceiling: $crossCheckSixteenTimes",
                crossCheckSixteenTimes <= ceiling + 0.0015f
            )
            System.out.println(
                "TRUE_PEAK_BAND_NOISE scenario=${scenario.name} " +
                    "band=${scenario.lowFrequencyHz}-${scenario.highFrequencyHz}Hz " +
                    "correlation=${scenario.correlation} seed=${scenario.seed} " +
                    "input4x=${inputReading.truePeak} output16xTestOnly=$crossCheckSixteenTimes"
            )
        }
        System.out.println("TRUE_PEAK_BAND_NOISE_WORST_16X=$worstSixteenTimesPeak ceiling=$ceiling")
    }

    @Test
    fun sixteenTimesWindowedSincCrossCheckIncludesBothStreamBoundaries() {
        val boundaryPattern = doubleArrayOf(
            1.0, 0.5143, 0.4165, -0.1871, -0.7613, 0.4662, 0.7393, 0.1973,
            0.0037, 0.4235, -0.5253, 0.1339, 0.2095, -0.3901, -0.0179, -0.5194,
            -0.0110, 0.5694, 0.3616, -0.0323, 0.3101, -0.4577, -0.7071, 0.1485,
            -0.4350, -0.2277, 0.4811, -0.9181, 0.1653, -0.8556, 0.5903, -0.4126
        )
        val frameCount = 128
        val startBoundary = ShortArray(frameCount * 2)
        val endBoundary = ShortArray(frameCount * 2)

        boundaryPattern.forEachIndexed { index, value ->
            startBoundary[index * 2] = toPcm16(value)
            val reversedIndex = boundaryPattern.lastIndex - index
            endBoundary[(frameCount - boundaryPattern.size + index) * 2] =
                toPcm16(boundaryPattern[reversedIndex])
        }

        val startSamplePeak = measureTruePeak(startBoundary).samplePeak
        val endSamplePeak = measureTruePeak(endBoundary).samplePeak
        val startCrossCheck = measureSixteenTimesWindowedSincPeak(startBoundary)
        val endCrossCheck = measureSixteenTimesWindowedSincPeak(endBoundary)

        assertTrue(
            "The 16x cross-check must include the fractional peak immediately after stream start: " +
                "estimate=$startCrossCheck samplePeak=$startSamplePeak",
            startCrossCheck > startSamplePeak * 1.02f
        )
        assertTrue(
            "The 16x cross-check must include the fractional peak immediately before stream end: " +
                "estimate=$endCrossCheck samplePeak=$endSamplePeak",
            endCrossCheck > endSamplePeak * 1.02f
        )
    }

    @Test
    fun testOnlyGuardSweepFindsFirstCandidateWithinSixteenTimesEstimateCeiling() {
        val frameCount = 8_192
        val amplitude = 23_500
        val seeds = intArrayOf(1, 17, 20_261_221)
        // Relative to the nominal 0.92 ceiling. The current experimental default is 0.89.
        // Candidate factors are test-only characterization, not proposed release settings.
        val guardFactors = floatArrayOf(
            0.99f, 0.975f, 0.965f, 0.95f, 0.93f, 0.92f,
            0.91f, 0.90875f, 0.9075f, 0.905f, 0.90f, 0.895f, 0.89f, 0.88f
        )
        val chunkPatterns = listOf(
            intArrayOf(frameCount),
            intArrayOf(1, 7, 13, 29, 3, 64, 5, 127)
        )
        val nominalCeiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        val ceilingTolerance = 0.0015f
        val worstPeakByGuard = FloatArray(guardFactors.size)

        seeds.forEach { seed ->
            val random = java.util.Random(seed.toLong())
            val input = ShortArray(frameCount * 2) {
                (random.nextInt(amplitude * 2 + 1) - amplitude).toShort()
            }
            var previousPeak = Float.POSITIVE_INFINITY
            var firstPassingFactor: Float? = null
            var firstPassingPeak = Float.NaN

            guardFactors.forEachIndexed { guardIndex, guardFactor ->
                val wholeProcessor = configuredLimiter(guardFactor = guardFactor)
                val fragmentedProcessor = configuredLimiter(guardFactor = guardFactor)
                val wholeOutput = processChunks(wholeProcessor, input, chunkPatterns[0])
                val fragmentedOutput = processChunks(fragmentedProcessor, input, chunkPatterns[1])
                assertArrayEquals(
                    "Seed $seed output changed with chunk layout at guard factor $guardFactor",
                    wholeOutput,
                    fragmentedOutput
                )
                assertEquals(
                    "Seed $seed frame count changed at guard factor $guardFactor",
                    input.size,
                    wholeOutput.size
                )
                assertTrue(
                    "Seed $seed whole-buffer processing did not exercise gain reduction at $guardFactor",
                    wholeProcessor.maximumGainReductionDb > 1f
                )
                assertTrue(
                    "Seed $seed fragmented processing did not exercise gain reduction at $guardFactor",
                    fragmentedProcessor.maximumGainReductionDb > 1f
                )

                val wholeEstimate = measureSixteenTimesWindowedSincPeak(wholeOutput)
                val fragmentedEstimate = measureSixteenTimesWindowedSincPeak(fragmentedOutput)
                val independentEstimate = maxOf(wholeEstimate, fragmentedEstimate)

                assertTrue(
                    "A more conservative 4x target should not raise the 16x estimate: " +
                        "seed=$seed guard=$guardFactor estimate=$independentEstimate previous=$previousPeak",
                    independentEstimate <= previousPeak + 0.002f
                )

                previousPeak = independentEstimate
                worstPeakByGuard[guardIndex] =
                    maxOf(worstPeakByGuard[guardIndex], independentEstimate)

                if (firstPassingFactor == null &&
                    independentEstimate <= nominalCeiling + ceilingTolerance
                ) {
                    firstPassingFactor = guardFactor
                    firstPassingPeak = independentEstimate
                }

                System.out.println(
                    "OS_ULTRA_GUARD_SWEEP seed=$seed factor=$guardFactor " +
                        "target=${nominalCeiling * guardFactor} " +
                        "whole16x=$wholeEstimate fragmented16x=$fragmentedEstimate " +
                        "worst16x=$independentEstimate " +
                        "gainReductionDb=${maxOf(wholeProcessor.maximumGainReductionDb, fragmentedProcessor.maximumGainReductionDb)}"
                )
            }

            assertTrue(
                "No tested guard factor reached the nominal 16x estimate ceiling for seed $seed; " +
                    "strictest=${guardFactors.last()} finalPeak=$previousPeak ceiling=$nominalCeiling",
                firstPassingFactor != null
            )
            System.out.println(
                "OS_ULTRA_GUARD_SWEEP_FIRST_PASS seed=$seed " +
                    "factor=$firstPassingFactor peak=$firstPassingPeak"
            )
        }

        System.out.println(
            "OS_ULTRA_GUARD_SWEEP_WORST " +
                guardFactors.indices.joinToString { index ->
                    "${guardFactors[index]}:${worstPeakByGuard[index]}"
                }
        )
    }

    @Test
    fun defaultGuardKeepsBroadbandStressBelowNominalCeilingInSixteenTimesReference() {
        val frameCount = 8_192
        val amplitude = 23_500
        val seeds = intArrayOf(1, 17, 20_261_221)
        val chunkPatterns = listOf(intArrayOf(frameCount), intArrayOf(1, 7, 13, 29, 3, 64, 5, 127))
        val ceiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        var worstObservedPeak = 0f
        seeds.forEach { seed ->
            val random = java.util.Random(seed.toLong())
            val input = ShortArray(frameCount * 2) { (random.nextInt(amplitude * 2 + 1) - amplitude).toShort() }
            var referenceOutput: ShortArray? = null
            chunkPatterns.forEachIndexed { patternIndex, chunkPattern ->
                val processor = configuredLimiter()
                val output = processChunks(processor, input, chunkPattern)
                val internalFourTimes = measureTruePeak(output)
                val crossCheckSixteenTimes = measureSixteenTimesWindowedSincPeak(output)
                worstObservedPeak = maxOf(worstObservedPeak, crossCheckSixteenTimes)
                assertEquals("Seed $seed changed frame count for chunk pattern $patternIndex", input.size, output.size)
                assertTrue("Seed $seed must exercise limiter gain reduction", processor.maximumGainReductionDb > 1f)
                assertTrue("Seed $seed 4x sample peak exceeded the nominal ceiling: ${internalFourTimes.samplePeak}",
                    internalFourTimes.samplePeak <= ceiling + 0.0015f)
                assertTrue("Seed $seed 4x FIR true peak exceeded the nominal ceiling: ${internalFourTimes.truePeak}",
                    internalFourTimes.truePeak <= ceiling + 0.0015f)
                assertTrue("Seed $seed test-only 16x/32-tap estimate exceeded the nominal ceiling: $crossCheckSixteenTimes",
                    crossCheckSixteenTimes <= ceiling + 0.0015f)
                referenceOutput?.let { assertArrayEquals("Seed $seed output changed with chunk pattern $patternIndex", it, output) }
                    ?: run { referenceOutput = output }
            }
        }
        System.out.println("TRUE_PEAK_GUARD_089_BROADBAND_WORST_16X=$worstObservedPeak ceiling=$ceiling")
    }

    @Test
    fun legacyOnePercentGuardCanExceedNominalCeilingInSixteenTimesReference() {
        val frameCount = 8_192
        val amplitude = 23_500
        val seeds = intArrayOf(1, 17, 20_261_221)
        val legacyGuardFactor = 0.99f
        val chunkPatterns = listOf(intArrayOf(frameCount), intArrayOf(1, 7, 13, 29, 3, 64, 5, 127))
        val ceiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        var observedOvershoot = false
        seeds.forEach { seed ->
            val random = java.util.Random(seed.toLong())
            val input = ShortArray(frameCount * 2) { (random.nextInt(amplitude * 2 + 1) - amplitude).toShort() }
            chunkPatterns.forEachIndexed { patternIndex, chunkPattern ->
                val processor = configuredLimiter(guardFactor = legacyGuardFactor)
                val output = processChunks(processor, input, chunkPattern)
                val internalFourTimes = measureTruePeak(output)
                val crossCheckSixteenTimes = measureSixteenTimesWindowedSincPeak(output)
                assertEquals("Legacy guard seed $seed changed frame count for pattern $patternIndex", input.size, output.size)
                assertTrue("Legacy guard seed $seed must exercise gain reduction", processor.maximumGainReductionDb > 1f)
                assertTrue("Legacy 4x detector sample peak exceeded its ceiling", internalFourTimes.samplePeak <= ceiling + 0.0015f)
                assertTrue("Legacy 4x detector reading exceeded its ceiling", internalFourTimes.truePeak <= ceiling + 0.0015f)
                if (crossCheckSixteenTimes > ceiling * 1.01f) observedOvershoot = true
            }
        }
        assertTrue("The legacy 1% reserve must remain covered by a regression showing its known under-read", observedOvershoot)
    }

    @Test
    fun releaseRecoversSmoothlyAfterLoudProgrammeWithoutAbruptGainJump() {
        val sampleRateHz = 48_000
        val loudFrames = sampleRateHz / 100 // 10 ms attack fixture.
        val quietFrames = sampleRateHz / 4 // 250 ms release observation.
        val frameCount = loudFrames + quietFrames
        val input = ShortArray(frameCount * 2)

        repeat(frameCount) { frame ->
            val amplitude = if (frame < loudFrames) 0.999 else 0.12
            val phase = 2.0 * PI * 1_000.0 * frame / sampleRateHz
            input[frame * 2] = toPcm16(amplitude * sin(phase + 0.2))
            input[frame * 2 + 1] = toPcm16(amplitude * sin(phase + 0.8))
        }

        val processor = configuredLimiter()
        val output = processChunks(
            processor,
            input,
            intArrayOf(137, 1, 43, 509, 11, 2, 1_024)
        )

        assertEquals("Release fixture must preserve the complete stream", input.size, output.size)
        assertTrue(
            "The loud opening must trigger measurable limiting",
            processor.maximumGainReductionDb > 0.5f
        )

        fun windowRms(startFrame: Int, windowFrames: Int): Double {
            var sumSquares = 0.0
            for (frame in startFrame until startFrame + windowFrames) {
                val left = output[frame * 2].toDouble() / 32_768.0
                val right = output[frame * 2 + 1].toDouble() / 32_768.0
                sumSquares += left * left + right * right
            }
            return sqrt(sumSquares / (windowFrames * 2))
        }

        // Each 960-frame window contains exactly 20 cycles of the 1 kHz tail.
        val windowFrames = 960
        val earlyRms = windowRms(loudFrames + 480, windowFrames)
        val middleRms = windowRms(loudFrames + 4_800, windowFrames)
        val lateRms = windowRms(loudFrames + 9_600, windowFrames)
        val unprocessedTailRms = 0.12 / sqrt(2.0)

        assertTrue(
            "Release should recover gradually after the loud section: early=$earlyRms middle=$middleRms",
            middleRms > earlyRms * 1.02
        )
        assertTrue(
            "Release should continue recovering without a hard gain jump: middle=$middleRms late=$lateRms",
            lateRms > middleRms * 1.01
        )
        assertTrue(
            "The 200 ms release window should be close to the original quiet-tail level: late=$lateRms",
            lateRms > unprocessedTailRms * 0.97
        )
        assertTrue(
            "Release must not overshoot the quiet-tail level: late=$lateRms",
            lateRms <= unprocessedTailRms * 1.005
        )
    }

    @Test
    fun programmeLikeMultibandTransientProgrammeIsChunkInvariant() {
        val frameCount = 16_384
        val seeds = intArrayOf(3, 11, 29)
        val chunkPatterns = listOf(
            intArrayOf(frameCount),
            intArrayOf(1, 7, 31, 3, 127, 8, 257, 5)
        )
        val nominalCeiling = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING
        val ceilingTolerance = 0.0015f

        seeds.forEach { seed ->
            val input = programmeLikeStressFixture(frameCount, seed)
            val inputReading = measureTruePeak(input)
            assertTrue(
                "Programme-like seed $seed must contain near-full-scale content: ${inputReading.samplePeak}",
                inputReading.samplePeak >= 0.97f
            )

            var referenceOutput: ShortArray? = null
            chunkPatterns.forEachIndexed { patternIndex, chunkPattern ->
                val processor = configuredLimiter()
                val output = processChunks(processor, input, chunkPattern)
                val internalFourTimes = measureTruePeak(output)
                val crossCheckSixteenTimes = measureSixteenTimesWindowedSincPeak(output)

                assertEquals(
                    "Programme-like seed $seed changed frame count for chunk pattern $patternIndex",
                    input.size,
                    output.size
                )
                assertEquals(
                    "Programme-like seed $seed processor frame accounting changed",
                    frameCount.toLong(),
                    processor.processedFrameCount
                )
                assertTrue(
                    "Programme-like seed $seed must exercise limiter gain reduction",
                    processor.maximumGainReductionDb > 0f
                )
                assertTrue(
                    "Programme-like seed $seed 4x sample peak exceeded the nominal ceiling: " +
                        internalFourTimes.samplePeak,
                    internalFourTimes.samplePeak <= nominalCeiling + ceilingTolerance
                )
                assertTrue(
                    "Programme-like seed $seed 16x cross-check must remain finite and positive",
                    crossCheckSixteenTimes.isFinite() && crossCheckSixteenTimes > 0f
                )
                assertTrue(
                    "Programme-like seed $seed 16x estimate must include at least the sample peak",
                    crossCheckSixteenTimes + 0.0001f >= internalFourTimes.samplePeak
                )
                assertTrue(
                    "Programme-like seed $seed test-only 16x/32-tap estimate exceeded the nominal ceiling: $crossCheckSixteenTimes",
                    crossCheckSixteenTimes <= nominalCeiling + ceilingTolerance
                )

                System.out.println(
                    "OS_ULTRA_PROGRAMME_STRESS seed=$seed chunks=$patternIndex " +
                        "input4x=${inputReading.truePeak} output4x=${internalFourTimes.truePeak} " +
                        "output16xTestOnly=$crossCheckSixteenTimes " +
                        "estimateGap=${crossCheckSixteenTimes - internalFourTimes.truePeak} " +
                        "gainReductionDb=${processor.maximumGainReductionDb}"
                )

                referenceOutput?.let { reference ->
                    assertArrayEquals(
                        "Programme-like seed $seed output changed with chunk pattern $patternIndex",
                        reference,
                        output
                    )
                } ?: run {
                    referenceOutput = output
                }
            }
        }
    }

    @Test
    fun flushResetsDetectorGainAndBufferedFramesForTheNextStream() {
        val source = ShortArray(257 * 2) { index ->
            val frame = index / 2
            (30_000.0 * sin(2.0 * PI * 0.243 * frame + if (index % 2 == 0) 0.2 else 0.8))
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }

        val processor = configuredLimiter()
        processChunks(processor, source, intArrayOf(3, 17, 1))
        processor.flush()
        assertEquals(0f, processor.maximumGainReductionDb, 0f)
        assertEquals(0L, processor.processedFrameCount)

        val afterFlush = processChunks(processor, source, intArrayOf(1, 7, 19))
        val fresh = processChunks(configuredLimiter(), source, intArrayOf(257))
        assertArrayEquals(fresh, afterFlush)
    }

    /**
     * Deterministic programme-like stress material: multi-band content, slow
     * level modulation, asymmetric stereo phases/frequencies and short HF bursts.
     * This is synthetic test material, not a music sample or a perceptual reference.
     */
    private fun programmeLikeStressFixture(frameCount: Int, seed: Int): ShortArray {
        val sampleRateHz = 48_000.0
        val unscaled = DoubleArray(frameCount * 2)
        var maximumSample = 0.0
        val seedPhase = seed * 0.137
        val burstCenters = intArrayOf(2_048, 6_144, 10_240, 14_336)

        repeat(frameCount) { frame ->
            val timeSeconds = frame / sampleRateHz
            val envelope = 0.76 +
                0.13 * sin(2.0 * PI * 1.7 * timeSeconds + seedPhase) +
                0.04 * sin(2.0 * PI * 0.37 * timeSeconds + seedPhase * 0.5)

            val leftBed = envelope * (
                0.10 * sin(2.0 * PI * 73.0 * timeSeconds + seedPhase) +
                    0.12 * sin(2.0 * PI * 261.0 * timeSeconds + 0.31 + seedPhase) +
                    0.11 * sin(2.0 * PI * 997.0 * timeSeconds + 1.13) +
                    0.10 * sin(2.0 * PI * 3_700.0 * timeSeconds + 0.77 + seedPhase) +
                    0.13 * sin(2.0 * PI * 8_100.0 * timeSeconds + 2.07) +
                    0.14 * sin(2.0 * PI * 15_600.0 * timeSeconds + 1.71 + seedPhase) +
                    0.12 * sin(2.0 * PI * (20_300.0 + seed * 7.0) * timeSeconds + 0.49)
                )
            val rightBed = (envelope * 0.97) * (
                0.11 * sin(2.0 * PI * 79.0 * timeSeconds + 0.43 + seedPhase) +
                    0.10 * sin(2.0 * PI * 277.0 * timeSeconds + 1.29) +
                    0.13 * sin(2.0 * PI * 1_103.0 * timeSeconds + 0.62 + seedPhase) +
                    0.09 * sin(2.0 * PI * 3_900.0 * timeSeconds + 2.11) +
                    0.12 * sin(2.0 * PI * 8_500.0 * timeSeconds + 0.27 + seedPhase) +
                    0.13 * sin(2.0 * PI * 15_200.0 * timeSeconds + 2.41) +
                    0.13 * sin(2.0 * PI * (20_700.0 - seed * 5.0) * timeSeconds + 1.03)
                )

            var transientLeft = 0.0
            var transientRight = 0.0
            burstCenters.forEachIndexed { burstIndex, center ->
                val distance = (frame - center).toDouble() / 11.0
                val burstEnvelope = exp(-0.5 * distance * distance)
                transientLeft += 0.27 * burstEnvelope * sin(
                    2.0 * PI * (21_100.0 + burstIndex * 173.0) * timeSeconds + seedPhase
                )
                transientRight += 0.25 * burstEnvelope * sin(
                    2.0 * PI * (21_700.0 - burstIndex * 137.0) * timeSeconds + 0.7 + seedPhase
                )
            }

            val left = leftBed + transientLeft
            val right = rightBed + transientRight
            unscaled[frame * 2] = left
            unscaled[frame * 2 + 1] = right
            maximumSample = maxOf(maximumSample, kotlin.math.abs(left), kotlin.math.abs(right))
        }

        val normalization = if (maximumSample > 0.0) 0.985 / maximumSample else 1.0
        return ShortArray(unscaled.size) { index ->
            toPcm16(unscaled[index] * normalization)
        }
    }

    /**
     * Deterministic band-limited multitone-noise stress material. Shared and
     * independent tone banks provide repeatable inter-channel correlation
     * modes without relying on platform-specific random-number generators.
     *
     * This is synthetic corpus coverage, not a perceptual or standards reference.
     */
    private fun bandLimitedStereoNoiseFixture(
        frameCount: Int,
        seed: Int,
        lowFrequencyHz: Double,
        highFrequencyHz: Double,
        correlation: Double
    ): ShortArray {
        require(frameCount > 0)
        require(lowFrequencyHz > 0.0 && highFrequencyHz > lowFrequencyHz)
        require(highFrequencyHz < 24_000.0)
        require(correlation in -1.0..1.0)

        val random = java.util.Random(seed.toLong())
        fun createToneBank(): List<Tone> = List(24) {
            Tone(
                frequencyHz = lowFrequencyHz +
                    random.nextDouble() * (highFrequencyHz - lowFrequencyHz),
                amplitude = 0.4 + random.nextDouble() * 0.6,
                phaseRadians = random.nextDouble() * 2.0 * PI
            )
        }

        val shared = createToneBank()
        val leftIndependent = createToneBank()
        val rightIndependent = createToneBank()
        val sharedWeight = kotlin.math.sqrt(kotlin.math.abs(correlation))
        val independentWeight = kotlin.math.sqrt(1.0 - kotlin.math.abs(correlation))
        val rightPolarity = if (correlation < 0.0) -1.0 else 1.0
        val unscaled = DoubleArray(frameCount * 2)
        var maximumSample = 0.0

        fun render(tones: List<Tone>, timeSeconds: Double): Double =
            tones.sumOf { tone ->
                tone.amplitude * sin(
                    2.0 * PI * tone.frequencyHz * timeSeconds + tone.phaseRadians
                )
            }

        repeat(frameCount) { frame ->
            val timeSeconds = frame / 48_000.0
            val sharedValue = render(shared, timeSeconds)
            val left = sharedWeight * sharedValue +
                independentWeight * render(leftIndependent, timeSeconds)
            val right = rightPolarity * sharedWeight * sharedValue +
                independentWeight * render(rightIndependent, timeSeconds)
            unscaled[frame * 2] = left
            unscaled[frame * 2 + 1] = right
            maximumSample = maxOf(maximumSample, kotlin.math.abs(left), kotlin.math.abs(right))
        }

        val normalization = if (maximumSample > 0.0) 0.985 / maximumSample else 1.0
        return ShortArray(unscaled.size) { index ->
            toPcm16(unscaled[index] * normalization)
        }
    }

    private fun configuredLimiter(
        truePeakCeiling: Float = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_CEILING,
        guardFactor: Float = TruePeakLimiterAudioProcessor.DEFAULT_TRUE_PEAK_GUARD_FACTOR,
        detectorWindowFirstOffset: Int =
            TruePeakLimiterAudioProcessor.DEFAULT_DETECTOR_WINDOW_FIRST_OFFSET,
        detectorWindowLastOffset: Int =
            TruePeakLimiterAudioProcessor.DEFAULT_DETECTOR_WINDOW_LAST_OFFSET,
        forceInternalWindow: Boolean = false
    ): TruePeakLimiterAudioProcessor {
        val useInternalWindow = forceInternalWindow ||
            detectorWindowFirstOffset != TruePeakLimiterAudioProcessor.DEFAULT_DETECTOR_WINDOW_FIRST_OFFSET ||
            detectorWindowLastOffset != TruePeakLimiterAudioProcessor.DEFAULT_DETECTOR_WINDOW_LAST_OFFSET
        val processor = if (useInternalWindow) {
            TruePeakLimiterAudioProcessor(
                truePeakCeiling = truePeakCeiling,
                releaseMs = TruePeakLimiterAudioProcessor.DEFAULT_RELEASE_MS,
                initiallyEnabled = true,
                truePeakGuardFactor = guardFactor,
                detectorWindowFirstOffset = detectorWindowFirstOffset,
                detectorWindowLastOffset = detectorWindowLastOffset
            )
        } else {
            TruePeakLimiterAudioProcessor(
                truePeakCeiling = truePeakCeiling,
                truePeakGuardFactor = guardFactor
            )
        }
        assertEquals(
            AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT),
            processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        )
        processor.flush()
        return processor
    }

    private fun renderEqualizerAndOsUltra(
        fixture: Fixture,
        scene: EqStressScene,
        outputProfile: OsUltraOutputProfile,
        chunkPattern: IntArray,
        frameCount: Int
    ): ShortArray {
        val sampleRateHz = 48_000
        val audioFormat = AudioProcessor.AudioFormat(
            sampleRateHz,
            TruePeakLimiterAudioProcessor.CHANNEL_COUNT,
            C.ENCODING_PCM_16BIT
        )
        val equalizer = TenBandEqualizerProcessor().apply {
            setAutoHeadroomEnabled(scene.autoHeadroomEnabled)
            scene.gainsDb.forEachIndexed { index, gain -> setBandGainDb(index, gain) }
            setBassDb(scene.bassDb)
            setVocalDb(scene.vocalDb)
            setTrebleDb(scene.trebleDb)
            scene.parametricFilters.forEachIndexed { index, filter ->
                setParametricFilter(index, filter)
            }
        }
        val configuredEq = equalizer.configure(audioFormat)
        assertEquals(sampleRateHz, configuredEq.sampleRate)
        assertEquals(TruePeakLimiterAudioProcessor.CHANNEL_COUNT, configuredEq.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, configuredEq.encoding)
        equalizer.flush()

        val spatial = OsVirtualSurroundProcessor().apply {
            setEnabled(true)
            setIntensityPercent(100f)
            setOutputProfile(outputProfile)
        }
        val configuredSpatial = spatial.configure(audioFormat)
        assertEquals(sampleRateHz, configuredSpatial.sampleRate)
        assertEquals(TruePeakLimiterAudioProcessor.CHANNEL_COUNT, configuredSpatial.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, configuredSpatial.encoding)
        spatial.flush()

        val result = ArrayList<Short>(frameCount * TruePeakLimiterAudioProcessor.CHANNEL_COUNT)
        var frameOffset = 0
        var patternOffset = 0
        while (frameOffset < frameCount) {
            val blockFrames = minOf(
                chunkPattern[patternOffset % chunkPattern.size],
                frameCount - frameOffset
            )
            val input = ByteBuffer.allocateDirect(
                blockFrames * TruePeakLimiterAudioProcessor.CHANNEL_COUNT * Short.SIZE_BYTES
            ).order(ByteOrder.nativeOrder())

            repeat(blockFrames) { blockFrame ->
                val absoluteFrame = frameOffset + blockFrame
                val timeSeconds = absoluteFrame.toDouble() / sampleRateHz
                val mid = fixture.mid.sumOf { tone ->
                    tone.amplitude * sin(
                        2.0 * PI * tone.frequencyHz * timeSeconds + tone.phaseRadians
                    )
                }
                val side = fixture.side.sumOf { tone ->
                    tone.amplitude * sin(
                        2.0 * PI * tone.frequencyHz * timeSeconds + tone.phaseRadians
                    )
                }
                input.putShort(toPcm16(mid + side))
                input.putShort(toPcm16(mid - side))
            }
            input.flip()

            equalizer.queueInput(input)
            spatial.queueInput(equalizer.getOutput())
            result.addAll(readShorts(spatial.getOutput()))

            frameOffset += blockFrames
            patternOffset++
        }

        assertTrue(
            "${fixture.name}/${scene.name}: EQ must process supported PCM16 audio",
            equalizer.hasProcessedAudio
        )
        assertEquals(
            "${fixture.name}/${scene.name}: EQ frame count must remain unchanged",
            frameCount.toLong(),
            equalizer.processedFrameCount
        )
        assertTrue(
            "${fixture.name}/${scene.name}/${outputProfile.name}: OS ULTRA must report an applied effect",
            spatial.hasAppliedEffect
        )
        assertEquals(
            "EQ + OS ULTRA must preserve the stereo PCM16 frame count",
            frameCount * TruePeakLimiterAudioProcessor.CHANNEL_COUNT,
            result.size
        )
        return result.toShortArray()
    }

    private fun processChunks(
        processor: TruePeakLimiterAudioProcessor,
        samples: ShortArray,
        chunkPattern: IntArray
    ): ShortArray {
        val result = ArrayList<Short>(samples.size)
        var frameOffset = 0
        var patternOffset = 0
        val totalFrames = samples.size / 2

        while (frameOffset < totalFrames) {
            val frameCount = minOf(
                chunkPattern[patternOffset % chunkPattern.size],
                totalFrames - frameOffset
            )
            val start = frameOffset * 2
            val end = start + frameCount * 2
            processor.queueInput(directBuffer(samples.copyOfRange(start, end)))
            result.addAll(readShorts(processor.getOutput()))
            frameOffset += frameCount
            patternOffset++
        }

        processor.queueEndOfStream()
        result.addAll(readShorts(processor.getOutput()))
        assertTrue("All final look-ahead output must be drained", processor.isEnded)
        return result.toShortArray()
    }

    private fun directBuffer(samples: ShortArray): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(samples.size * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        samples.forEach(buffer::putShort)
        buffer.flip()
        return buffer
    }

    private fun readShorts(buffer: ByteBuffer): List<Short> {
        val input = buffer.order(ByteOrder.nativeOrder())
        val result = ArrayList<Short>(input.remaining() / Short.SIZE_BYTES)
        while (input.remaining() >= Short.SIZE_BYTES) {
            result.add(input.short)
        }
        return result
    }

    private fun renderOsUltra(fixture: Fixture): ShortArray {
        val sampleRate = 48_000
        val frameCount = sampleRate
        val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())

        repeat(frameCount) { frame ->
            val time = frame.toDouble() / sampleRate
            val mid = fixture.mid.sumOf { tone ->
                tone.amplitude * sin(2.0 * PI * tone.frequencyHz * time + tone.phaseRadians)
            }
            val side = fixture.side.sumOf { tone ->
                tone.amplitude * sin(2.0 * PI * tone.frequencyHz * time + tone.phaseRadians)
            }
            input.putShort(toPcm16(mid + side))
            input.putShort(toPcm16(mid - side))
        }
        input.flip()

        val processor = OsVirtualSurroundProcessor()
        processor.setEnabled(true)
        processor.setIntensityPercent(100f)
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.queueInput(input)
        return readShorts(processor.getOutput()).toShortArray()
    }

    /**
     * Test-only 16x/32-tap Blackman-windowed sinc estimate used as a separate
     * post-limiter cross-check. This is not a standardized or certified meter.
     *
     * The finite stream is zero-padded outside its frame range, and every
     * fractional interval is checked, including the intervals at both ends.
     */
    private fun measureSixteenTimesWindowedSincPeak(samples: ShortArray): Float =
        measureWindowedSincPeak(samples, oversamplingFactor = 16, tapCount = 32)

    private fun measureThirtyTwoTimesSixtyFourTapPeak(samples: ShortArray): Float =
        measureWindowedSincPeak(samples, oversamplingFactor = 32, tapCount = 64)

    private fun measureSixtyFourTimesNinetySixTapPeak(samples: ShortArray): Float =
        measureWindowedSincPeak(samples, oversamplingFactor = 64, tapCount = 96)

    /** Test-only high-resolution near-Nyquist reference; not a certified meter. */
    private fun measureOneHundredTwentyEightTimesOneHundredNinetyTwoTapPeak(
        samples: ShortArray
    ): Float = measureWindowedSincPeak(samples, oversamplingFactor = 128, tapCount = 192)

    /** Test-only high-resolution reference measured away from finite-stream boundaries. */
    private fun measureWindowedSincPeakInInterior(
        samples: ShortArray,
        oversamplingFactor: Int,
        tapCount: Int
    ): Float = measureWindowedSincPeak(
        samples = samples,
        oversamplingFactor = oversamplingFactor,
        tapCount = tapCount,
        includeBoundaryPadding = false
    )

    /**
     * Test-only 64x/96-tap peak estimate for each complete sample interval.
     * Each returned frame includes its two exact endpoint samples and all
     * fractional phases; only intervals with the complete FIR context are set.
     */
    private fun measureWindowedSincPeakPerFrameInInterior(
        samples: ShortArray,
        oversamplingFactor: Int,
        tapCount: Int
    ): FloatArray {
        require(samples.size % 2 == 0) { "Stereo PCM16 input must contain whole frames." }
        require(oversamplingFactor > 0 && tapCount >= 4 && tapCount % 2 == 0)
        val frameCount = samples.size / 2
        val firstTapOffset = -(tapCount / 2 - 1)
        val phaseCoefficients = Array(oversamplingFactor) { phase ->
            val fractionalOffset = (phase + 0.5) / oversamplingFactor
            val center = (tapCount - 1) / 2.0 + fractionalOffset - 0.5
            val coefficients = DoubleArray(tapCount) { tap ->
                val distance = tap - center
                val sinc = if (kotlin.math.abs(distance) < 1.0e-12) {
                    1.0
                } else {
                    kotlin.math.sin(PI * distance) / (PI * distance)
                }
                val windowPosition = tap.toDouble() / (tapCount - 1)
                val window = 0.42 -
                    0.5 * cos(2.0 * PI * windowPosition) +
                    0.08 * cos(4.0 * PI * windowPosition)
                sinc * window
            }
            val normalization = coefficients.sum()
            for (tap in coefficients.indices) coefficients[tap] /= normalization
            coefficients
        }
        val firstMeasuredFrame = tapCount / 2 - 1
        val endMeasuredFrameExclusive = frameCount - tapCount / 2
        require(firstMeasuredFrame < endMeasuredFrameExclusive) {
            "The selected signal is too short for the requested interpolation filter."
        }
        val peakByFrame = FloatArray(frameCount)
        for (frame in firstMeasuredFrame until endMeasuredFrameExclusive) {
            var intervalPeak = 0.0
            for (channel in 0 until 2) {
                val firstEndpoint = kotlin.math.abs(
                    samples[frame * 2 + channel].toInt().toDouble() / 32_768.0
                )
                val secondEndpoint = kotlin.math.abs(
                    samples[(frame + 1) * 2 + channel].toInt().toDouble() / 32_768.0
                )
                intervalPeak = maxOf(intervalPeak, firstEndpoint, secondEndpoint)
                for (coefficients in phaseCoefficients) {
                    var interpolated = 0.0
                    for (tap in 0 until tapCount) {
                        val sampleFrame = frame + firstTapOffset + tap
                        val sample = samples[sampleFrame * 2 + channel].toInt().toDouble() / 32_768.0
                        interpolated += sample * coefficients[tap]
                    }
                    intervalPeak = maxOf(intervalPeak, kotlin.math.abs(interpolated))
                }
            }
            peakByFrame[frame] = intervalPeak.toFloat()
        }
        return peakByFrame
    }
    /**
     * Measures the limiter's eight-frame 4x detector window against the
     * exactly time-aligned eight-interval 64x reference window.
     *
     * This remains test-only diagnostic code. The reference interpolator is
     * not certified, and this metric characterizes input presented to the
     * detector rather than the limiter's post-output true peak.
     */
    private fun measureMatchedWindowDetectorUnderRead(
        samples: ShortArray
    ): MatchedWindowDiagnostic {
        require(samples.size % TruePeakLimiterAudioProcessor.CHANNEL_COUNT == 0) {
            "Matched-window input must contain complete stereo frames."
        }
        val frameCount = samples.size / TruePeakLimiterAudioProcessor.CHANNEL_COUNT
        val referencePeakByInterval = measureWindowedSincPeakPerFrameInInterior(
            samples = samples,
            oversamplingFactor = 64,
            tapCount = 96
        )
        val detectorPeakByFrame = FloatArray(
            frameCount + TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES
        )
        val detectorMeter = OversampledTruePeakMeter(channelCount = 2)
        repeat(frameCount) { frame ->
            detectorPeakByFrame[frame] = detectorMeter.processStereoFrame(
                samples[frame * 2].toFloat() / 32_768f,
                samples[frame * 2 + 1].toFloat() / 32_768f
            )
        }
        repeat(TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES) { tailFrame ->
            detectorPeakByFrame[frameCount + tailFrame] = detectorMeter.processStereoFrame(0f, 0f)
        }

        val firstOutputFrame = 50
        val endOutputFrameExclusive = frameCount - 52
        require(firstOutputFrame < endOutputFrameExclusive) {
            "Matched-window input must be long enough for the interior reference."
        }
        val underReadDb = ArrayList<Double>(endOutputFrameExclusive - firstOutputFrame)
        var maximumLocalFourTimesPeak = 0f
        var maximumReferenceSixtyFourTimesPeak = 0f

        for (outputFrame in firstOutputFrame until endOutputFrameExclusive) {
            var localFourTimesPeak = 0f
            for (detectorFrame in outputFrame + 3..outputFrame + 10) {
                localFourTimesPeak = maxOf(localFourTimesPeak, detectorPeakByFrame[detectorFrame])
            }

            var alignedSixtyFourTimesPeak = 0f
            for (referenceFrame in outputFrame - 3..outputFrame + 4) {
                alignedSixtyFourTimesPeak = maxOf(
                    alignedSixtyFourTimesPeak,
                    referencePeakByInterval[referenceFrame]
                )
            }

            require(localFourTimesPeak.isFinite() && localFourTimesPeak > 0f) {
                "Matched 4x detector window must be finite and positive."
            }
            require(alignedSixtyFourTimesPeak.isFinite() && alignedSixtyFourTimesPeak > 0f) {
                "Matched 64x reference window must be finite and positive."
            }
            val windowUnderReadDb = 20.0 * kotlin.math.log10(
                alignedSixtyFourTimesPeak.toDouble() / localFourTimesPeak.toDouble()
            )
            require(windowUnderReadDb.isFinite()) {
                "Matched-window under-read must be finite."
            }
            underReadDb += windowUnderReadDb
            maximumLocalFourTimesPeak = maxOf(maximumLocalFourTimesPeak, localFourTimesPeak)
            maximumReferenceSixtyFourTimesPeak = maxOf(
                maximumReferenceSixtyFourTimesPeak,
                alignedSixtyFourTimesPeak
            )
        }

        val sortedUnderReadDb = underReadDb.sorted()
        val percentile95Index = (
            kotlin.math.ceil(sortedUnderReadDb.size * 0.95).toInt() - 1
            ).coerceIn(0, sortedUnderReadDb.lastIndex)
        return MatchedWindowDiagnostic(
            windowCount = underReadDb.size,
            maximumUnderReadDb = sortedUnderReadDb.last(),
            percentile95UnderReadDb = sortedUnderReadDb[percentile95Index],
            maximumLocalFourTimesPeak = maximumLocalFourTimesPeak,
            maximumReferenceSixtyFourTimesPeak = maximumReferenceSixtyFourTimesPeak
        )
    }

    private fun measureWindowedSincPeak(
        samples: ShortArray,
        oversamplingFactor: Int,
        tapCount: Int,
        includeBoundaryPadding: Boolean = true
    ): Float {
        require(samples.size % 2 == 0) { "Stereo PCM16 input must contain whole frames." }
        require(oversamplingFactor > 0 && tapCount >= 4 && tapCount % 2 == 0)

        val frameCount = samples.size / 2
        val firstTapOffset = -(tapCount / 2 - 1)
        val phaseCoefficients = Array(oversamplingFactor) { phase ->
            val fractionalOffset = (phase + 0.5) / oversamplingFactor
            val center = (tapCount - 1) / 2.0 + fractionalOffset - 0.5
            val coefficients = DoubleArray(tapCount) { tap ->
                val distance = tap - center
                val sinc = if (kotlin.math.abs(distance) < 1.0e-12) {
                    1.0
                } else {
                    kotlin.math.sin(PI * distance) / (PI * distance)
                }
                val windowPosition = tap.toDouble() / (tapCount - 1)
                val window = 0.42 -
                    0.5 * cos(2.0 * PI * windowPosition) +
                    0.08 * cos(4.0 * PI * windowPosition)
                sinc * window
            }
            val normalization = coefficients.sum()
            for (tap in coefficients.indices) coefficients[tap] /= normalization
            coefficients
        }

        val firstMeasuredFrame = if (includeBoundaryPadding) -1 else tapCount / 2 - 1
        val endMeasuredFrameExclusive = if (includeBoundaryPadding) frameCount else frameCount - tapCount / 2
        require(firstMeasuredFrame < endMeasuredFrameExclusive) {
            "The selected interior is too short for the requested interpolation filter."
        }
        var peak = if (includeBoundaryPadding) {
            samples.maxOf { kotlin.math.abs(it.toInt()).toDouble() / 32_768.0 }
        } else {
            var interiorSamplePeak = 0.0
            for (frame in firstMeasuredFrame until endMeasuredFrameExclusive) {
                for (channel in 0 until 2) {
                    interiorSamplePeak = maxOf(
                        interiorSamplePeak,
                        kotlin.math.abs(samples[frame * 2 + channel].toInt().toDouble() / 32_768.0)
                    )
                }
            }
            interiorSamplePeak
        }
        for (frame in firstMeasuredFrame until endMeasuredFrameExclusive) {
            for (coefficients in phaseCoefficients) {
                for (channel in 0 until 2) {
                    var interpolated = 0.0
                    for (tap in 0 until tapCount) {
                        val sampleFrame = frame + firstTapOffset + tap
                        val sample = if (sampleFrame in 0 until frameCount) {
                            samples[sampleFrame * 2 + channel] / 32_768.0
                        } else {
                            0.0
                        }
                        interpolated += sample * coefficients[tap]
                    }
                    peak = maxOf(peak, kotlin.math.abs(interpolated))
                }
            }
        }
        return peak.toFloat()
    }

    private fun measureTruePeak(samples: ShortArray): OversampledTruePeakMeter.Reading {
        val floats = FloatArray(samples.size) { samples[it].toFloat() / 32768f }
        val meter = OversampledTruePeakMeter(channelCount = 2)
        val block = meter.processInterleavedPcm(floats)
        val tail = meter.finish()
        return OversampledTruePeakMeter.Reading(
            samplePeak = block.samplePeak,
            truePeak = max(block.truePeak, tail.truePeak)
        )
    }


    @Test
    fun analyticNearNyquistMultitonePeakCrossChecksWindowedSincEstimatorsAtFractionalPhases() {
        val sampleRate = 48_000.0
        val frameCount = 4_096
        val frequencyBanks = listOf(
            listOf(20_800.0, 21_700.0, 22_600.0, 23_500.0),
            listOf(18_200.0, 20_100.0, 22_000.0, 23_800.0)
        )
        val amplitudes = listOf(0.14, 0.11, 0.09, 0.06)
        val fractionalPeakOffsets = listOf(0.125, 0.375, 0.625, 0.875)
        val estimatorConfigurations = listOf(
            Triple("64x/32-tap", 64, 32),
            Triple("64x/96-tap", 64, 96),
            Triple("128x/192-tap", 128, 192),
            Triple("256x/384-tap", 256, 384),
            Triple("512x/768-tap", 512, 768)
        )
        val widestTapCount = estimatorConfigurations.maxOf { it.third }
        val firstValidFrame = widestTapCount / 2 - 1
        val endValidFrameExclusive = frameCount - widestTapCount / 2
        val maximumErrorsByEstimator = estimatorConfigurations.associate { it.first to 0.0 }
            .toMutableMap()
        var fixtureCount = 0

        frequencyBanks.forEachIndexed { bankIndex, frequencies ->
            assertEquals("Each analytic multitone bank needs four tones", 4, frequencies.size)
            assertTrue("All analytic tones must remain below Nyquist",
                frequencies.all { it > 0.0 && it < sampleRate / 2.0 })
            fractionalPeakOffsets.forEach { fractionalOffset ->
                val exactPeakFrame = 2_048.0 + fractionalOffset
                val tones = frequencies.mapIndexed { index, frequencyHz ->
                    Tone(
                        frequencyHz = frequencyHz,
                        amplitude = amplitudes[index],
                        phaseRadians = PI / 2.0 -
                            2.0 * PI * frequencyHz * exactPeakFrame / sampleRate
                    )
                }
                val exactAnalyticPeak = amplitudes.sum()

                // Every tone is exactly +amplitude at exactPeakFrame. Since
                // |sum(A_i * sin(...))| <= sum(A_i), this is the exact global
                // continuous-time peak, independent of any interpolation FIR.
                val rendered = ShortArray(frameCount * 2) { sampleIndex ->
                    val frame = sampleIndex / 2
                    val timeSeconds = frame / sampleRate
                    val value = tones.sumOf { tone ->
                        tone.amplitude * sin(
                            2.0 * PI * tone.frequencyHz * timeSeconds + tone.phaseRadians
                        )
                    }
                    toPcm16(value)
                }
                val peakFrame = exactPeakFrame.toInt()
                val selectedIntervals = (peakFrame - 6..peakFrame + 6)
                    .filter { it in firstValidFrame until endValidFrameExclusive }
                    .toSet()
                assertEquals("The analytic peak must have full 768-tap context", 13, selectedIntervals.size)

                estimatorConfigurations.forEach { (label, oversamplingFactor, tapCount) ->
                    val estimatedPeak = measureWindowedSincPeakForIntervalsInInterior(
                        samples = rendered,
                        intervalFrames = selectedIntervals,
                        oversamplingFactor = oversamplingFactor,
                        tapCount = tapCount
                    ).values.maxOrNull() ?: error("$label returned no analytic test intervals")
                    val errorDb = 20.0 * kotlin.math.log10(
                        estimatedPeak.toDouble() / exactAnalyticPeak
                    )
                    assertTrue("$label produced a non-finite analytic peak error", errorDb.isFinite())
                    maximumErrorsByEstimator[label] = maxOf(
                        maximumErrorsByEstimator.getValue(label),
                        kotlin.math.abs(errorDb)
                    )
                    System.out.println(
                        "TRUE_PEAK_ANALYTIC_MULTITONE " +
                            "bank=$bankIndex fractionalOffset=$fractionalOffset " +
                            "estimator=$label exactPeak=$exactAnalyticPeak " +
                            "estimatedPeak=$estimatedPeak errorDb=$errorDb"
                    )
                }
                fixtureCount += 1
            }
        }

        assertEquals("Both frequency banks must cover all four fractional phases", 8, fixtureCount)
        // The shorter finite windowed-sinc estimators exhibit measurable pass-band
        // attenuation for this deliberately difficult 23.8 kHz multitone bank.
        // Keep their bounds explicit as characterization limits, not compliance claims.
        assertTrue(
            "64x/96-tap analytic error exceeded its 0.80 dB characterization bound: " +
                maximumErrorsByEstimator.getValue("64x/96-tap"),
            maximumErrorsByEstimator.getValue("64x/96-tap") <= 0.80
        )
        assertTrue(
            "128x/192-tap analytic error exceeded its 0.46 dB characterization bound: " +
                maximumErrorsByEstimator.getValue("128x/192-tap"),
            maximumErrorsByEstimator.getValue("128x/192-tap") <= 0.46
        )
        assertTrue(
            "256x/384-tap analytic error exceeded its 0.09 dB characterization bound: " +
                maximumErrorsByEstimator.getValue("256x/384-tap"),
            maximumErrorsByEstimator.getValue("256x/384-tap") <= 0.09
        )
        assertTrue(
            "512x/768-tap high-resolution estimate must remain within 0.002 dB of the analytic peak: " +
                maximumErrorsByEstimator.getValue("512x/768-tap"),
            maximumErrorsByEstimator.getValue("512x/768-tap") <= 0.002
        )
    }

    private fun nearNyquistFullChainFixture(seed: Int): Fixture {
        val baseFrequencyHz = 20_800.0 + (seed * 137 % 2_000)
        val frequencies = doubleArrayOf(
            baseFrequencyHz,
            minOf(23_800.0, baseFrequencyHz + 180.0 + seed * 2.0),
            maxOf(19_000.0, baseFrequencyHz - 230.0 - seed * 1.5),
            minOf(23_900.0, baseFrequencyHz + 400.0 + seed)
        )
        return Fixture(
            name = "near-Nyquist phase seed $seed",
            mid = listOf(
                Tone(frequencies[0], 0.18, seed * 0.719),
                Tone(frequencies[2], 0.14, seed * 0.419 + 0.7)
            ),
            side = listOf(
                Tone(frequencies[1], 0.32, seed * 0.337 + 1.1),
                Tone(frequencies[3], 0.27, seed * 0.913 + 2.0)
            )
        )
    }

    private fun renderEqualizerAndOsUltraPcm(
        samples: ShortArray,
        scene: EqStressScene,
        outputProfile: OsUltraOutputProfile,
        chunkPattern: IntArray
    ): ShortArray {
        require(samples.size % TruePeakLimiterAudioProcessor.CHANNEL_COUNT == 0) {
            "Input must contain complete stereo PCM16 frames."
        }
        val frameCount = samples.size / TruePeakLimiterAudioProcessor.CHANNEL_COUNT
        val audioFormat = AudioProcessor.AudioFormat(
            48_000,
            TruePeakLimiterAudioProcessor.CHANNEL_COUNT,
            C.ENCODING_PCM_16BIT
        )
        val equalizer = TenBandEqualizerProcessor().apply {
            setAutoHeadroomEnabled(scene.autoHeadroomEnabled)
            scene.gainsDb.forEachIndexed { index, gain -> setBandGainDb(index, gain) }
            setBassDb(scene.bassDb)
            setVocalDb(scene.vocalDb)
            setTrebleDb(scene.trebleDb)
            scene.parametricFilters.forEachIndexed { index, filter ->
                setParametricFilter(index, filter)
            }
        }
        val configuredEq = equalizer.configure(audioFormat)
        assertEquals(48_000, configuredEq.sampleRate)
        assertEquals(TruePeakLimiterAudioProcessor.CHANNEL_COUNT, configuredEq.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, configuredEq.encoding)
        equalizer.flush()

        val spatial = OsVirtualSurroundProcessor().apply {
            setEnabled(true)
            setIntensityPercent(100f)
            setOutputProfile(outputProfile)
        }
        val configuredSpatial = spatial.configure(audioFormat)
        assertEquals(48_000, configuredSpatial.sampleRate)
        assertEquals(TruePeakLimiterAudioProcessor.CHANNEL_COUNT, configuredSpatial.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, configuredSpatial.encoding)
        spatial.flush()

        val result = ArrayList<Short>(samples.size)
        var frameOffset = 0
        var patternOffset = 0
        while (frameOffset < frameCount) {
            val blockFrames = minOf(
                chunkPattern[patternOffset % chunkPattern.size],
                frameCount - frameOffset
            )
            val start = frameOffset * TruePeakLimiterAudioProcessor.CHANNEL_COUNT
            val end = start + blockFrames * TruePeakLimiterAudioProcessor.CHANNEL_COUNT
            equalizer.queueInput(directBuffer(samples.copyOfRange(start, end)))
            spatial.queueInput(equalizer.getOutput())
            result.addAll(readShorts(spatial.getOutput()))
            frameOffset += blockFrames
            patternOffset++
        }

        assertTrue(
            "${scene.name}: EQ must process the supplied PCM16 programme",
            equalizer.hasProcessedAudio
        )
        assertEquals(
            "${scene.name}: EQ must report every PCM16 frame",
            frameCount.toLong(),
            equalizer.processedFrameCount
        )
        assertTrue(
            "${scene.name}/${outputProfile.name}: OS ULTRA must report an applied effect",
            spatial.hasAppliedEffect
        )
        assertEquals(
            "EQ + OS ULTRA must preserve the supplied stereo PCM16 frame count",
            samples.size,
            result.size
        )
        return result.toShortArray()
    }

    private fun compositeFixtures(): List<Fixture> = listOf(
        Fixture(
            "mid low + side multitone",
            listOf(Tone(440.0, 0.18, 0.1), Tone(1_200.0, 0.10, 1.3)),
            listOf(Tone(997.0, 0.55, 0.4), Tone(5_000.0, 0.20, 2.0), Tone(11_000.0, 0.08, 0.9))
        ),
        Fixture(
            "wide high-frequency",
            listOf(Tone(300.0, 0.12, 0.8), Tone(2_500.0, 0.18, 0.4)),
            listOf(Tone(3_500.0, 0.42, 0.9), Tone(9_000.0, 0.28, 2.1), Tone(15_000.0, 0.08, 1.7))
        ),
        Fixture(
            "mid-heavy near headroom",
            listOf(Tone(120.0, 0.38, 0.2), Tone(1_600.0, 0.25, 1.2)),
            listOf(Tone(700.0, 0.30, 0.7), Tone(5_000.0, 0.20, 1.0))
        ),
        Fixture(
            "high side near headroom",
            listOf(Tone(1_000.0, 0.10, 0.6)),
            listOf(Tone(440.0, 0.55, 0.1), Tone(5_000.0, 0.22, 1.7), Tone(12_000.0, 0.08, 2.3))
        ),
        Fixture(
            "dense mixed",
            listOf(Tone(260.0, 0.17, 0.1), Tone(900.0, 0.14, 2.4), Tone(4_000.0, 0.08, 0.7)),
            listOf(Tone(600.0, 0.28, 1.8), Tone(3_200.0, 0.27, 0.3), Tone(8_100.0, 0.18, 2.0), Tone(14_500.0, 0.07, 0.8))
        )
    )

    private fun toPcm16(value: Double): Short =
        (value * 32768.0)
            .roundToInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()
}
