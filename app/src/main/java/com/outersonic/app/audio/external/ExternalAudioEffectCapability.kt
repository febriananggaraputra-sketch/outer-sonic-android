package com.outersonic.app.audio.external

/**
 * Origin of an OPEN/CLOSE event for an audio-effect control session.
 *
 * A framework-forwarded event is deliberately distinct from a direct event:
 * the framework hop does not authenticate the original source application.
 */
enum class ExternalAudioSessionEventOrigin {
    NONE,
    DIRECT_SOURCE_APP,
    FRAMEWORK_FORWARDER
}

enum class ExternalAudioSessionEventAction {
    NONE,
    OPEN,
    CLOSE
}

enum class ExternalAudioSenderIdentityStatus {
    NOT_CHECKED,
    AUTHENTICATED_DIRECT_SENDER,
    FRAMEWORK_SOURCE_METADATA_ONLY,
    UNAVAILABLE,
    REJECTED
}

enum class ExternalAudioEffectControlState {
    NOT_CREATED,
    CONTROL_ACQUIRED,
    CONTROL_NOT_ACQUIRED,
    UNAVAILABLE
}

enum class ExternalAudioEffectEnabledState {
    UNKNOWN,
    ENABLED,
    DISABLED,
    UNAVAILABLE
}

enum class ExternalAudioSignalPathVerification {
    NOT_VERIFIED,
    VERIFIED,
    FAILED
}

enum class ExternalAudioProcessingAvailability {
    UNKNOWN,
    NOT_VERIFIED,
    VERIFIED,
    VERIFICATION_FAILED,
    UNSUPPORTED
}

enum class ExternalAudioUnsupportedReason {
    ANDROID_PUBLIC_API_NOT_AVAILABLE,
    OEM_INTEGRATION_NOT_AVAILABLE,
    SOURCE_SESSION_NOT_AVAILABLE,
    OUTPUT_ROUTE_UNSUPPORTED,
    OTHER
}

/**
 * Evidence reference for a controlled signal-path verification record.
 * It should point to a test report/measurement, not to audio content or private data.
 */
data class ExternalAudioSignalPathEvidence internal constructor(
    val reference: String
) {
    init {
        require(reference.isNotBlank()) {
            "Signal-path evidence reference must not be blank."
        }
    }
}

/**
 * Evidence snapshot for cross-app audio processing.
 *
 * Each layer is tracked independently. Discovering a descriptor, observing a session
 * event, authenticating a sender, acquiring effect control, or observing an enabled
 * engine never implies that third-party audio is actually being processed.
 */
