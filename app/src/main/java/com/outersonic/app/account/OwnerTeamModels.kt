package com.outersonic.app.account

/**
 * Least-privilege capabilities that the primary Owner may grant to a special
 * Owner Team member. There is deliberately no permission for managing members,
 * changing Owner identity, granting Owner access, or managing billing.
 */
enum class OwnerTeamPermission(
    val title: String,
    val description: String
) {
    ACCESS_OS_ULTRA(
        "Access OS ULTRA workspace",
        "Use currently implemented OS ULTRA tools and member-preview recipes."
    ),
    EDIT_DRAFT_PRESETS(
        "Edit draft presets",
        "Create and adjust unpublished preset candidates."
    ),
    RUN_AUDIO_QA(
        "Run audio QA",
        "Run available internal audio tests and audition approved QA builds."
    ),
    VIEW_DIAGNOSTICS(
        "View audio diagnostics",
        "Inspect supported route, DSP and processing diagnostics."
    ),
    VIEW_RELEASE_BUILDS(
        "View release builds",
        "View internal release notes and QA build information."
    )
}

/**
 * Suggested role templates. The Owner can select a template and then grant
 * only the individual permissions needed for a particular member.
 */
enum class OwnerTeamRole(
    val title: String,
    val description: String,
    val defaultPermissions: Set<OwnerTeamPermission>
) {
    AUDIO_ENGINEER(
        "Audio Engineer",
        "DSP and audio-engineering collaboration.",
        setOf(
            OwnerTeamPermission.ACCESS_OS_ULTRA,
            OwnerTeamPermission.EDIT_DRAFT_PRESETS,
            OwnerTeamPermission.RUN_AUDIO_QA,
            OwnerTeamPermission.VIEW_DIAGNOSTICS
        )
    ),
    PRESET_CURATOR(
        "Preset Curator",
        "Design and tune draft sound presets.",
        setOf(
            OwnerTeamPermission.ACCESS_OS_ULTRA,
            OwnerTeamPermission.EDIT_DRAFT_PRESETS,
            OwnerTeamPermission.RUN_AUDIO_QA
        )
    ),
    QA_TESTER(
        "QA Tester",
        "Validate app behavior and audition approved QA builds.",
        setOf(
            OwnerTeamPermission.ACCESS_OS_ULTRA,
            OwnerTeamPermission.RUN_AUDIO_QA,
            OwnerTeamPermission.VIEW_DIAGNOSTICS,
            OwnerTeamPermission.VIEW_RELEASE_BUILDS
        )
    ),
    SUPPORT_SPECIALIST(
        "Support Specialist",
        "Review diagnostics and help reproduce user-facing issues.",
        setOf(
            OwnerTeamPermission.VIEW_DIAGNOSTICS,
            OwnerTeamPermission.VIEW_RELEASE_BUILDS
        )
    ),
    CUSTOM(
        "Custom",
        "A permission set chosen individually by the Owner.",
        emptySet()
    )
}

enum class OwnerTeamInvitationStatus(val title: String) {
    INVITED("Invitation sent"),
    ACTIVE("Active"),
    SUSPENDED("Suspended"),
    REVOKED("Revoked")
}

data class OwnerTeamMember(
    val memberId: String,
    val email: String,
    val displayName: String?,
    val role: OwnerTeamRole,
    val permissions: Set<OwnerTeamPermission>,
    val status: OwnerTeamInvitationStatus
)

data class OwnerTeamInviteRequest(
    val email: String,
    val role: OwnerTeamRole,
    val permissions: Set<OwnerTeamPermission>
) {
    val isValid: Boolean
        get() = email.trim().matches(EMAIL_PATTERN) && permissions.isNotEmpty()

    companion object {
        private val EMAIL_PATTERN =
            Regex("^[A-Za-z0-9.!#\$%&'*+/=?^`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+$")
    }
}

/**
 * Contract for a trusted backend. Implementations must authenticate the caller
 * and enforce Owner-only invite/update/revoke authorization on the server.
 * The Android client must never treat a local list as an access grant.
 */
interface OwnerTeamRepository {
    suspend fun listMembers(): List<OwnerTeamMember>

    suspend fun invite(request: OwnerTeamInviteRequest): OwnerTeamMember

    suspend fun updateMember(
        memberId: String,
        role: OwnerTeamRole,
        permissions: Set<OwnerTeamPermission>,
        status: OwnerTeamInvitationStatus
    ): OwnerTeamMember

    suspend fun revoke(memberId: String)
}
