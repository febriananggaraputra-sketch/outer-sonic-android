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
    val ownerAccessClaimVerified: Boolean = false
) {
    /**
     * Owner access is intentionally independent of purchase status. Both a
     * signed-in identity and verified email are required alongside the
     * server-issued owner claim.
     */
    val hasOwnerAccess: Boolean
        get() = isSignedIn && accountEmailVerified && ownerAccessClaimVerified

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
