# Outer Sonic Owner Access

## Product rule

Outer Sonic may support many normal user accounts and Premium subscribers, but it has exactly one primary Owner account. The primary account designated by the project owner is the only account eligible for Owner Access. The Owner account is not a paid subscription and does not need to purchase Premium.

## Client behavior

- Regular signed-out or signed-in accounts do not see an Owner Console entry in More.
- Premium subscribers see the OS ULTRA member workspace but never receive Owner Console access.
- The Owner Console entry is rendered only when the authenticated account has a verified Owner claim.
- A verified Owner claim also unlocks the currently implemented Premium/OS ULTRA capabilities without a purchase.
- Features whose implementation status remains `PLANNED` remain unavailable until their DSP implementation and validation are complete.

## Trust boundary

The Android APK must never decide Owner Access by comparing a locally supplied email string, a SharedPreferences value, a Debug flag, or a client-embedded allowlist.

When account authentication is implemented, the trusted identity backend must:
1. Verify the account identity token and verified email.
2. Compare the verified account to the single primary Owner account configured in server-side access control.
3. Issue a server-signed identity claim such as `outer_sonic_owner=true` only for that primary account.
4. Ensure other accounts, even if they are Premium subscribers, never receive this claim.
5. Allow the client to expose Owner Console only after the authentication SDK validates the signed claim.

The primary Owner email address is configured as the single server-side allowlist entry: `0utershouse.id@gmail.com`. This value belongs only in protected backend configuration; do not commit it to Android source, ship it in the APK, or use it as a client-side access secret.

## Current implementation status

The app-facing `PremiumMembershipStatus` now models:
- a signed-in account,
- verified account email,
- a server-verified Owner claim,
- verified Premium purchase state.

Owner access requires all three account/claim conditions. Owner access bypasses the Premium purchase requirement, while regular Premium access still requires an active verified purchase. The production app currently supplies the safe `FREE` snapshot because sign-in, backend claim verification, Play Billing, and purchase restoration are not implemented yet.

No fake sign-in, local Owner toggle, or simulated purchase should be added as a substitute for the real identity and entitlement providers.

## Owner Team

The primary Owner may invite multiple special Owner Team members. Team members receive a separate server-issued `outer_sonic_owner_team_member` claim plus only the scoped permissions assigned to them. Team membership is not Owner and is not automatically Premium.

Only the primary Owner may invite, update, suspend, or revoke team members. Team members cannot manage membership, change the primary Owner, issue Owner claims, or change billing. The Owner Team model, role templates, and required backend trust boundary are documented in [owner-team-access.md](owner-team-access.md).

The Owner Team directory and invitation UI remain unavailable until the trusted account/access backend is connected. No local client-side list or email comparison may grant team access.
