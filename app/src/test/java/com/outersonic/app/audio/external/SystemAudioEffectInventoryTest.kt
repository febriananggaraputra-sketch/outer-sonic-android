package com.outersonic.app.audio.external

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemAudioEffectInventoryTest {

    @Test
    fun recognizesAdvertisedInsertEqualizerWithoutClaimingPlayback() {
        val inventory = SystemAudioEffectInventory.fromDescriptors(
            listOf(descriptor(PlatformAudioEffectType.EQUALIZER))
        )

        assertEquals(SystemAudioEffectInventoryState.AVAILABLE, inventory.state)
        assertTrue(inventory.hasInsertEqualizer)
        assertEquals(1, inventory.descriptors.size)
    }

    @Test
    fun nonInsertEqualizerModesAreNotClassifiedAsInsertEqualizers() {
        val inventory = SystemAudioEffectInventory.fromDescriptors(
            listOf(
                descriptor(
                    type = PlatformAudioEffectType.EQUALIZER,
                    mode = PlatformAudioEffectConnectionMode.AUXILIARY
                ),
                descriptor(
                    type = PlatformAudioEffectType.EQUALIZER,
                    mode = PlatformAudioEffectConnectionMode.POST_PROCESSING
                ),
                descriptor(
                    type = PlatformAudioEffectType.EQUALIZER,
                    mode = PlatformAudioEffectConnectionMode.PRE_PROCESSING
                )
            )
        )

        assertFalse(inventory.hasInsertEqualizer)
    }

    @Test
    fun mapsAllDocumentedPlatformConnectionModesAndPreservesUnknownValues() {
        assertEquals(
            PlatformAudioEffectConnectionMode.INSERT,
            PlatformAudioEffectConnectionMode.fromPlatformValue("Insert")
        )
        assertEquals(
            PlatformAudioEffectConnectionMode.AUXILIARY,
            PlatformAudioEffectConnectionMode.fromPlatformValue("Auxiliary")
        )
        assertEquals(
            PlatformAudioEffectConnectionMode.POST_PROCESSING,
            PlatformAudioEffectConnectionMode.fromPlatformValue("Post Processing")
        )
        assertEquals(
            PlatformAudioEffectConnectionMode.PRE_PROCESSING,
            PlatformAudioEffectConnectionMode.fromPlatformValue("Pre Processing")
        )
        assertEquals(
            PlatformAudioEffectConnectionMode.UNKNOWN,
            PlatformAudioEffectConnectionMode.fromPlatformValue("Vendor-specific mode")
        )
    }

    @Test
    fun unrelatedEffectsDoNotImplyEqualizerAvailability() {
        val inventory = SystemAudioEffectInventory.fromDescriptors(
            listOf(descriptor(PlatformAudioEffectType.BASS_BOOST))
        )

        assertEquals(SystemAudioEffectInventoryState.AVAILABLE, inventory.state)
        assertFalse(inventory.hasInsertEqualizer)
    }

    @Test
    fun emptyInventoryIsDistinctFromUnavailableQuery() {
        val empty = SystemAudioEffectInventory.fromDescriptors(emptyList())
        val unavailable = SystemAudioEffectInventory.unavailable("IllegalStateException")

        assertEquals(SystemAudioEffectInventoryState.EMPTY, empty.state)
        assertEquals(SystemAudioEffectInventoryState.UNAVAILABLE, unavailable.state)
        assertEquals("IllegalStateException", unavailable.failureType)
        assertFalse(unavailable.hasInsertEqualizer)
    }

    private fun descriptor(
        type: PlatformAudioEffectType,
        mode: PlatformAudioEffectConnectionMode = PlatformAudioEffectConnectionMode.INSERT
    ) = PlatformAudioEffectDescriptor(
        type = type,
        typeUuid = "test-type-uuid",
        implementationUuid = "test-implementation-uuid",
        connectionMode = mode,
        name = "Test effect",
        implementor = "Test vendor"
    )
}
