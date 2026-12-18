# OS ULTRA development and release access policy

## Development phase

All Android Debug builds automatically open the currently implemented OS ULTRA workspace and all Premium-tier preset candidates whose catalogue availability is `AVAILABLE`. This is intended for the Owner and engineering team's day-to-day development, integration, and listening QA.

There is no user-facing QA switch and no local preference can grant this access. The bypass is selected only by the build's `BuildConfig.DEBUG` value.

The development bypass does **not**:
- Make recipes marked `PLANNED` or `PERSONAL_ONLY` selectable.
- Claim that unfinished DSP modules exist.
- Grant a server-verified Owner identity.
- Create Owner Team membership, send invitations, or grant team-management privileges.
- Create a paid Premium subscription.
- Prove acoustic, device, or cross-app audio quality.

Debug builds are engineering/QA builds and must not be treated as public production releases.

## Release and finalization phase

Android Release builds have `BuildConfig.DEBUG == false`; therefore they do not inherit the development bypass.

The production access policy is:
1. The single primary Owner account receives Owner access only after a trusted backend verifies the identity and server-issued Owner claim. Owner bypasses Premium billing.
2. A special Owner Team member receives only the individual, server-verified permissions assigned by the primary Owner. OS ULTRA requires explicit `ACCESS_OS_ULTRA`.
3. A normal customer receives OS ULTRA only with an active, verified Premium entitlement.
4. Free users without an Owner, authorized Owner Team, or Premium claim remain locked out of OS ULTRA.
5. Presets not yet implemented remain unavailable to everyone, including Owner and Premium subscribers.

Final release must not be approved until the authentication provider, server-side primary Owner allowlist, Owner Team claims, Google Play Billing verification and entitlement restoration are connected and tested. Until then, the app's current safe production membership snapshot is Free, so Release builds intentionally keep OS ULTRA locked.

## Implementation

- `PremiumAccessPolicy.canAccessWorkspace(..., isDevelopmentBuild)` is the shared workspace gate.
- `PremiumAccessPolicy.canApply(..., isDevelopmentBuild)` is the shared preset gate.
- `InternalPlayerScreen` uses `BuildConfig.DEBUG` for the development flag and passes the resulting access decision to the DSP preset application path.
- The OS ULTRA development notice makes the temporary Debug-only opening visible to testers.
- JVM tests cover development open access, Release enforcement, Owner access, explicit Owner Team permission, Premium verification and planned-preset denial.

## QA build

Current candidate version: `0.3.10-os-ultra-dev-qa`, versionCode `14`.
