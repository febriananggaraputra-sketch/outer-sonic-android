package com.outersonic.app.audio.external

import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.PresetTier
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyGlobalEqualizerSmokeTest {
    @Test
    fun sessionZeroEffectReturnsAcquiredControlOrAnExplicitUnsupportedState() {
        var controller: LegacyGlobalEqualizerController? = null
        try {
            when (val result = LegacyGlobalEqualizerController.open {}) {
                is LegacyGlobalEqualizerOpenResult.Ready -> {
                    controller = result.controller
                    val preset = EqualizerPreset.entries.first {
                        it.tier == PresetTier.FREE && it.isSelectable
                    }
                    val applied = result.controller.applyPreset(preset)
                    assertTrue(
                        applied.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
                            applied.state == LegacyGlobalEqualizerState.CONTROL_LOST ||
                            applied.state == LegacyGlobalEqualizerState.ERROR
                    )
                    val bypassed = result.controller.bypass()
                    assertTrue(
                        bypassed.state == LegacyGlobalEqualizerState.BYPASSED ||
                            bypassed.state == LegacyGlobalEqualizerState.CONTROL_LOST ||
                            bypassed.state == LegacyGlobalEqualizerState.ERROR
                    )
                    val resumed = result.controller.resume()
                    assertTrue(
                        resumed.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
                            resumed.state == LegacyGlobalEqualizerState.CONTROL_LOST ||
                            resumed.state == LegacyGlobalEqualizerState.ERROR
                    )
                }
                is LegacyGlobalEqualizerOpenResult.Unavailable -> {
                    assertTrue(
                        result.snapshot.state == LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED ||
                            result.snapshot.state == LegacyGlobalEqualizerState.UNSUPPORTED ||
                            result.snapshot.state == LegacyGlobalEqualizerState.ERROR
                    )
                }
            }
        } finally {
            controller?.close()
        }
    }
}
