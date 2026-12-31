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
 * Sender identity read directly from BroadcastReceiver's OS-provided sender accessors.
 *
 * These accessors exist from API 34. Callers must not synthesize this object from untrusted
 * Intent extras on older Android versions or substitute a package name from the Intent.
 * The receiver must fail closed when the OS does not expose either identity value.
 *
 * Do not resolve the sender UID through PackageManager here: package visibility filtering
 * can hide otherwise-installed third-party apps from this application.
 */
data class AudioEffectControlSessionSenderIdentity(
    val apiLevel: Int,
    val packageName: String?,
    val uid: Int?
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
    INVALID_SENDER_UID
}

/**
 * An event is created only after the action, positive session ID, OS-reported sender package,
 * and OS-reported sender UID have passed validation.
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
 * identity accessors needed to authenticate these exported broadcasts. On API 34+, the
 * package and UID must come from BroadcastReceiver's OS identity accessors, not Intent extras.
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

        return AudioEffectControlSessionValidationResult.Accepted(
            ValidatedAudioEffectControlSessionEvent(
                action = action,
                sessionId = sessionId,
                packageName = senderPackage,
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
 * Tracks authenticated announcements by session ID and exact OS-reported source owner.
 *
 * Duplicate opens from the same owner are idempotent. A different owner cannot take over an
 * active session ID, and a close event can only remove the matching package/UID pair.
 * This registry tracks announcements only; it does not own AudioEffect instances.
 */
class AudioEffectControlSessionRegistry {

    private data class Owner(
        val packageName: String,
        val uid: Int,
        val generation: Long
    )

    private val sessions = mutableMapOf<Int, Owner>()
    private var nextGeneration = 0L

    private fun newGeneration(): Long {
        nextGeneration = if (nextGeneration == Long.MAX_VALUE) 1L else nextGeneration + 1L
        return nextGeneration
    }

    @Synchronized
    fun apply(
        event: ValidatedAudioEffectControlSessionEvent
    ): AudioEffectControlSessionRegistryResult {
        val owner = Owner(
            packageName = event.packageName,
            uid = event.senderUid,
            generation = 0L
        )
        val currentOwner = sessions[event.sessionId]

        return when (event.action) {
            AudioEffectControlSessionAction.OPEN -> when {
                currentOwner == null -> {
                    sessions[event.sessionId] = owner.copy(generation = newGeneration())
                    AudioEffectControlSessionRegistryResult.OPENED
                }
                currentOwner.packageName == owner.packageName && currentOwner.uid == owner.uid ->
                    AudioEffectControlSessionRegistryResult.DUPLICATE_OPEN
                else -> AudioEffectControlSessionRegistryResult.SESSION_ID_COLLISION
            }

            AudioEffectControlSessionAction.CLOSE -> when {
                currentOwner == null ->
                    AudioEffectControlSessionRegistryResult.NO_MATCHING_SESSION
                currentOwner.packageName != owner.packageName || currentOwner.uid != owner.uid ->
                    AudioEffectControlSessionRegistryResult.CLOSE_OWNER_MISMATCH
                else -> {
                    sessions.remove(event.sessionId)
                    AudioEffectControlSessionRegistryResult.CLOSED
                }
            }
        }
    }

    /**
     * Returns true only while this exact OS-authenticated package/UID pair owns the
     * session ID. Delayed OPEN work must re-check ownership before attaching an effect.
     */
    @Synchronized
    fun isOwnedBy(sessionId: Int, packageName: String, senderUid: Int): Boolean =
        sessions[sessionId]?.let {
            it.packageName == packageName && it.uid == senderUid
        } == true

    /**
     * Returns the active OPEN generation for the exact authenticated owner.
     * A CLOSE followed by a new OPEN from the same package/UID receives a new
     * generation, so delayed work from the earlier playback session is stale.
     */
    @Synchronized
    fun generationFor(sessionId: Int, packageName: String, senderUid: Int): Long? =
        sessions[sessionId]
            ?.takeIf { it.packageName == packageName && it.uid == senderUid }
            ?.generation

    @Synchronized
    fun isOwnedBy(
        sessionId: Int,
        packageName: String,
        senderUid: Int,
        generation: Long
    ): Boolean = sessions[sessionId] == Owner(packageName, senderUid, generation)

    /**
     * External Audio intentionally tracks at most one active session per source package.
     * Replacing a session revokes prior generations so delayed debounce/retry work cannot
     * attach an effect to a superseded player session.
     */
    @Synchronized
    fun revokeOtherSessionsForPackage(
        packageName: String,
        keepSessionId: Int
    ): List<ActiveAudioEffectControlSession> {
        val removed = sessions.filter { (sessionId, owner) ->
            sessionId != keepSessionId && owner.packageName == packageName
        }.map { (sessionId, owner) ->
            ActiveAudioEffectControlSession(sessionId, owner.packageName, owner.uid)
        }
        removed.forEach { sessions.remove(it.sessionId) }
        return removed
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


/**
 * Identifies one scheduled debounce request per key. A stale callback can consume
 * only its own token; it cannot accidentally remove a newer request after CLOSE/OPEN.
 */
internal class PendingAudioEffectSessionOpens<K : Any> {
    private val pendingTokens = mutableMapOf<K, Long>()
    private var nextToken = 0L

    @Synchronized
    fun begin(key: K): Long {
        nextToken = if (nextToken == Long.MAX_VALUE) 1L else nextToken + 1L
        return nextToken.also { pendingTokens[key] = it }
    }

    @Synchronized
    fun isPending(key: K): Boolean = key in pendingTokens

    @Synchronized
    fun consumeIfCurrent(key: K, token: Long): Boolean {
        if (pendingTokens[key] != token) return false
        pendingTokens.remove(key)
        return true
    }

    @Synchronized
    fun cancel(key: K): Boolean = pendingTokens.remove(key) != null

    @Synchronized
    fun clear(): Int {
        val removed = pendingTokens.size
        pendingTokens.clear()
        return removed
    }
}