data class ExternalAudioEffectCapabilitySnapshot(
    val inventoryState: SystemAudioEffectInventoryState? = null,
    val hasInsertEqualizerDescriptor: Boolean = false,
    val sessionEventOrigin: ExternalAudioSessionEventOrigin =
        ExternalAudioSessionEventOrigin.NONE,
    val sessionEventAction: ExternalAudioSessionEventAction =
        ExternalAudioSessionEventAction.NONE,
    val senderIdentityStatus: ExternalAudioSenderIdentityStatus =
        ExternalAudioSenderIdentityStatus.NOT_CHECKED,
    val effectControlState: ExternalAudioEffectControlState =
        ExternalAudioEffectControlState.NOT_CREATED,
    val effectEnabledState: ExternalAudioEffectEnabledState =
        ExternalAudioEffectEnabledState.UNKNOWN,
    val signalPathVerification: ExternalAudioSignalPathVerification =
        ExternalAudioSignalPathVerification.NOT_VERIFIED,
    val signalPathEvidence: ExternalAudioSignalPathEvidence? = null,
    val unsupportedReason: ExternalAudioUnsupportedReason? = null
) {
    init {
        require(!hasInsertEqualizerDescriptor ||
            inventoryState == SystemAudioEffectInventoryState.AVAILABLE) {
            "An insert Equalizer descriptor requires an available inventory snapshot."
        }
        require((sessionEventOrigin == ExternalAudioSessionEventOrigin.NONE) ==
            (sessionEventAction == ExternalAudioSessionEventAction.NONE)) {
            "Session event origin and action must either both be present or both be NONE."
        }
        require(
            sessionEventOrigin != ExternalAudioSessionEventOrigin.NONE ||
                senderIdentityStatus == ExternalAudioSenderIdentityStatus.NOT_CHECKED
        ) {
            "Sender identity cannot be reported when no session event was observed."
        }
        require(
            senderIdentityStatus != ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER ||
                sessionEventOrigin == ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP
        ) {
            "Direct sender authentication can only describe a direct source-app event."
        }
        require(
            senderIdentityStatus != ExternalAudioSenderIdentityStatus.FRAMEWORK_SOURCE_METADATA_ONLY ||
                sessionEventOrigin == ExternalAudioSessionEventOrigin.FRAMEWORK_FORWARDER
        ) {
            "Framework source metadata can only describe a framework-forwarded event."
        }
        require(
            sessionEventOrigin != ExternalAudioSessionEventOrigin.FRAMEWORK_FORWARDER ||
                senderIdentityStatus != ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER
        ) {
            "A forwarded framework event must not be labelled as direct source authentication."
        }

        when (signalPathVerification) {
            ExternalAudioSignalPathVerification.NOT_VERIFIED -> require(signalPathEvidence == null) {
                "Unverified signal paths cannot carry verification evidence."
            }
            ExternalAudioSignalPathVerification.VERIFIED,
            ExternalAudioSignalPathVerification.FAILED -> require(signalPathEvidence != null) {
                "A verification result requires an evidence reference."
            }
        }
        require(
            signalPathVerification != ExternalAudioSignalPathVerification.VERIFIED ||
                unsupportedReason == null
        ) {
            "A verified signal path cannot simultaneously be marked unsupported."
        }
    }

    /** Overall conclusion derived only from explicit evidence, never from a descriptor alone. */
    val processingAvailability: ExternalAudioProcessingAvailability
        get() = when {
            signalPathVerification == ExternalAudioSignalPathVerification.VERIFIED ->
                ExternalAudioProcessingAvailability.VERIFIED
            signalPathVerification == ExternalAudioSignalPathVerification.FAILED ->
                ExternalAudioProcessingAvailability.VERIFICATION_FAILED
            unsupportedReason != null ->
                ExternalAudioProcessingAvailability.UNSUPPORTED
            hasAnyCapabilityEvidence ->
                ExternalAudioProcessingAvailability.NOT_VERIFIED
            else -> ExternalAudioProcessingAvailability.UNKNOWN
        }

    private val hasAnyCapabilityEvidence: Boolean
        get() = inventoryState == SystemAudioEffectInventoryState.AVAILABLE ||
            sessionEventOrigin != ExternalAudioSessionEventOrigin.NONE ||
            effectControlState != ExternalAudioEffectControlState.NOT_CREATED ||
            effectEnabledState != ExternalAudioEffectEnabledState.UNKNOWN

    /**
     * Plain-language status with explicit boundaries between framework/engine state
     * and actual audio signal-path proof.
     */
    val userFacingSummary: String
        get() = when (processingAvailability) {
            ExternalAudioProcessingAvailability.VERIFIED ->
                "Signal path verified using recorded test evidence."
            ExternalAudioProcessingAvailability.VERIFICATION_FAILED ->
                "Signal-path verification failed; external audio processing is not confirmed."
            ExternalAudioProcessingAvailability.UNSUPPORTED ->
                "External audio processing is unsupported on this integration path: " +
                    unsupportedReason.displayLabel()
            ExternalAudioProcessingAvailability.UNKNOWN -> when (inventoryState) {
                SystemAudioEffectInventoryState.EMPTY ->
                    "Android reported no platform audio-effect descriptors; other OEM paths remain unknown."
                SystemAudioEffectInventoryState.UNAVAILABLE ->
                    "Android did not provide an effect inventory; external processing remains unknown."
                else -> "External audio processing has not been checked."
            }
            ExternalAudioProcessingAvailability.NOT_VERIFIED -> when {
                effectEnabledState == ExternalAudioEffectEnabledState.ENABLED ->
                    "The effect engine reports enabled; the third-party audio signal path is not verified."
                effectEnabledState == ExternalAudioEffectEnabledState.DISABLED ->
                    "The effect engine reports disabled; the third-party signal path is not verified."
                effectEnabledState == ExternalAudioEffectEnabledState.UNAVAILABLE ->
                    "The effect engine enabled state is unavailable; the signal path is not verified."
                effectControlState == ExternalAudioEffectControlState.CONTROL_ACQUIRED ->
                    "Effect control is acquired; third-party audio processing is not verified."
                effectControlState == ExternalAudioEffectControlState.CONTROL_NOT_ACQUIRED ->
                    "This instance has not acquired effect control; third-party audio processing is not verified."
                effectControlState == ExternalAudioEffectControlState.UNAVAILABLE ->
                    "Effect control state is unavailable; third-party audio processing is not verified."
                sessionEventOrigin == ExternalAudioSessionEventOrigin.FRAMEWORK_FORWARDER ->
                    "A framework-forwarded session event was observed; original source identity is not authenticated."
                sessionEventOrigin == ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP &&
                    senderIdentityStatus == ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER ->
                    "A direct source session event was authenticated; effect attachment and signal processing are not verified."
                sessionEventOrigin == ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP ->
                    "A direct source session event was observed; sender identity is not authenticated."
                inventoryState == SystemAudioEffectInventoryState.AVAILABLE &&
                    hasInsertEqualizerDescriptor ->
                    "Android advertises an insert Equalizer; third-party session access and signal processing are not verified."
                inventoryState == SystemAudioEffectInventoryState.AVAILABLE ->
                    "Android advertises audio effects, but no insert Equalizer was found; third-party processing is not verified."
                else -> "Some external-audio capability evidence exists; the signal path is not verified."
            }
        }

    val sessionEventSummary: String
        get() {
            if (sessionEventOrigin == ExternalAudioSessionEventOrigin.NONE) {
                return "No external source-app session event has been observed."
            }
            val actionLabel = when (sessionEventAction) {
                ExternalAudioSessionEventAction.OPEN -> "OPEN"
                ExternalAudioSessionEventAction.CLOSE -> "CLOSE"
                ExternalAudioSessionEventAction.NONE -> "UNKNOWN"
            }
            val senderLabel = when (senderIdentityStatus) {
                ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER ->
                    "direct sender authenticated by Android"
                ExternalAudioSenderIdentityStatus.FRAMEWORK_SOURCE_METADATA_ONLY ->
                    "framework metadata only; original sender not authenticated"
                ExternalAudioSenderIdentityStatus.UNAVAILABLE -> "sender identity unavailable"
                ExternalAudioSenderIdentityStatus.REJECTED -> "sender identity rejected"
                ExternalAudioSenderIdentityStatus.NOT_CHECKED -> "sender identity not checked"
            }
            return "Last session event: $actionLabel · $senderLabel. Effect attachment and signal processing are not verified."
        }

    private fun ExternalAudioUnsupportedReason?.displayLabel(): String = when (this) {
        ExternalAudioUnsupportedReason.ANDROID_PUBLIC_API_NOT_AVAILABLE ->
            "Android public API unavailable"
        ExternalAudioUnsupportedReason.OEM_INTEGRATION_NOT_AVAILABLE ->
            "OEM integration unavailable"
        ExternalAudioUnsupportedReason.SOURCE_SESSION_NOT_AVAILABLE ->
            "source audio session unavailable"
        ExternalAudioUnsupportedReason.OUTPUT_ROUTE_UNSUPPORTED ->
            "output route unsupported"
        ExternalAudioUnsupportedReason.OTHER -> "reason not specified"
        null -> "reason unknown"
    }
}


