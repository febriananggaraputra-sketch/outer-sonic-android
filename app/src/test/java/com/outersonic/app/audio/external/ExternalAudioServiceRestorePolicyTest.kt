package com.outersonic.app.audio.external

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioServiceRestorePolicyTest {
    @Test
    fun restoresPreviouslyRequestedGlobalEqWhenNotBypassed() {
        assertTrue(
            ExternalAudioServiceRestorePolicy.shouldRestoreGlobalEqualizer(
                globalEqRequested = true,
                bypassed = false
            )
        )
    }

    @Test
    fun doesNotRestoreGlobalEqWhenUserBypassedBeforeServiceRestart() {
        assertFalse(
            ExternalAudioServiceRestorePolicy.shouldRestoreGlobalEqualizer(
                globalEqRequested = true,
                bypassed = true
            )
        )
    }

    @Test
    fun doesNotRestoreGlobalEqWhenItWasNeverRequested() {
        assertFalse(
            ExternalAudioServiceRestorePolicy.shouldRestoreGlobalEqualizer(
                globalEqRequested = false,
                bypassed = false
            )
        )
    }

    @Test
    fun doesNotRestoreGlobalEqWhenNeitherRequestedNorActive() {
        assertFalse(
            ExternalAudioServiceRestorePolicy.shouldRestoreGlobalEqualizer(
                globalEqRequested = false,
                bypassed = true
            )
        )
    }
}
