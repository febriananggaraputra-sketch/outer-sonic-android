package com.outersonic.app.audio.external

/**
 * Public Android broadcast contract used by media players to announce an audio-effect
 * control session. These events identify a candidate session only; they do not prove
 * that an effect can be attached or that audio is being processed.
 */
object AudioEffectControlSessionContract {
    const val ACTION_OPEN = "android.media.action.OPEN_AUDIO_EFFECT_CONTROL_SESSION"
    const val ACTION_CLOSE = "android.media.action.CLOSE_AUDIO_EFFECT_CONTROL_SESSION"
    const val EXTRA_PACKAGE_NAME = "android.media.extra.PACKAGE_NAME"
    const val EXTRA_AUDIO_SESSION = "android.media.extra.AUDIO_SESSION"
}

/**
 * Sender identity read from BroadcastReceiver's OS-provided sender accessors and checked
 * against the installed package UID. Those accessors exist from API 34; callers must not
 * synthesize this object from untrusted Intent extras on older Android versions.
 */
data class AudioEffectControlSessionSenderIdentity(
    val apiLevel: Int,
    val packageName: String?,
    val uid: Int?,
    val installedPackageUid: Int?
)

/** Raw values extracted by an Android adapter before any session is accepted. */
data class AudioEffectControlSessionBroadcast(
    val action: String?,
    val packageName: String?,
    val sessionId: Int?,
    val senderIdentity: AudioEffectControlSessionSenderIdentity?
)

enum class AudioEffectControlSessionAction {
    OPEN,
    CLOSE
}

enum class AudioEffectControlSessionRejectionReason {
    UNSUPPORTED_ACTION,
    SENDER_IDENTITY_UNAVAILABLE,
    SENDER_IDENTITY_API_UNSUPPORTED,
    MISSING_PACKAGE_NAME,
    MISSING_SESSION_ID,
    INVALID_SESSION_ID,
    MISSING_SENDER_PACKAGE,
    SENDER_PACKAGE_MISMATCH,
    MISSING_SENDER_UID,
    INVALID_SENDER_UID,
    PACKAGE_UID_UNAVAILABLE,
    SENDER_UID_MISMATCH
}

/**
 * An event is created only after the action, session, sender package, sender UID, and
 * installed package UID have passed validation.
 */
data class ValidatedAudioEffectControlSessionEvent internal constructor(
    val action: AudioEffectControlSessionAction,
    val sessionId: Int,
    val packageName: String,
    val senderUid: Int
)

sealed interface AudioEffectControlSessionValidationResult {
    data class Accepted(
        val event: ValidatedAudioEffectControlSessionEvent
    ) : AudioEffectControlSessionValidationResult

    data class Rejected(
        val reason: AudioEffectControlSessionRejectionReason
    ) : AudioEffectControlSessionValidationResult
}

/**
 * Fail-closed validation for cross-app session announcements.
 *
 * The API 34 requirement is intentional: API 26-33 do not expose the public initial-sender
 * identity accessors needed to authenticate these exported broadcasts.
 */
object AudioEffectControlSessionEventValidator {

