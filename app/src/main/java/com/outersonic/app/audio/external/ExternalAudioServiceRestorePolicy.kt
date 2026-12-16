package com.outersonic.app.audio.external

/**
 * Keeps a user-requested bypass sticky across Android START_STICKY service recreation.
 * A previously enabled Global Output EQ is restored only when the user did not bypass it.
 */
internal object ExternalAudioServiceRestorePolicy {
    fun shouldRestoreGlobalEqualizer(
        globalEqRequested: Boolean,
        bypassed: Boolean
    ): Boolean = globalEqRequested && !bypassed
}
