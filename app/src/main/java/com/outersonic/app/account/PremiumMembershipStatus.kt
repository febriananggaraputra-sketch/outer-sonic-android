package com.outersonic.app.account

/**
 * Verified account and membership claims supplied by the authentication /
 * entitlement layer.
 *
 * IMPORTANT: ownerAccessClaimVerified must only be true after the trusted
 * identity provider has validated a server-issued "outer_sonic_owner" claim.
 * The owner allowlist (including the single primary owner account) lives on
 * the server, never as an email allowlist embedded in this APK.
 *
 * The current app does not yet ship sign-in, Firebase/custom-claim verification
 * or Play Billing, so production wiring currently supplies FREE.
 */
data class PremiumMembershipStatus(
    val isPremiumActive: Boolean,
    val purchaseVerified: Boolean,
    val isSignedIn: Boolean = false,
    val accountEmailVerified: Boolean = false,
    val ownerAccessClaimVerified: Boolean = false,
    val ownerTeamAccessClaimVerified: Boolean = false,
    val ownerTeamRole: OwnerTeamRole? = null,
    val ownerTeamPermissions: Set<OwnerTeamPermission> = emptySet()
) {
    /**
     * Owner access is intentionally independent of purchase status. Both a
     * signed-in identity and verified email are required alongside the
     * server-issued owner claim.
     */
    val hasOwnerAccess: Boolean
        get() = isSignedIn && accountEmailVerified && ownerAccessClaimVerified

    /** Only a trusted server claim can make an account a special team member. */
    val hasOwnerTeamAccess: Boolean
        get() = isSignedIn &&
            accountEmailVerified &&
            ownerTeamAccessClaimVerified &&
            ownerTeamRole != null &&
            !hasOwnerAccess

    /**
     * Explicitly granted team permission; team membership never implies Owner
     * access or global Premium entitlement.
     */
    fun hasOwnerTeamPermission(permission: OwnerTeamPermission): Boolean =
        hasOwnerTeamAccess && permission in ownerTeamPermissions

    val canAccessOsUltra: Boolean
        get() = hasPremiumAccess ||
            hasOwnerTeamPermission(OwnerTeamPermission.ACCESS_OS_ULTRA)

    /** Team management is a primary-Owner-only operation. */
    val canManageOwnerTeam: Boolean
        get() = hasOwnerAccess

    /** Owner and verified invited members can open the team workspace. */
    val canViewOwnerTeam: Boolean
        get() = hasOwnerAccess || hasOwnerTeamAccess

    /** Owner bypasses Premium billing; regular users require a verified purchase. */
    val hasPremiumAccess: Boolean
        get() = hasOwnerAccess || (isPremiumActive && purchaseVerified)

    companion object {
        val FREE = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false
        )
    }
}