    fun validate(
        broadcast: AudioEffectControlSessionBroadcast
    ): AudioEffectControlSessionValidationResult {
        val action = when (broadcast.action) {
            AudioEffectControlSessionContract.ACTION_OPEN -> AudioEffectControlSessionAction.OPEN
            AudioEffectControlSessionContract.ACTION_CLOSE -> AudioEffectControlSessionAction.CLOSE
            else -> return rejected(AudioEffectControlSessionRejectionReason.UNSUPPORTED_ACTION)
        }

        val packageName = broadcast.packageName
            ?.takeIf(String::isNotBlank)
            ?: return rejected(AudioEffectControlSessionRejectionReason.MISSING_PACKAGE_NAME)

        val sessionId = broadcast.sessionId
            ?: return rejected(AudioEffectControlSessionRejectionReason.MISSING_SESSION_ID)
        if (sessionId <= 0) {
            return rejected(AudioEffectControlSessionRejectionReason.INVALID_SESSION_ID)
        }

        val identity = broadcast.senderIdentity
            ?: return rejected(AudioEffectControlSessionRejectionReason.SENDER_IDENTITY_UNAVAILABLE)
        if (identity.apiLevel < 34) {
            return rejected(AudioEffectControlSessionRejectionReason.SENDER_IDENTITY_API_UNSUPPORTED)
        }

        val senderPackage = identity.packageName
            ?.takeIf(String::isNotBlank)
            ?: return rejected(AudioEffectControlSessionRejectionReason.MISSING_SENDER_PACKAGE)
        if (senderPackage != packageName) {
            return rejected(AudioEffectControlSessionRejectionReason.SENDER_PACKAGE_MISMATCH)
        }

        val senderUid = identity.uid
            ?: return rejected(AudioEffectControlSessionRejectionReason.MISSING_SENDER_UID)
        if (senderUid < 0) {
            return rejected(AudioEffectControlSessionRejectionReason.INVALID_SENDER_UID)
        }

        val installedPackageUid = identity.installedPackageUid
            ?: return rejected(AudioEffectControlSessionRejectionReason.PACKAGE_UID_UNAVAILABLE)
        if (installedPackageUid < 0) {
            return rejected(AudioEffectControlSessionRejectionReason.PACKAGE_UID_UNAVAILABLE)
        }
        if (senderUid != installedPackageUid) {
            return rejected(AudioEffectControlSessionRejectionReason.SENDER_UID_MISMATCH)
        }

        return AudioEffectControlSessionValidationResult.Accepted(
            ValidatedAudioEffectControlSessionEvent(
                action = action,
                sessionId = sessionId,
                packageName = packageName,
                senderUid = senderUid
            )
        )
    }

    private fun rejected(
        reason: AudioEffectControlSessionRejectionReason
    ) = AudioEffectControlSessionValidationResult.Rejected(reason)
}

enum class AudioEffectControlSessionRegistryResult {
    OPENED,
    DUPLICATE_OPEN,
    SESSION_ID_COLLISION,
    CLOSED,
    NO_MATCHING_SESSION,
    CLOSE_OWNER_MISMATCH
}

data class ActiveAudioEffectControlSession(
    val sessionId: Int,
    val packageName: String,
    val senderUid: Int
)

/**
 * Tracks authenticated announcements by session ID and exact source owner.
 *
 * Duplicate opens from the same owner are idempotent. A different owner cannot take over an
 * active session ID, and a close event can only remove the matching package/UID pair.
 * This registry tracks announcements only; it does not own AudioEffect instances.
 */
class AudioEffectControlSessionRegistry {

    private data class Owner(
        val packageName: String,
        val uid: Int
    )

    private val sessions = mutableMapOf<Int, Owner>()

    @Synchronized
    fun apply(
        event: ValidatedAudioEffectControlSessionEvent
    ): AudioEffectControlSessionRegistryResult {
        val owner = Owner(
            packageName = event.packageName,
            uid = event.senderUid
        )
        val currentOwner = sessions[event.sessionId]

        return when (event.action) {
            AudioEffectControlSessionAction.OPEN -> when {
                currentOwner == null -> {
                    sessions[event.sessionId] = owner
                    AudioEffectControlSessionRegistryResult.OPENED
                }
                currentOwner == owner -> AudioEffectControlSessionRegistryResult.DUPLICATE_OPEN
                else -> AudioEffectControlSessionRegistryResult.SESSION_ID_COLLISION
            }

            AudioEffectControlSessionAction.CLOSE -> when {
                currentOwner == null ->
                    AudioEffectControlSessionRegistryResult.NO_MATCHING_SESSION
                currentOwner != owner ->
                    AudioEffectControlSessionRegistryResult.CLOSE_OWNER_MISMATCH
                else -> {
                    sessions.remove(event.sessionId)
                    AudioEffectControlSessionRegistryResult.CLOSED
                }
            }
        }
    }

    @Synchronized
    fun activeSessions(): List<ActiveAudioEffectControlSession> =
        sessions.toSortedMap().map { (sessionId, owner) ->
            ActiveAudioEffectControlSession(
                sessionId = sessionId,
                packageName = owner.packageName,
                senderUid = owner.uid
            )
        }

    @Synchronized
    fun clear(): Int {
        val removedCount = sessions.size
        sessions.clear()
        return removedCount
    }
}
