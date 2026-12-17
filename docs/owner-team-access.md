# Outer Sonic Owner Team

## Product model

Outer Sonic supports many ordinary user accounts and Premium subscribers, while retaining exactly one primary Owner account.

The primary Owner may invite multiple special Owner Team members. Team membership is separate from both Owner and Premium:
- Owner: the single primary account; full Owner authority and Owner Team administration.
- Owner Team member: an invited, identity-verified account with only explicitly assigned team permissions.
- Premium subscriber: a customer with verified paid entitlement, but no Owner or team-management authority.
- Free user: standard free access.

There is no product-level fixed team-size limit. The trusted backend may apply abuse-prevention rate limits, but only the Owner chooses who receives an invitation.

## Owner-only administration

Only the account with the server-verified `outer_sonic_owner` claim may:
- Invite a team member by verified email identity.
- Select a role template and narrow or expand that member's explicit permissions.
- Change a member's role/permissions.
- Suspend, revoke or remove a member.
- View and manage the Owner Team directory.

A team member cannot invite another person, modify their own permissions, manage other members, grant an Owner claim, change the primary Owner, or manage billing.

## Scoped permissions

Available permissions:
- `ACCESS_OS_ULTRA`: open currently implemented OS ULTRA tools and available member-preview recipes.
- `EDIT_DRAFT_PRESETS`: create and adjust unpublished preset candidates.
- `RUN_AUDIO_QA`: run available internal audio QA and audition approved QA builds.
- `VIEW_DIAGNOSTICS`: inspect supported route, DSP and processing diagnostics.
- `VIEW_RELEASE_BUILDS`: view internal release notes and QA build information.

Role templates (Audio Engineer, Preset Curator, QA Tester, Support Specialist, Custom) are starting points only. The Owner can grant fewer permissions than a template. There is no implicit Owner privilege and no permission named Manage Team in the member permission set.

Team membership alone does not grant OS ULTRA. A member must receive the explicit `ACCESS_OS_ULTRA` permission. This permission is scoped to OS ULTRA; it does not turn that account into a global Premium subscriber.

## Trust boundary and server requirements

The Android APK is not an authority for Owner Team membership. Do not use local SharedPreferences, a locally entered email, a hidden client button, or a client-embedded allowlist to grant access.

The trusted authentication/access backend must:
1. Verify the invited identity by sign-in and verified email.
2. Accept invitations only from an authenticated identity carrying the server-issued `outer_sonic_owner` claim.
3. Store membership, role, status and permissions server-side.
4. Issue a signed `outer_sonic_owner_team_member` claim and scoped permission claims only after the invitation is accepted.
5. Re-check Owner authorization for every invite, update, suspend and revoke operation.
6. Keep the one primary Owner allowlist in backend configuration, not in Android source or the APK.
7. Record invitation and permission changes in a server-side audit log.
8. Revoke or refresh claims promptly when a member is suspended or removed.

The Android `OwnerTeamRepository` is a contract for this trusted service. A real backend implementation is required before invitations or member changes can succeed.

## Current implementation status

Implemented in the app branch:
- Owner Team member, role, permission, invite-request and invitation-status models.
- Least-privilege role templates and validation for email plus non-empty permissions.
- Account-state rules distinguishing Owner, Premium and special team members.
- OS ULTRA access only for Premium/Owner or a verified Owner Team member with the explicit `ACCESS_OS_ULTRA` permission.
- More menu visibility for Owner and invited team members only.
- Owner-only administration panel and a read-only special-member workspace.
- UI states explicitly show that the directory/invitation backend is not connected yet.

Not implemented yet:
- Account sign-in and verified identity provider.
- Server-side Owner allowlist and signed custom claims.
- Owner Team database, invitation delivery, acceptance, edit/revoke endpoints and audit log.
- Live directory retrieval and working invite/member-management controls.

Until those services exist, the UI intentionally disables invitation submission. It must not create local fake members or imply that a team invitation has been sent.
