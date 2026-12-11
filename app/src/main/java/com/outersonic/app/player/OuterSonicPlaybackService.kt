package com.outersonic.app.player

import androidx.media3.common.AudioAttributes
import androidx.media3.common.util.UnstableApi
import android.content.Context
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.outersonic.app.audio.OuterSonicAudioEngine
import com.outersonic.app.audio.TenBandEqualizerProcessor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Owns the app's playback engine so audio can continue when the UI is not visible.
 *
 * The service provides a MediaSession notification and system media controls.
 * Outer Sonic DSP processors will be attached to the PCM output path in Stage 3.
 */
@OptIn(UnstableApi::class)
class OuterSonicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var equalizerProcessor: TenBandEqualizerProcessor? = null

    override fun onCreate() {
        super.onCreate()

        val processor = TenBandEqualizerProcessor()
        equalizerProcessor = processor
        OuterSonicAudioEngine.attach(processor)

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean
            ): AudioSink? {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                    .setAudioProcessors(arrayOf(processor))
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
        mediaSession?.let { session ->
            session.player.release()
            session.release()
        }
        mediaSession = null
        OuterSonicAudioEngine.detach(equalizerProcessor)
        equalizerProcessor = null
        super.onDestroy()
    }
}
