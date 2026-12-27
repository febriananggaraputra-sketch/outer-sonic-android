package com.outersonic.app.player

import android.content.ComponentName
import android.net.Uri
import android.security.NetworkSecurityPolicy
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the real Media3 service retry sequence with a deterministic loopback source.
 *
 * The first request targets a currently closed local port and must surface a retryable
 * network-connection error. A loopback WAV server is then started and the same media item
 * is explicitly prepared and played again. HTTP is enabled only in the Debug manifest for
 * this test fixture; the product stream picker continues to require direct HTTPS URLs.
 *
 * This verifies Media3 recovery and media-item retention on the API 35 emulator. It is not
 * a physical network-loss test and does not establish internet-server compatibility.
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class InternalPlayerStreamRetryInstrumentedTest {

    @Test
    fun explicitPrepareAndPlayRecoversSameMediaItemAfterConnectionFailure() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val networkSecurityPolicy = NetworkSecurityPolicy.getInstance()
        assertTrue(
            "The Debug loopback fixture must permit cleartext only for its local address.",
            networkSecurityPolicy.isCleartextTrafficPermitted("127.0.0.1")
        )
        assertFalse(
            "The Debug build must continue to reject cleartext traffic to public hosts.",
            networkSecurityPolicy.isCleartextTrafficPermitted("example.com")
        )
        val port = ServerSocket(0).use { it.localPort }
        val streamUri = Uri.parse("http://127.0.0.1:$port/retry.wav")
        val sessionToken = SessionToken(
            context,
            ComponentName(context, OuterSonicPlaybackService::class.java)
        )
        val controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()

        val initialError = AtomicReference<PlaybackException?>(null)
        val initialErrorLatch = CountDownLatch(1)
        val retryRequested = AtomicBoolean(false)
        val retryReadyLatch = CountDownLatch(1)
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (initialError.compareAndSet(null, error)) {
                    initialErrorLatch.countDown()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (retryRequested.get() && playbackState == Player.STATE_READY) {
                    retryReadyLatch.countDown()
                }
            }
        }

        var controller: MediaController? = null
        var controllerFutureReleased = false
        var loopbackServer: OneShotLoopbackWavServer? = null

        try {
            val activeController = controllerFuture.get(CONTROLLER_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            controller = activeController

            instrumentation.runOnMainSync {
                activeController.addListener(listener)
                activeController.setMediaItem(MediaItem.fromUri(streamUri))
                activeController.prepare()
                activeController.play()
            }

            assertTrue(
                "The closed loopback port must produce a Media3 playback error.",
                initialErrorLatch.await(CONNECTION_FAILURE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            )
            val networkError = initialError.get()
            assertNotNull("Media3 must report the initial connection error.", networkError)
            val errorCodeName = networkError!!.errorCodeName
            assertTrue(
                "Expected a retryable Media3 network error, got $errorCodeName.",
                errorCodeName == "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED" ||
                    errorCodeName == "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT"
            )

            // Start serving the exact same URL only after Media3 has reported the failure.
            loopbackServer = OneShotLoopbackWavServer(port, createStereoPcm16Wav())
            loopbackServer.start()

            instrumentation.runOnMainSync {
                assertEquals(
                    "The failed item must remain selected so the retry action can reuse it.",
                    streamUri,
                    activeController.currentMediaItem?.localConfiguration?.uri
                )
                retryRequested.set(true)
                // Match the production Retry playback action: no item replacement and no
                // automatic retry loop; the user action re-prepares and resumes the item.
                activeController.prepare()
                activeController.play()
            }

            assertTrue(
                "The loopback server must receive the retried media request.",
                loopbackServer.awaitResponse(SERVER_RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            )
            assertEquals(
                "GET /retry.wav must be requested from the same URL.",
                "GET /retry.wav HTTP/1.1",
                loopbackServer.requestLine.get()
            )
            assertTrue(
                "Media3 must reach STATE_READY after the explicit retry.",
                retryReadyLatch.await(RETRY_READY_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            )

            instrumentation.runOnMainSync {
                assertEquals(
                    "Retry must keep the original media item selected.",
                    streamUri,
                    activeController.currentMediaItem?.localConfiguration?.uri
                )
            }
            assertEquals(
                "The local server should have completed without an I/O failure.",
                null,
                loopbackServer.failure.get()
            )
        } finally {
            instrumentation.runOnMainSync {
                controller?.removeListener(listener)
                controller?.stop()
                if (!controllerFutureReleased) {
                    MediaController.releaseFuture(controllerFuture)
                    controllerFutureReleased = true
                }
            }
            loopbackServer?.close()
        }
    }

    private fun createStereoPcm16Wav(): ByteArray {
        val frameCount = SAMPLE_RATE_HZ * DURATION_SECONDS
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
        wav.putInt(SAMPLE_RATE_HZ)
        wav.putInt(SAMPLE_RATE_HZ * bytesPerFrame)
        wav.putShort(bytesPerFrame.toShort())
        wav.putShort(PCM_BITS_PER_SAMPLE.toShort())
        wav.putAscii("data")
        wav.putInt(dataSize)

        repeat(frameCount) { frame ->
            val timeSeconds = frame.toDouble() / SAMPLE_RATE_HZ
            val left = (PCM_AMPLITUDE * sin(2.0 * PI * LEFT_FREQUENCY_HZ * timeSeconds))
                .roundToInt()
            val right = (PCM_AMPLITUDE * sin(2.0 * PI * RIGHT_FREQUENCY_HZ * timeSeconds))
                .roundToInt()
            wav.putShort(left.toShort())
            wav.putShort(right.toShort())
        }
        return wav.array()
    }

    private fun ByteBuffer.putAscii(value: String) {
        put(value.toByteArray(Charsets.US_ASCII))
    }

    private class OneShotLoopbackWavServer(
        port: Int,
        private val wavBytes: ByteArray
    ) : AutoCloseable {
        private val serverSocket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("127.0.0.1", port))
            soTimeout = (SERVER_RESPONSE_TIMEOUT_SECONDS * 1_000).toInt()
        }
        private val responseLatch = CountDownLatch(1)
        private val requestFailure = AtomicReference<Throwable?>(null)
        val requestLine = AtomicReference<String?>(null)
        val failure: AtomicReference<Throwable?>
            get() = requestFailure

        private val worker = Thread({
            try {
                serverSocket.accept().use { client ->
                    client.soTimeout = (SERVER_RESPONSE_TIMEOUT_SECONDS * 1_000).toInt()
                    val reader = BufferedReader(
                        InputStreamReader(client.getInputStream(), Charsets.US_ASCII)
                    )
                    val firstLine = reader.readLine()
                    requestLine.set(firstLine)
                    while (true) {
                        val header = reader.readLine() ?: break
                        if (header.isEmpty()) break
                    }

                    val responseHeaders = (
                        "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: audio/wav\r\n" +
                            "Content-Length: ${wavBytes.size}\r\n" +
                            "Accept-Ranges: none\r\n" +
                            "Connection: close\r\n\r\n"
                        ).toByteArray(Charsets.US_ASCII)
                    client.getOutputStream().apply {
                        write(responseHeaders)
                        write(wavBytes)
                        flush()
                    }
                    responseLatch.countDown()
                }
            } catch (failure: Throwable) {
                requestFailure.set(failure)
                responseLatch.countDown()
            }
        }, "outer-sonic-retry-loopback-server")

        fun start() {
            worker.start()
        }

        fun awaitResponse(timeoutSeconds: Long, unit: TimeUnit): Boolean =
            responseLatch.await(timeoutSeconds, unit)

        override fun close() {
            serverSocket.close()
            if (worker.isAlive) {
                worker.join(SERVER_CLOSE_JOIN_MILLIS)
            }
        }
    }

    private companion object {
        const val SAMPLE_RATE_HZ = 48_000
        const val DURATION_SECONDS = 4
        const val WAV_HEADER_BYTES = 44
        const val PCM_FORMAT_INTEGER = 1
        const val PCM_BITS_PER_SAMPLE = 16
        const val PCM_AMPLITUDE = 1_800
        const val LEFT_FREQUENCY_HZ = 440.0
        const val RIGHT_FREQUENCY_HZ = 660.0
        const val CONTROLLER_TIMEOUT_SECONDS = 20L
        const val CONNECTION_FAILURE_TIMEOUT_SECONDS = 25L
        const val SERVER_RESPONSE_TIMEOUT_SECONDS = 15L
        const val RETRY_READY_TIMEOUT_SECONDS = 15L
        const val SERVER_CLOSE_JOIN_MILLIS = 2_000L
    }
}
