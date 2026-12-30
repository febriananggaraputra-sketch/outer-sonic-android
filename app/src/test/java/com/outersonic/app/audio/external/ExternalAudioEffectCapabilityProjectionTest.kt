package com.outersonic.app.audio.external

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioEffectCapabilityProjectionTest {

    @Test
    fun missingInventoryAndControllerRemainUnknown() {
        val capability = projectExternalAudioEffectCapability(
            status = ExternalAudioStatusSnapshot(),
            inventory = null
        )

        assertEquals(ExternalAudioProcessingAvailability.UNKNOWN, capability.processingAvailability)
        assertEquals(ExternalAudioEffectControlState.NOT_CREATED, capability.effectControlState)
        assertEquals(ExternalAudioEffectEnabledState.UNKNOWN, capability.effectEnabledState)
        assertEquals(ExternalAudioSignalPathVerification.NOT_VERIFIED, capability.signalPathVerification)
    }

    @Test
    fun advertisedInsertEqualizerOnlyProducesNotVerifiedAvailability() {
        val inventory = SystemAudioEffectInventory.fromDescriptors(
            listOf(
                PlatformAudioEffectDescriptor(
                    type = PlatformAudioEffectType.EQUALIZER,
                    typeUuid = "type-eq",
                    implementationUuid = "impl-eq",
                    connectionMode = PlatformAudioEffectConnectionMode.INSERT,
                    name = "Platform Equalizer",
                    implementor = "Test OEM"
                )
            )
        )

        val capability = projectExternalAudioEffectCapability(
            status = ExternalAudioStatusSnapshot(),
            inventory = inventory
        )

        assertTrue(capability.hasInsertEqualizerDescriptor)
        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, capability.processingAvailability)
        assertEquals(ExternalAudioEffectControlState.NOT_CREATED, capability.effectControlState)
        assertEquals(ExternalAudioSignalPathVerification.NOT_VERIFIED, capability.signalPathVerification)
        assertTrue(capability.userFacingSummary.contains("not verified"))
    }

    @Test
    fun acquiredGlobalControllerReportsEngineEnabledButNotSignalPathVerified() {
        val capability = projectExternalAudioEffectCapability(
            status = ExternalAudioStatusSnapshot(
                globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED
                )
            ),
            inventory = null
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, capability.processingAvailability)
        assertEquals(ExternalAudioEffectControlState.CONTROL_ACQUIRED, capability.effectControlState)
        assertEquals(ExternalAudioEffectEnabledState.ENABLED, capability.effectEnabledState)
        assertEquals(ExternalAudioSignalPathVerification.NOT_VERIFIED, capability.signalPathVerification)
        assertTrue(capability.userFacingSummary.contains("third-party audio signal path is not verified"))
    }

    @Test
    fun activeAppSessionTakesPrecedenceOverClosedGlobalFallback() {
        val capability = projectExternalAudioEffectCapability(
            status = ExternalAudioStatusSnapshot(
                appAudioSessionEqualizers = listOf(
                    AppAudioSessionEqualizerSnapshot(
                        packageName = "com.example.player",
                        appLabel = "Example Player",
                        audioSessionId = 42,
                        state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
                        message = "Control acquired"
                    )
                ),
                globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.CLOSED
                )
            ),
            inventory = null
        )

        assertEquals(ExternalAudioEffectControlState.CONTROL_ACQUIRED, capability.effectControlState)
        assertEquals(ExternalAudioEffectEnabledState.ENABLED, capability.effectEnabledState)
        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, capability.processingAvailability)
    }

    @Test
    fun bypassedControllerIsReportedDisabledWithoutClaimingUnsupported() {
        val capability = projectExternalAudioEffectCapability(
            status = ExternalAudioStatusSnapshot(
                globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.BYPASSED
                )
            ),
            inventory = null
        )

        assertEquals(ExternalAudioEffectControlState.CONTROL_ACQUIRED, capability.effectControlState)
        assertEquals(ExternalAudioEffectEnabledState.DISABLED, capability.effectEnabledState)
        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, capability.processingAvailability)
        assertFalse(capability.userFacingSummary.contains("is unsupported"))
    }

    @Test
    fun authenticatedSessionEventRemainsSeparateFromSignalPathProof() {
        val capability = projectExternalAudioEffectCapability(
            status = ExternalAudioStatusSnapshot(
                sessionEventOrigin = ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP,
                sessionEventAction = ExternalAudioSessionEventAction.OPEN,
                senderIdentityStatus =
                    ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER
            ),
            inventory = null
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, capability.processingAvailability)
        assertEquals(ExternalAudioSignalPathVerification.NOT_VERIFIED, capability.signalPathVerification)
        assertTrue(capability.sessionEventSummary.contains("direct sender authenticated"))
    }
}
