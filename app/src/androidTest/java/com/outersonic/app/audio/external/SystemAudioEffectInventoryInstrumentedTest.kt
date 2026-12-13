package com.outersonic.app.audio.external

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SystemAudioEffectInventoryInstrumentedTest {

    @Test
    fun platformInventoryQueryReturnsAConsistentReadOnlySnapshot() {
        val inventory = SystemAudioEffectInventoryReader().read()

        assertNotNull(inventory)
        when (inventory.state) {
            SystemAudioEffectInventoryState.AVAILABLE -> {
                assertTrue(inventory.descriptors.isNotEmpty())
                assertEquals(null, inventory.failureType)
            }
            SystemAudioEffectInventoryState.EMPTY -> {
                assertTrue(inventory.descriptors.isEmpty())
                assertEquals(null, inventory.failureType)
            }
            SystemAudioEffectInventoryState.UNAVAILABLE -> {
                assertTrue(inventory.descriptors.isEmpty())
                assertNotNull(inventory.failureType)
            }
        }

        // Discovery does not create or enable an effect and therefore cannot
        // claim that any app audio is being processed.
    }
}
