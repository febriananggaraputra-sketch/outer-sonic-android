package com.outersonic.app.player

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.audio.OuterSonicAudioEngine
import com.outersonic.app.audio.OsVirtualSurroundProcessor
import com.outersonic.app.audio.TenBandEqualizerProcessor
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the real Media3 playback path feeds supported PCM16 stereo frames
 * through both processors installed in OuterSonicPlaybackService.
 *
 * This is a digital pipeline integration test. The emulator is configured
 * without audible output, so this test makes no acoustic or device-quality claim.
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class InternalPlayerDspPlaybackInstrumentedTest {

    @Test
    fun media3PlaybackFeedsPcm16ThroughEqualizerAndOsUltra() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val wavFile = createStereoPcm16Wav(
            directory = context.cacheDir,
            sampleRateHz = SAMPLE_RATE_HZ,
            durationSeconds = WAV_DURATION_SECONDS
        )
        val sessionToken = SessionToken(
            context,
            android.content.ComponentName(context, OuterSonicPlaybackService::class.java)
        )
        val controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
        var controller: MediaController? = null
        var equalizer: TenBandEqualizerProcessor? = null
        var osUltra: OsVirtualSurroundProcessor? = null
        var originalEqualizerSettings: TenBandEqualizerProcessor.Settings? = null
        var originalOsUltraSettings: OsVirtualSurroundProcessor.Settings? = null

        try {
            controller = controllerFuture.get(CONTROLLER_TIMEOUT_SECONDS, TimeUnit.SECONDS)

            // The MediaSession is published only after the playback service has
            // created and attached both processors.
            equalizer = requireNotNull(OuterSonicAudioEngine.processor) {
                "Playback service did not attach the TenBandEqualizerProcessor."
            }
            osUltra = requireNotNull(OuterSonicAudioEngine.virtualSurroundProcessor) {
                "Playback service did not attach the OS ULTRA processor."
            }
            originalEqualizerSettings = equalizer.snapshot()
            originalOsUltraSettings = osUltra.snapshot()

            // Exercise an enabled EQ curve and the active OS ULTRA branch rather
            // than only proving that both processors received bypassed PCM.
            equalizer.setEnabled(true)
            equalizer.setBandGainDb(TEST_EQ_BAND_INDEX, TEST_EQ_GAIN_DB)
            osUltra.setIntensityPercent(TEST_OS_ULTRA_INTENSITY_PERCENT)
            osUltra.setEnabled(true)

            instrumentation.runOnMainSync {
                controller!!.setMediaItem(MediaItem.fromUri(Uri.fromFile(wavFile)))
                controller!!.prepare()
                controller!!.play()
            }

            val deadline = SystemClock.elapsedRealtime() + PLAYBACK_TIMEOUT_MS
            while (
                SystemClock.elapsedRealtime() < deadline &&
                controller.playbackState != Player.STATE_ENDED
            ) {
                SystemClock.sleep(POLL_INTERVAL_MS)
            }

            assertTrue(
                "Media3 did not finish the generated PCM16 WAV before the timeout.",
                controller.playbackState == Player.STATE_ENDED
            )

            // A complete six-second stereo file should yield at least 90% of
            // its frames at the lowest expected supported output rate (44.1 kHz).
            val minimumExpectedFrames = (
                MIN_EXPECTED_SAMPLE_RATE_HZ.toLong() *
                    WAV_DURATION_SECONDS *
                    MIN_EXPECTED_FRAME_FRACTION
                ).toLong()

            assertTrue(
                "EQ processed only ${equalizer.processedFrameCount} frames; expected at least $minimumExpectedFrames.",
                equalizer.hasProcessedAudio &&
                    equalizer.processedFrameCount >= minimumExpectedFrames
            )
            assertTrue(
                "OS ULTRA processed only ${osUltra.processedFrameCount} frames; expected at least $minimumExpectedFrames.",
                osUltra.hasReceivedPcmAudio &&
                    osUltra.processedFrameCount >= minimumExpectedFrames
            )
            assertTrue(
                "OS ULTRA received PCM but did not apply its enabled stereo effect.",
                osUltra.hasAppliedEffect
            )
        } finally {
            instrumentation.runOnMainSync {
                controller?.stop()
                if (equalizer != null && originalEqualizerSettings != null) {
                    equalizer.applySettingsSnapshot(originalEqualizerSettings)
                }
                if (osUltra != null && originalOsUltraSettings != null) {
                    osUltra.applySettingsSnapshot(originalOsUltraSettings)
                }
                MediaController.releaseFuture(controllerFuture)
            }
            wavFile.delete()
        }
    }

    private fun createStereoPcm16Wav(
        directory: File,
        sampleRateHz: Int,
        durationSeconds: Int
    ): File {
        val frameCount = sampleRateHz * durationSeconds
        val channelCount = 2
        val bytesPerFrame = channelCount * Short.SIZE_BYTES
        val dataSize = frameCount * bytesPerFrame
        val wav = ByteBuffer.allocate(WAV_HEADER_BYTES + dataSize)
            .order(ByteOrder.LITTLE_ENDIAN)

        wav.putAscii("RIFF")
        wav.putInt(36 + dataSize)
        wav.putAscii("WAVE")
        wav.putAscii("fmt ")
        wav.putInt(16)
        wav.putShort(PCM_FORMAT_INTEGER.toShort())
        wav.putShort(channelCount.toShort())
        wav.putInt(sampleRateHz)
        wav.putInt(sampleRateHz * bytesPerFrame)
        wav.putShort(bytesPerFrame.toShort())
        wav.putShort(PCM_BITS_PER_SAMPLE.toShort())
        wav.putAscii("data")
        wav.putInt(dataSize)

        repeat(frameCount) { frame ->
            val timeSeconds = frame.toDouble() / sampleRateHz
            val left = (PCM_AMPLITUDE * sin(2.0 * PI * LEFT_FREQUENCY_HZ * timeSeconds))
                .roundToInt()
            val right = (PCM_AMPLITUDE * sin(2.0 * PI * RIGHT_FREQUENCY_HZ * timeSeconds))
                .roundToInt()
            wav.putShort(left.toShort())
            wav.putShort(right.toShort())
        }

        val file = File.createTempFile(FILE_PREFIX, ".wav", directory)
        file.writeBytes(wav.array())
        return file
    }

    private fun ByteBuffer.putAscii(value: String) {
        put(value.toByteArray(Charsets.US_ASCII))
    }

    private companion object {
        const val SAMPLE_RATE_HZ = 48_000
        const val WAV_DURATION_SECONDS = 6
        const val WAV_HEADER_BYTES = 44
        const val PCM_FORMAT_INTEGER = 1
        const val PCM_BITS_PER_SAMPLE = 16
        const val PCM_AMPLITUDE = 6_000
        const val LEFT_FREQUENCY_HZ = 440.0
        const val RIGHT_FREQUENCY_HZ = 660.0
        const val TEST_EQ_BAND_INDEX = 4
        const val TEST_EQ_GAIN_DB = 4f
        const val TEST_OS_ULTRA_INTENSITY_PERCENT = 100f
        const val MIN_EXPECTED_SAMPLE_RATE_HZ = 44_100
        const val MIN_EXPECTED_FRAME_FRACTION = 0.9
        const val FILE_PREFIX = "outer-sonic-dsp-smoke-"
        const val CONTROLLER_TIMEOUT_SECONDS = 20L
        const val PLAYBACK_TIMEOUT_MS = 12_000L
        const val POLL_INTERVAL_MS = 25L
    }
}
