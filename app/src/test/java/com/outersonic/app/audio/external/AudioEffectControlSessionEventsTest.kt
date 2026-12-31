package com.outersonic.app.audio.external

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioEffectControlSessionEventsTest {

    @Test
    fun acceptsOpenFromTheOsReportedSenderIdentity() {
        val result = validate(action = AudioEffectControlSessionContract.ACTION_OPEN)

        assertTrue(result is AudioEffectControlSessionValidationResult.Accepted)
        val event = (result as AudioEffectControlSessionValidationResult.Accepted).event
        assertEquals(AudioEffectControlSessionAction.OPEN, event.action)
        assertEquals(41, event.sessionId)
        assertEquals("com.example.player", event.packageName)
        assertEquals(10_041, event.senderUid)
    }

    @Test
    fun acceptsCloseWithTheSameAuthenticatedIdentityContract() {
        val result = validate(action = AudioEffectControlSessionContract.ACTION_CLOSE)

        assertTrue(result is AudioEffectControlSessionValidationResult.Accepted)
        val event = (result as AudioEffectControlSessionValidationResult.Accepted).event
        assertEquals(AudioEffectControlSessionAction.CLOSE, event.action)
    }

    @Test
    fun rejectsUnknownAction() {
        assertRejected(
            validate(action = "com.example.UNRELATED"),
            AudioEffectControlSessionRejectionReason.UNSUPPORTED_ACTION
        )
    }

    @Test
    fun rejectsMissingPackageAndSessionExtras() {
        assertRejected(
            validate(packageName = null),
            AudioEffectControlSessionRejectionReason.MISSING_PACKAGE_NAME
        )
        assertRejected(
            validate(sessionId = null),
            AudioEffectControlSessionRejectionReason.MISSING_SESSION_ID
        )
    }

    @Test
    fun rejectsSessionZeroAndNegativeSessionIds() {
        assertRejected(
            validate(sessionId = 0),
            AudioEffectControlSessionRejectionReason.INVALID_SESSION_ID
        )
        assertRejected(
            validate(sessionId = -1),
            AudioEffectControlSessionRejectionReason.INVALID_SESSION_ID
        )
    }

    @Test
    fun rejectsMissingOrPreApi34SenderIdentity() {
        assertRejected(
            validate(senderIdentity = null),
            AudioEffectControlSessionRejectionReason.SENDER_IDENTITY_UNAVAILABLE
        )
        assertRejected(
            validate(senderIdentity = identity(apiLevel = 33)),
            AudioEffectControlSessionRejectionReason.SENDER_IDENTITY_API_UNSUPPORTED
        )
    }

    @Test
    fun rejectsMissingSenderPackageAndPackageMismatch() {
        assertRejected(
            validate(senderIdentity = identity(packageName = null)),
            AudioEffectControlSessionRejectionReason.MISSING_SENDER_PACKAGE
        )
        assertRejected(
            validate(senderIdentity = identity(packageName = "com.example.impostor")),
            AudioEffectControlSessionRejectionReason.SENDER_PACKAGE_MISMATCH
        )
    }

    @Test
    fun rejectsFrameworkForwardedSystemSenderWithAnotherAppsPackageExtra() {
        assertRejected(
            validate(senderIdentity = identity(packageName = "android")),
            AudioEffectControlSessionRejectionReason.SENDER_PACKAGE_MISMATCH
        )
    }

    @Test
    fun rejectsMissingOrInvalidSenderUid() {
        assertRejected(
            validate(senderIdentity = identity(uid = null)),
            AudioEffectControlSessionRejectionReason.MISSING_SENDER_UID
        )
        assertRejected(
            validate(senderIdentity = identity(uid = -1)),
            AudioEffectControlSessionRejectionReason.INVALID_SENDER_UID
        )
    }

    @Test
    fun duplicateOpenIsIdempotentForTheExactSameOwner() {
        val registry = AudioEffectControlSessionRegistry()
        val event = acceptedEvent()

        assertEquals(
            AudioEffectControlSessionRegistryResult.OPENED,
            registry.apply(event)
        )
        assertEquals(
            AudioEffectControlSessionRegistryResult.DUPLICATE_OPEN,
            registry.apply(event)
        )
        assertEquals(
            listOf(ActiveAudioEffectControlSession(41, "com.example.player", 10_041)),
            registry.activeSessions()
        )
    }

    @Test
    fun anotherOwnerCannotTakeOverAnActiveSessionId() {
        val registry = AudioEffectControlSessionRegistry()
        registry.apply(acceptedEvent())

        val collision = acceptedEvent(
            packageName = "com.example.other",
            uid = 10_042
        )

        assertEquals(
            AudioEffectControlSessionRegistryResult.SESSION_ID_COLLISION,
            registry.apply(collision)
        )
        assertEquals("com.example.player", registry.activeSessions().single().packageName)
    }

    @Test
    fun closeFromAnotherOwnerCannotRemoveAnActiveSession() {
        val registry = AudioEffectControlSessionRegistry()
        registry.apply(acceptedEvent())

        val wrongOwnerClose = acceptedEvent(
            action = AudioEffectControlSessionContract.ACTION_CLOSE,
            uid = 10_042
        )

        assertEquals(
            AudioEffectControlSessionRegistryResult.CLOSE_OWNER_MISMATCH,
            registry.apply(wrongOwnerClose)
        )
        assertEquals(1, registry.activeSessions().size)
    }

    @Test
    fun matchingCloseRemovesSessionAndASecondCloseIsHarmless() {
        val registry = AudioEffectControlSessionRegistry()
        registry.apply(acceptedEvent())

        val close = acceptedEvent(action = AudioEffectControlSessionContract.ACTION_CLOSE)

        assertEquals(AudioEffectControlSessionRegistryResult.CLOSED, registry.apply(close))
        assertEquals(
            AudioEffectControlSessionRegistryResult.NO_MATCHING_SESSION,
            registry.apply(close)
        )
        assertTrue(registry.activeSessions().isEmpty())
    }

    @Test
    fun registryConfirmsOnlyExactActiveOwnerAndRevokesOwnershipOnClose() {
        val registry = AudioEffectControlSessionRegistry()
        val open = acceptedEvent()

        assertEquals(AudioEffectControlSessionRegistryResult.OPENED, registry.apply(open))
        assertTrue(registry.isOwnedBy(41, "com.example.player", 10_041))
        assertFalse(registry.isOwnedBy(41, "com.example.player", 10_042))
        assertFalse(registry.isOwnedBy(41, "com.example.other", 10_041))

        val close = acceptedEvent(action = AudioEffectControlSessionContract.ACTION_CLOSE)
        assertEquals(AudioEffectControlSessionRegistryResult.CLOSED, registry.apply(close))
        assertFalse(registry.isOwnedBy(41, "com.example.player", 10_041))
    }

    @Test
    fun closeAndReopenBySameOwnerCreatesANewSessionGeneration() {
        val registry = AudioEffectControlSessionRegistry()
        val open = acceptedEvent()
        assertEquals(AudioEffectControlSessionRegistryResult.OPENED, registry.apply(open))
        val oldGeneration = registry.generationFor(41, "com.example.player", 10_041)
            ?: error("First OPEN must issue a session generation")

        val close = acceptedEvent(action = AudioEffectControlSessionContract.ACTION_CLOSE)
        assertEquals(AudioEffectControlSessionRegistryResult.CLOSED, registry.apply(close))
        assertFalse(
            registry.isOwnedBy(41, "com.example.player", 10_041, oldGeneration)
        )

        assertEquals(AudioEffectControlSessionRegistryResult.OPENED, registry.apply(open))
        val newGeneration = registry.generationFor(41, "com.example.player", 10_041)
            ?: error("Second OPEN must issue a new session generation")
        assertTrue(oldGeneration != newGeneration)
        assertFalse(
            registry.isOwnedBy(41, "com.example.player", 10_041, oldGeneration)
        )
        assertTrue(
            registry.isOwnedBy(41, "com.example.player", 10_041, newGeneration)
        )
    }

    @Test
    fun openingANewIdRevokesThePreviousSessionForThatPackage() {
        val registry = AudioEffectControlSessionRegistry()
        registry.apply(acceptedEvent(sessionId = 41))
        registry.apply(acceptedEvent(sessionId = 42))

        val removed = registry.revokeOtherSessionsForPackage(
            packageName = "com.example.player",
            keepSessionId = 42
        )

        assertEquals(listOf(41), removed.map { it.sessionId })
        assertTrue(registry.generationFor(41, "com.example.player", 10_041) == null)
        assertTrue(registry.generationFor(42, "com.example.player", 10_041) != null)
    }

    @Test
    fun staleDebounceCallbackCannotConsumeANewerOpenRequest() {
        val pending = PendingAudioEffectSessionOpens<String>()
        val key = "com.example.player:41"

        val oldToken = pending.begin(key)
        assertTrue(pending.cancel(key))
        val newToken = pending.begin(key)

        assertFalse(pending.consumeIfCurrent(key, oldToken))
        assertTrue(pending.isPending(key))
        assertTrue(pending.consumeIfCurrent(key, newToken))
        assertFalse(pending.isPending(key))
        assertFalse(pending.consumeIfCurrent(key, newToken))
    }

    @Test
    fun clearRemovesAllTrackedSessions() {
        val registry = AudioEffectControlSessionRegistry()
        registry.apply(acceptedEvent(sessionId = 41))
        registry.apply(
            acceptedEvent(
                sessionId = 42,
                packageName = "com.example.second",
                uid = 10_042
            )
        )

        assertEquals(2, registry.clear())
        assertTrue(registry.activeSessions().isEmpty())
        assertEquals(0, registry.clear())
    }

    private fun validate(
        action: String? = AudioEffectControlSessionContract.ACTION_OPEN,
        packageName: String? = "com.example.player",
        sessionId: Int? = 41,
        senderIdentity: AudioEffectControlSessionSenderIdentity? = identity()
    ) = AudioEffectControlSessionEventValidator.validate(
        AudioEffectControlSessionBroadcast(
            action = action,
            packageName = packageName,
            sessionId = sessionId,
            senderIdentity = senderIdentity
        )
    )

    private fun acceptedEvent(
        action: String = AudioEffectControlSessionContract.ACTION_OPEN,
        sessionId: Int = 41,
        packageName: String = "com.example.player",
        uid: Int = 10_041
    ): ValidatedAudioEffectControlSessionEvent {
        val result = validate(
            action = action,
            packageName = packageName,
            sessionId = sessionId,
            senderIdentity = identity(
                packageName = packageName,
                uid = uid
            )
        )
        assertTrue(result is AudioEffectControlSessionValidationResult.Accepted)
        return (result as AudioEffectControlSessionValidationResult.Accepted).event
    }

    private fun identity(
        apiLevel: Int = 34,
        packageName: String? = "com.example.player",
        uid: Int? = 10_041
    ) = AudioEffectControlSessionSenderIdentity(
        apiLevel = apiLevel,
        packageName = packageName,
        uid = uid
    )

    private fun assertRejected(
        result: AudioEffectControlSessionValidationResult,
        expectedReason: AudioEffectControlSessionRejectionReason
    ) {
        assertTrue(result is AudioEffectControlSessionValidationResult.Rejected)
        assertEquals(
            expectedReason,
            (result as AudioEffectControlSessionValidationResult.Rejected).reason
        )
    }
}
