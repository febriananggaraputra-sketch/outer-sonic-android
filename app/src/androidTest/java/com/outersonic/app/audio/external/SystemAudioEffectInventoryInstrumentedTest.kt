package com.outersonic.app.audio.external

import android.media.audiofx.AudioEffect
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SystemAudioEffectInventoryInstrumentedTest {

    // Stable public AOSP UUID values let this test run on the app's minimum API,
    // even though the corresponding AudioEffect fields were added in later APIs.
    private val dynamicsProcessingType =
        UUID.fromString("7261676f-6d75-7369-6364-28e2fd3ac39e")
    private val hapticGeneratorType =
        UUID.fromString("1411e6d6-aecd-4021-a1cf-a6aceb0d71e5")

    @Test
    fun mapsAllPublicAndroidAudioEffectTypeUuids() {
        fun map(type: UUID) = mapPlatformAudioEffectType(
            type = type,
            dynamicsProcessingType = dynamicsProcessingType,
            hapticGeneratorType = hapticGeneratorType
        )

        assertEquals(
            PlatformAudioEffectType.ACOUSTIC_ECHO_CANCELLER,
            map(AudioEffect.EFFECT_TYPE_AEC)
        )
        assertEquals(
            PlatformAudioEffectType.AUTOMATIC_GAIN_CONTROL,
            map(AudioEffect.EFFECT_TYPE_AGC)
        )
        assertEquals(
            PlatformAudioEffectType.BASS_BOOST,
            map(AudioEffect.EFFECT_TYPE_BASS_BOOST)
        )
        assertEquals(
            PlatformAudioEffectType.ENVIRONMENTAL_REVERB,
            map(AudioEffect.EFFECT_TYPE_ENV_REVERB)
        )
        assertEquals(
            PlatformAudioEffectType.EQUALIZER,
            map(AudioEffect.EFFECT_TYPE_EQUALIZER)
        )
        assertEquals(
            PlatformAudioEffectType.NOISE_SUPPRESSOR,
            map(AudioEffect.EFFECT_TYPE_NS)
        )
        assertEquals(
            PlatformAudioEffectType.PRESET_REVERB,
            map(AudioEffect.EFFECT_TYPE_PRESET_REVERB)
        )
        assertEquals(
            PlatformAudioEffectType.VIRTUALIZER,
            map(AudioEffect.EFFECT_TYPE_VIRTUALIZER)
        )
        assertEquals(
            PlatformAudioEffectType.DYNAMICS_PROCESSING,
            map(dynamicsProcessingType)
        )
        assertEquals(
            PlatformAudioEffectType.LOUDNESS_ENHANCER,
            map(AudioEffect.EFFECT_TYPE_LOUDNESS_ENHANCER)
        )
        assertEquals(
            PlatformAudioEffectType.HAPTIC_GENERATOR,
            map(hapticGeneratorType)
        )
    }

    @Test
    fun versionedEffectTypesRemainOtherWhenTheirUuidIsNotAvailable() {
        assertEquals(
            PlatformAudioEffectType.OTHER,
            mapPlatformAudioEffectType(
                dynamicsProcessingType,
                dynamicsProcessingType = null,
                hapticGeneratorType = null
            )
        )
        assertEquals(
            PlatformAudioEffectType.OTHER,
            mapPlatformAudioEffectType(
                hapticGeneratorType,
                dynamicsProcessingType = dynamicsProcessingType,
                hapticGeneratorType = null
            )
        )
        assertEquals(
            PlatformAudioEffectType.DYNAMICS_PROCESSING,
            mapPlatformAudioEffectType(
                dynamicsProcessingType,
                dynamicsProcessingType = dynamicsProcessingType,
                hapticGeneratorType = null
            )
        )
    }

    @Test
    fun unknownPublicOrVendorUuidRemainsOtherEffect() {
        val unknownType = UUID.fromString("12345678-1234-5678-9abc-def012345678")

        assertEquals(
            PlatformAudioEffectType.OTHER,
            mapPlatformAudioEffectType(
                type = unknownType,
                dynamicsProcessingType = dynamicsProcessingType,
                hapticGeneratorType = hapticGeneratorType
            )
        )
    }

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