/**
 * Builds a conservative live capability snapshot from platform inventory and effect
 * controller telemetry. This projection never marks the signal path verified: only a
 * separately reviewed physical signal-path record may do that.
 */
internal fun projectExternalAudioEffectCapability(
    status: ExternalAudioStatusSnapshot,
    inventory: SystemAudioEffectInventory?
): ExternalAudioEffectCapabilitySnapshot {
    val activeAppSession = status.appAudioSessionEqualizers.firstOrNull {
        it.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
            it.state == LegacyGlobalEqualizerState.BYPASSED
    }
    val activeGlobalController = status.globalOutputEqualizer.state.let {
        it == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
            it == LegacyGlobalEqualizerState.BYPASSED
    }
    val selectedControllerState = when {
        activeAppSession != null -> activeAppSession.state
        activeGlobalController -> status.globalOutputEqualizer.state
        else -> status.appAudioSessionEqualizers.firstOrNull {
            it.state != LegacyGlobalEqualizerState.NOT_ATTEMPTED &&
                it.state != LegacyGlobalEqualizerState.CLOSED
        }?.state ?: status.globalOutputEqualizer.state
    }

    val controlState = when (selectedControllerState) {
        LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
        LegacyGlobalEqualizerState.BYPASSED ->
            ExternalAudioEffectControlState.CONTROL_ACQUIRED
        LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED,
        LegacyGlobalEqualizerState.CONTROL_LOST ->
            ExternalAudioEffectControlState.CONTROL_NOT_ACQUIRED
        LegacyGlobalEqualizerState.UNSUPPORTED,
        LegacyGlobalEqualizerState.ERROR ->
            ExternalAudioEffectControlState.UNAVAILABLE
        LegacyGlobalEqualizerState.NOT_ATTEMPTED,
        LegacyGlobalEqualizerState.CLOSED ->
            ExternalAudioEffectControlState.NOT_CREATED
    }
    val enabledState = when (selectedControllerState) {
        LegacyGlobalEqualizerState.CONTROL_ACQUIRED ->
            ExternalAudioEffectEnabledState.ENABLED
        LegacyGlobalEqualizerState.BYPASSED ->
            ExternalAudioEffectEnabledState.DISABLED
        LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED,
        LegacyGlobalEqualizerState.CONTROL_LOST,
        LegacyGlobalEqualizerState.UNSUPPORTED,
        LegacyGlobalEqualizerState.ERROR ->
            ExternalAudioEffectEnabledState.UNAVAILABLE
        LegacyGlobalEqualizerState.NOT_ATTEMPTED,
        LegacyGlobalEqualizerState.CLOSED ->
            ExternalAudioEffectEnabledState.UNKNOWN
    }

    val availableInventory = inventory?.takeIf {
        it.state == SystemAudioEffectInventoryState.AVAILABLE
    }
    return ExternalAudioEffectCapabilitySnapshot(
        inventoryState = inventory?.state,
        hasInsertEqualizerDescriptor = availableInventory?.hasInsertEqualizer == true,
        sessionEventOrigin = status.sessionEventOrigin,
        sessionEventAction = status.sessionEventAction,
        senderIdentityStatus = status.senderIdentityStatus,
        effectControlState = controlState,
        effectEnabledState = enabledState,
        signalPathVerification = ExternalAudioSignalPathVerification.NOT_VERIFIED
    )
}
