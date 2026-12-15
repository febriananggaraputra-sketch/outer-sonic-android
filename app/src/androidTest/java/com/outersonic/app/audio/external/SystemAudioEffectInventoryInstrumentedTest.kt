package com.outersonic.app.audio.external

import android.media.audiofx.AudioEffect
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SystemAudioEffectInventoryInstrumentedTest {

    @Test
    fun mapsAllPublicAndroidAudioEffectTypeUuids() {
        val dynamicsProcessingType = AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING
        val hapticGeneratorType = AudioEffect.EFFECT_TYPE_HAPTIC_GENERATOR
        fun map(type: java.util.UUID) = mapPlatformAudioEffectType(
            type,
            dynamicsProcessingType,
            hapticGeneratorType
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
            map(AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING)
        )
        assertEquals(
            PlatformAudioEffectType.LOUDNESS_ENHANCER,
            map(AudioEffect.EFFECT_TYPE_LOUDNESS_ENHANCER)
        )
        assertEquals(
            PlatformAudioEffectType.HAPTIC_GENERATOR,
            map(AudioEffect.EFFECT_TYPE_HAPTIC_GENERATOR)
        )
    }

    @Test
    fun versionedEffectTypesRemainOtherWhenTheirUuidIsNotAvailable() {
        fun mapWithoutVersionedTypes(type: java.util.UUID) =
            mapPlatformAudioEffectType(type, dynamicsProcessingType = null, hapticGeneratorType = null)
        fun mapWithDynamicsOnly(type: java.util.UUID) = mapPlatformAudioEffectType(
            type,
            dynamicsProcessingType = AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING,
            hapticGeneratorType = null
        )

        assertEquals(
            PlatformAudioEffectType.OTHER,
            mapWithoutVersionedTypes(AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING)
        )
        assertEquals(
            PlatformAudioEffectType.OTHER,
            mapWithDynamicsOnly(AudioEffect.EFFECT_TYPE_HAPTIC_GENERATOR)
        )
        assertEquals(
            PlatformAudioEffectType.DYNAMICS_PROCESSING,
            mapWithDynamicsOnly(AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING)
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
