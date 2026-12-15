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

        assertEquals(
            PlatformAudioEffectType.ACOUSTIC_ECHO_CANCELLER,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_AEC, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.AUTOMATIC_GAIN_CONTROL,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_AGC, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.BASS_BOOST,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_BASS_BOOST, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.ENVIRONMENTAL_REVERB,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_ENV_REVERB, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.EQUALIZER,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_EQUALIZER, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.NOISE_SUPPRESSOR,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_NS, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.PRESET_REVERB,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_PRESET_REVERB, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.VIRTUALIZER,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_VIRTUALIZER, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.DYNAMICS_PROCESSING,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.LOUDNESS_ENHANCER,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_LOUDNESS_ENHANCER, dynamicsProcessingType, hapticGeneratorType)
        )
        assertEquals(
            PlatformAudioEffectType.HAPTIC_GENERATOR,
            mapPlatformAudioEffectType(AudioEffect.EFFECT_TYPE_HAPTIC_GENERATOR, dynamicsProcessingType, hapticGeneratorType)
        )
    }

    @Test
    fun versionedEffectTypesRemainOtherWhenTheirUuidIsNotAvailable() {
        assertEquals(
            PlatformAudioEffectType.OTHER,
            mapPlatformAudioEffectType(
                AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING,
                dynamicsProcessingType = null,
                hapticGeneratorType = null
            )
        )
        assertEquals(
            PlatformAudioEffectType.OTHER,
            mapPlatformAudioEffectType(
                AudioEffect.EFFECT_TYPE_HAPTIC_GENERATOR,
                dynamicsProcessingType = AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING,
                hapticGeneratorType = null
            )
        )
        assertEquals(
            PlatformAudioEffectType.DYNAMICS_PROCESSING,
            mapPlatformAudioEffectType(
                AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING,
                dynamicsProcessingType = AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING,
                hapticGeneratorType = null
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
