package com.outersonic.app.audio.external

import android.media.audiofx.AudioEffect
import java.util.UUID

/**
 * Classifies an effect advertised by Android. This is an inventory record only:
 * it does not create, attach, enable, or modify an AudioEffect instance.
 */
enum class PlatformAudioEffectType {
    ACOUSTIC_ECHO_CANCELLER,
    AUTOMATIC_GAIN_CONTROL,
    BASS_BOOST,
    ENVIRONMENTAL_REVERB,
    EQUALIZER,
    NOISE_SUPPRESSOR,
    PRESET_REVERB,
    VIRTUALIZER,
    DYNAMICS_PROCESSING,
    LOUDNESS_ENHANCER,
    HAPTIC_GENERATOR,
    OTHER
}

/**
 * Maps standard Android effect type UUIDs. Versioned types are supplied only when
 * the running Android API level exposes the corresponding public UUID constant.
 */
internal fun mapPlatformAudioEffectType(
    type: UUID,
    dynamicsProcessingType: UUID?,
    hapticGeneratorType: UUID?
): PlatformAudioEffectType = when {
    type == AudioEffect.EFFECT_TYPE_AEC ->
        PlatformAudioEffectType.ACOUSTIC_ECHO_CANCELLER
    type == AudioEffect.EFFECT_TYPE_AGC ->
        PlatformAudioEffectType.AUTOMATIC_GAIN_CONTROL
    type == AudioEffect.EFFECT_TYPE_BASS_BOOST ->
        PlatformAudioEffectType.BASS_BOOST
    type == AudioEffect.EFFECT_TYPE_ENV_REVERB ->
        PlatformAudioEffectType.ENVIRONMENTAL_REVERB
    type == AudioEffect.EFFECT_TYPE_EQUALIZER ->
        PlatformAudioEffectType.EQUALIZER
    type == AudioEffect.EFFECT_TYPE_NS ->
        PlatformAudioEffectType.NOISE_SUPPRESSOR
    type == AudioEffect.EFFECT_TYPE_PRESET_REVERB ->
        PlatformAudioEffectType.PRESET_REVERB
    type == AudioEffect.EFFECT_TYPE_VIRTUALIZER ->
        PlatformAudioEffectType.VIRTUALIZER
    dynamicsProcessingType != null && type == dynamicsProcessingType ->
        PlatformAudioEffectType.DYNAMICS_PROCESSING
    type == AudioEffect.EFFECT_TYPE_LOUDNESS_ENHANCER ->
        PlatformAudioEffectType.LOUDNESS_ENHANCER
    hapticGeneratorType != null && type == hapticGeneratorType ->
        PlatformAudioEffectType.HAPTIC_GENERATOR
    else -> PlatformAudioEffectType.OTHER
}

enum class PlatformAudioEffectConnectionMode {
    INSERT,
    AUXILIARY,
    POST_PROCESSING,
    PRE_PROCESSING,
    UNKNOWN;

    companion object {
        /**
         * Maps the stable string values documented by Android's AudioEffect API.
         * Keeping this mapper pure also makes unknown future/vendor values explicit.
         */
        fun fromPlatformValue(value: String): PlatformAudioEffectConnectionMode = when (value) {
            "Insert" -> INSERT
            "Auxiliary" -> AUXILIARY
            "Post Processing" -> POST_PROCESSING
            "Pre Processing" -> PRE_PROCESSING
            else -> UNKNOWN
        }
    }
}

data class PlatformAudioEffectDescriptor(
    val type: PlatformAudioEffectType,
    val typeUuid: String,
    val implementationUuid: String,
    val connectionMode: PlatformAudioEffectConnectionMode,
    val name: String,
    val implementor: String
)

enum class SystemAudioEffectInventoryState {
    AVAILABLE,
    EMPTY,
    UNAVAILABLE
}

data class SystemAudioEffectInventory(
    val state: SystemAudioEffectInventoryState,
    val descriptors: List<PlatformAudioEffectDescriptor>,
    /** Exception class only; never contains device-specific or audio content data. */
    val failureType: String? = null
) {
    /**
     * True means Android advertises an insert-mode Equalizer implementation.
     * It does not prove an external app session is reachable or audio is processed.
     */
    val hasInsertEqualizer: Boolean
        get() = descriptors.any {
            it.type == PlatformAudioEffectType.EQUALIZER &&
                it.connectionMode == PlatformAudioEffectConnectionMode.INSERT
        }

    companion object {
        fun fromDescriptors(
            descriptors: List<PlatformAudioEffectDescriptor>
        ): SystemAudioEffectInventory {
            val safeDescriptors = descriptors.toList()
            return SystemAudioEffectInventory(
                state = if (safeDescriptors.isEmpty()) {
                    SystemAudioEffectInventoryState.EMPTY
                } else {
                    SystemAudioEffectInventoryState.AVAILABLE
                },
                descriptors = safeDescriptors
            )
        }

        fun unavailable(failureType: String): SystemAudioEffectInventory =
            SystemAudioEffectInventory(
                state = SystemAudioEffectInventoryState.UNAVAILABLE,
                descriptors = emptyList(),
                failureType = failureType.ifBlank { "UnknownFailure" }
            )
    }
}

/**
 * Performs a read-only query of effects registered by the Android audio framework.
 *
 * The result describes platform inventory only. No effect engine is instantiated,
 * no session ID is guessed, and the global output mix is never modified.
 */
class SystemAudioEffectInventoryReader {

    fun read(): SystemAudioEffectInventory = try {
        val descriptors = AudioEffect.queryEffects()
            .orEmpty()
            .map(::toSnapshot)
        SystemAudioEffectInventory.fromDescriptors(descriptors)
    } catch (failure: RuntimeException) {
        SystemAudioEffectInventory.unavailable(
            failureType = failure.javaClass.simpleName
        )
    }

    private fun toSnapshot(
        descriptor: AudioEffect.Descriptor
    ): PlatformAudioEffectDescriptor {
        val typeUuid = descriptor.type.toString()
        // API 28 introduced DynamicsProcessing; API 31 introduced Haptic Generator.
        // Keep version-specific field access inside direct SDK guards for older devices.
        val dynamicsProcessingType = if (android.os.Build.VERSION.SDK_INT >= 28) {
            AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING
        } else {
            null
        }
        val hapticGeneratorType = if (android.os.Build.VERSION.SDK_INT >= 31) {
            AudioEffect.EFFECT_TYPE_HAPTIC_GENERATOR
        } else {
            null
        }
        val type = mapPlatformAudioEffectType(
            type = descriptor.type,
            dynamicsProcessingType = dynamicsProcessingType,
            hapticGeneratorType = hapticGeneratorType
        )
        val connectionMode =
            PlatformAudioEffectConnectionMode.fromPlatformValue(descriptor.connectMode)

        return PlatformAudioEffectDescriptor(
            type = type,
            typeUuid = typeUuid,
            implementationUuid = descriptor.uuid.toString(),
            connectionMode = connectionMode,
            name = descriptor.name.orEmpty(),
            implementor = descriptor.implementor.orEmpty()
        )
    }
}
