package com.outersonic.app.account

/**
 * App-facing membership snapshot. Premium access is granted only when an
 * active purchase has been verified by the billing provider.
 *
 * The current application supplies FREE because Play Billing/account
 * verification has not shipped yet. Tests may construct a verified member
 * snapshot; production must never infer entitlement from a local toggle.
 */
data class PremiumMembershipStatus(
    val isPremiumActive: Boolean,
    val purchaseVerified: Boolean
) {
    val hasPremiumAccess: Boolean
        get() = isPremiumActive && purchaseVerified

    companion object {
        val FREE = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false
        )
    }
}
