package com.outersonic.app.audio

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class TenBandEqualizerSettingsObserverTest {
    @Test
    fun publishesPresetAndManualChangesAsCompleteSettingsSnapshots() {
        val processor = TenBandEqualizerProcessor()
        val published = mutableListOf<TenBandEqualizerProcessor.Settings>()
        processor.onSettingsChanged = published::add

        processor.applyPreset(EqualizerPreset.BALANCED_DAILY)
        processor.setBandGainDb(0, 2.5f)

        assertEquals(2, published.size)
        assertEquals(EqualizerPreset.BALANCED_DAILY.gainsDb, published.first().gainsDb)
        assertEquals(2.5f, published.last().gainsDb.first(), 0.0001f)
        assertTrue(published.all { it.gainsDb.size == TenBandEqualizerProcessor.BAND_COUNT })
    }
}
