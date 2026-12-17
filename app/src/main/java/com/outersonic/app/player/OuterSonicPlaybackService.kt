package com.outersonic.app.player

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioTrackAudioOutput
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.outersonic.app.audio.OuterSonicAudioEngine
import com.outersonic.app.audio.PlaybackEqualizerSettingsStore
import com.outersonic.app.audio.OsVirtualSurroundProcessor
import com.outersonic.app.audio.TenBandEqualizerProcessor
import com.outersonic.app.device.OutputDevice
import com.outersonic.app.device.OutputDeviceKindMapper
import java.util.concurrent.atomic.AtomicReference

/**
 * Owns the app's playback engine so audio can continue when the UI is not visible.
 *
 * The service provides MediaSession controls, the supported PCM DSP chain,
 * and route observation for the AudioTrack used by the Internal Player.
 */
@UnstableApi
class OuterSonicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var equalizerProcessor: TenBandEqualizerProcessor? = null
    private var equalizerSettingsStore: PlaybackEqualizerSettingsStore? = null
    private var virtualSurroundProcessor: OsVirtualSurroundProcessor? = null

    override fun onCreate() {
        super.onCreate()
        OuterSonicAudioEngine.updateRoutedOutputs(null)

        val settingsStore = PlaybackEqualizerSettingsStore(this)
        val processor = TenBandEqualizerProcessor()
        // Restore before creating the Media3 audio sink, so the first PCM buffer
        // receives the user's last saved EQ state rather than a flat default.
        settingsStore.load()?.let(processor::applySettingsSnapshot)
        processor.onSettingsChanged = settingsStore::save

        val surroundProcessor = OsVirtualSurroundProcessor()
        settingsStore.loadOsUltraSettings()?.let { saved ->
            surroundProcessor.setEnabled(saved.enabled)
            surroundProcessor.setIntensityPercent(saved.intensityPercent)
        }
        surroundProcessor.onSettingsChanged = settingsStore::saveOsUltraSettings

        equalizerProcessor = processor
        equalizerSettingsStore = settingsStore
        virtualSurroundProcessor = surroundProcessor
        OuterSonicAudioEngine.attach(processor)
        OuterSonicAudioEngine.attachVirtualSurround(surroundProcessor)

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean
            ): AudioSink? {
                val outputProvider = RoutingAwareAudioOutputProvider(context) { outputs ->
                    OuterSonicAudioEngine.updateRoutedOutputs(outputs)
                }
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                    .setAudioProcessors(arrayOf(processor, surroundProcessor))
                    .setAudioOutputProvider(outputProvider)
                    .build()
            }
        }

        val player = ExoPlayer.Builder(this, renderersFactory).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
        }

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        equalizerProcessor?.let { processor ->
            // Flush the latest complete snapshot before the service relinquishes
            // ownership. Normal edits are also persisted by the change observer.
            equalizerSettingsStore?.save(processor.snapshot())
            processor.onSettingsChanged = null
        }
        virtualSurroundProcessor?.let { processor ->
            equalizerSettingsStore?.saveOsUltraSettings(processor.snapshot())
            processor.onSettingsChanged = null
        }
        mediaSession?.let { session ->
            session.player.release()
            session.release()
        }
        mediaSession = null
        OuterSonicAudioEngine.detach(equalizerProcessor)
        OuterSonicAudioEngine.detachVirtualSurround(virtualSurroundProcessor)
        OuterSonicAudioEngine.updateRoutedOutputs(null)
        equalizerProcessor = null
        equalizerSettingsStore = null
        virtualSurroundProcessor = null
        super.onDestroy()
    }
}

/**
 * Observes the AudioTrack actually created for Media3 playback.
 *
 * Android's routed-device query is valid while the track is playing. The
 * forwarding wrappers preserve Media3 output behavior while publishing only
 * route changes; no preferred output is forced by this provider.
 */
@UnstableApi
private class RoutingAwareAudioOutputProvider(
    context: Context,
    private val onRoutedOutputsChanged: (List<OutputDevice>?) -> Unit
) : ForwardingAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build()) {

    private val callbackHandler = Handler(Looper.getMainLooper())
    private val activeRouteOwner = AtomicReference<Any?>(null)

    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
        val output = super.getAudioOutput(config)
        val audioTrackOutput = output as? AudioTrackAudioOutput ?: return output
        val track = audioTrackOutput.audioTrack
        val routeOwner = Any()
        activeRouteOwner.set(routeOwner)
        val lastRouteSignature = AtomicReference<String?>(null)

        fun publishRoutedOutputs() {
            if (activeRouteOwner.get() !== routeOwner) return
            val routedOutputs = readRoutedOutputs(track)
            val signature = routedOutputs
                ?.joinToString(separator = "|") { "${it.androidType}:${it.name}" }
                ?: "unknown"

            if (lastRouteSignature.getAndSet(signature) != signature) {
                onRoutedOutputsChanged(routedOutputs)
            }
        }

        val routingListener = AudioRouting.OnRoutingChangedListener {
            publishRoutedOutputs()
        }
        track.addOnRoutingChangedListener(routingListener, callbackHandler)
        publishRoutedOutputs()

        return object : ForwardingAudioOutput(output) {
            override fun play() {
                super.play()
                publishRoutedOutputs()
            }

            override fun write(
                buffer: java.nio.ByteBuffer,
                encodedAccessUnitCount: Int,
                presentationTimeUs: Long
            ): Boolean {
                val handled = super.write(buffer, encodedAccessUnitCount, presentationTimeUs)
                publishRoutedOutputs()
                return handled
            }

            override fun release() {
                track.removeOnRoutingChangedListener(routingListener)
                if (activeRouteOwner.compareAndSet(routeOwner, null)) {
                    onRoutedOutputsChanged(null)
                }
                super.release()
            }
        }
    }

    @SuppressLint("NewApi")
    private fun readRoutedOutputs(track: AudioTrack): List<OutputDevice>? {
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) return null

        val routedDevices = if (Build.VERSION.SDK_INT >= 36) {
            track.routedDevices
        } else {
            listOfNotNull(track.routedDevice)
        }
        return routedDevices
            .map(OutputDeviceKindMapper::toOutputDevice)
            .takeIf { it.isNotEmpty() }
    }
}
