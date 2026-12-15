package com.outersonic.app.audio.external

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioEffectCapabilityTest {

    @Test
    fun defaultSnapshotIsUnknownAndDoesNotClaimExternalProcessing() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot()

        assertEquals(ExternalAudioProcessingAvailability.UNKNOWN, snapshot.processingAvailability)
        assertEquals(
            "External audio processing has not been checked.",
            snapshot.userFacingSummary
        )
    }

    @Test
    fun advertisedInsertEqualizerRemainsNotVerified() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            inventoryState = SystemAudioEffectInventoryState.AVAILABLE,
            hasInsertEqualizerDescriptor = true
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("not verified"))
    }

    @Test
    fun otherAdvertisedEffectsDoNotImplyInsertEqualizerOrPlaybackProcessing() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            inventoryState = SystemAudioEffectInventoryState.AVAILABLE
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("no insert Equalizer"))
    }

    @Test
    fun emptyInventoryDoesNotProveEveryOemPathIsUnsupported() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            inventoryState = SystemAudioEffectInventoryState.EMPTY
        )

        assertEquals(ExternalAudioProcessingAvailability.UNKNOWN, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("other OEM paths remain unknown"))
    }

    @Test
    fun unavailableInventoryRemainsUnknown() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            inventoryState = SystemAudioEffectInventoryState.UNAVAILABLE
        )

        assertEquals(ExternalAudioProcessingAvailability.UNKNOWN, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("remains unknown"))
    }

    @Test
    fun directSessionEventDoesNotVerifySignalProcessing() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            sessionEventOrigin = ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP,
            sessionEventAction = ExternalAudioSessionEventAction.OPEN
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("sender identity is not authenticated"))
    }

    @Test
    fun authenticatedDirectSenderStillDoesNotVerifySignalProcessing() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            sessionEventOrigin = ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP,
            sessionEventAction = ExternalAudioSessionEventAction.OPEN,
            senderIdentityStatus = ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("effect attachment and signal processing are not verified"))
    }

    @Test
    fun frameworkForwardedEventRetainsWeakerOriginalIdentityBoundary() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            sessionEventOrigin = ExternalAudioSessionEventOrigin.FRAMEWORK_FORWARDER,
            sessionEventAction = ExternalAudioSessionEventAction.OPEN,
            senderIdentityStatus = ExternalAudioSenderIdentityStatus.FRAMEWORK_SOURCE_METADATA_ONLY
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("original source identity is not authenticated"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun frameworkForwardedEventCannotClaimDirectSenderAuthentication() {
        ExternalAudioEffectCapabilitySnapshot(
            sessionEventOrigin = ExternalAudioSessionEventOrigin.FRAMEWORK_FORWARDER,
            sessionEventAction = ExternalAudioSessionEventAction.OPEN,
            senderIdentityStatus = ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun frameworkOnlyMetadataCannotBeAssignedToDirectSourceEvent() {
        ExternalAudioEffectCapabilitySnapshot(
            sessionEventOrigin = ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP,
            sessionEventAction = ExternalAudioSessionEventAction.OPEN,
            senderIdentityStatus = ExternalAudioSenderIdentityStatus.FRAMEWORK_SOURCE_METADATA_ONLY
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun insertEqualizerCannotBeReportedWithoutAnAvailableInventory() {
        ExternalAudioEffectCapabilitySnapshot(hasInsertEqualizerDescriptor = true)
    }

    @Test
    fun enabledEngineDoesNotVerifyThirdPartySignalPath() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            effectControlState = ExternalAudioEffectControlState.CONTROL_ACQUIRED,
            effectEnabledState = ExternalAudioEffectEnabledState.ENABLED
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("third-party audio signal path is not verified"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun verifiedSignalPathRequiresEvidenceReference() {
        ExternalAudioEffectCapabilitySnapshot(
            signalPathVerification = ExternalAudioSignalPathVerification.VERIFIED
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun senderIdentityCannotBeReportedWithoutASessionEvent() {
        ExternalAudioEffectCapabilitySnapshot(
            senderIdentityStatus = ExternalAudioSenderIdentityStatus.UNAVAILABLE
        )
    }

    @Test
    fun disabledEffectEngineDoesNotClaimAnyThirdPartyProcessing() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            effectEnabledState = ExternalAudioEffectEnabledState.DISABLED
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("reports disabled"))
    }

    @Test
    fun controlNotAcquiredIsReportedSeparatelyFromEnabledState() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            effectControlState = ExternalAudioEffectControlState.CONTROL_NOT_ACQUIRED
        )

        assertEquals(ExternalAudioProcessingAvailability.NOT_VERIFIED, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("has not acquired effect control"))
    }

    @Test
    fun verifiedSignalPathRequiresAndReportsEvidence() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            signalPathVerification = ExternalAudioSignalPathVerification.VERIFIED,
            signalPathEvidence = ExternalAudioSignalPathEvidence("lab-report-001")
        )

        assertEquals(ExternalAudioProcessingAvailability.VERIFIED, snapshot.processingAvailability)
        assertEquals(
            "Signal path verified using recorded test evidence.",
            snapshot.userFacingSummary
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun failedSignalPathVerificationAlsoRequiresEvidence() {
        ExternalAudioEffectCapabilitySnapshot(
            signalPathVerification = ExternalAudioSignalPathVerification.FAILED
        )
    }

    @Test
    fun unsupportedPathHasExplicitReason() {
        val snapshot = ExternalAudioEffectCapabilitySnapshot(
            unsupportedReason = ExternalAudioUnsupportedReason.OUTPUT_ROUTE_UNSUPPORTED
        )

        assertEquals(ExternalAudioProcessingAvailability.UNSUPPORTED, snapshot.processingAvailability)
        assertTrue(snapshot.userFacingSummary.contains("output route unsupported"))
    }
}
