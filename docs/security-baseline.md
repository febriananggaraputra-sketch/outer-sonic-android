# Outer Sonic security baseline

## Security objective

Outer Sonic is designed to reduce practical attack surface and protect user data. No Android APK can be guaranteed impossible to reverse engineer, modify, instrument, or compromise on a device controlled by an attacker. Security must be layered, continuously tested, and described without absolute guarantees.

## Threats considered

- Static inspection, decompilation, repackaging, and tampering with APKs.
- Malicious or confused-deputy apps invoking exported Android components.
- Forged audio-effect session broadcasts and untrusted media-session controllers.
- Accidental exposure through app backup, local storage, logs, or cleartext networking.
- Compromised or mutable GitHub Actions dependencies and vulnerable Gradle dependencies.
- Attempts to grant Premium, Owner, or Owner Team permissions by modifying local client state.

## Controls verified in the current source

- User settings and presets use app-private `MODE_PRIVATE` SharedPreferences and sanitize persisted DSP values when reading/writing.
- `ExternalAudioEffectService` is not exported.
- The dynamically registered External Audio session receiver is only registered on Android 14+ and validates the OS-supplied sender package/UID before accepting a session event. Runtime session ownership is tracked by exact package/UID and a per-OPEN generation: conflicting OPEN events are rejected, CLOSE must match the same owner, session replacement revokes earlier generations, and both delayed debounce and retry work revalidate the active generation before attachment. A per-request token prevents an old debounce callback from consuming a newer OPEN for a reused ID.
- The media notification listener requires Android's protected notification-listener binding permission and observes media-session identity/state rather than notification text or track metadata.
- Service notification actions use immutable PendingIntents on supported Android versions.
- The debug-only probe receiver is disabled by default and exists only in the debug manifest.
- Owner and Premium decisions are designed around server-verified claims/purchases; the production app currently supplies the safe FREE state because authentication, backend claims, and Play Billing are not implemented.
- CI already uses a read-only `GITHUB_TOKEN` permission scope (`contents: read`).

## Controls added by this hardening change

- Release network security configuration explicitly denies cleartext traffic.
- Debug builds retain only the existing loopback exception for `127.0.0.1`; production networking remains TLS-only.
- Android Auto Backup and device-transfer backups use explicit allowlists for recoverable EQ settings, personal presets, device profiles, and onboarding completion. The audited device-profile store keys profiles with a normalized Android-reported output product name, so a backup may reveal headphone/speaker brand or model labels. The audited preference stores contain no account credentials or access tokens, and this key does not store a hardware address or unique Android device ID. Treat output labels as personal device metadata.
- External Audio service restore flags are not included in backup, preventing automatic restoration of a previously enabled external effect request on a new device.
- Existing GitHub Actions are pinned to full commit SHAs verified against their source repositories.
- Dependabot is configured to monitor Gradle and GitHub Actions dependencies weekly.
- Instrumentation tests check manifest component exposure, debug-only diagnostic isolation, broad-permission minimization, backup allowlists, and the effective debug network policy. CI runs positive/negative synthetic fixtures against the Release APK verifier, then inspects the actual built Release APK with Android aapt. The verifier requires an exact allowlist for every exported activity, activity-alias, service, receiver, and provider, checks each required permission exactly, rejects any unreviewed export, and requires External Audio and AndroidX Startup components to remain private.

## Release blockers and follow-up hardening

The following are not yet implemented or verified and must remain release gates:

1. **Release signing:** CI currently produces an unsigned Release APK. The production signing key must be kept outside Git and supplied through a protected release environment or managed app-signing service. Never commit a keystore or signing password.
2. **R8 shrinking/obfuscation:** Release minification/resource shrinking is not enabled yet. Add it in a separate change with minified-release verification so reflection, Media3, Compose, and Android service behavior are not broken. Obfuscation increases reverse-engineering cost but is not a security boundary.
3. **Server-backed entitlements:** Authentication, server-verified Owner claims, Play Billing verification, and purchase restoration are not implemented. Never unlock Premium or Owner from an APK-local flag, email comparison, or editable preference.
4. **Security scanning:** Dependabot update configuration is present, but repository alert settings and code-scanning/CodeQL results have not been verified through the available GitHub permission scope. Confirm and review these with repository-owner access. A clean CI build alone is not a security audit.
5. **Repository governance:** Protect `main` and release branches with required pull requests, required CI, review requirements, blocked force-push/deletion, and restricted administrator bypass. As of 2026-12-31, the repository rulesets endpoint returned no configured rulesets and GitHub branch metadata for `main` reported `protected=false`. The classic branch-protection details endpoint returned HTTP 403 through the available GitHub integration, so the detailed protection configuration could not be inspected; the branch metadata nevertheless indicates that `main` is not protected by the branch-protection flag at this audit. Configure required pull requests, required CI, review requirements, blocked force-push/deletion, and restricted administrator bypass before release. No repository protection settings or `main` content were changed by this work.
6. **External Audio session-ID limitation:** The app authenticates the original broadcast sender and rejects conflicting session-ID owners, but Android's public third-party API does not expose a supported way to map an arbitrary playback session ID to its client UID. The session-ID and client-UID accessors in AOSP are hidden/System API, not normal app API. A hostile app with its own active MediaSession could still nominate an ID before the legitimate owner is observed. Therefore External Audio remains experimental/device-dependent and is not a security boundary for adversarial applications. Do not use hidden APIs, root, or Shizuku to bypass this platform boundary. See the [AudioPlaybackConfiguration API](https://developer.android.com/reference/android/media/AudioPlaybackConfiguration) and [AOSP implementation](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/master/media/java/android/media/AudioPlaybackConfiguration.java).

## Stage security exit criteria

Before a stage is considered complete and sent for the end-of-stage physical test:

- JVM, emulator, lint, manifest, and backup/network policy checks pass on the exact feature head.
- No unresolved high/critical dependency or code-security finding remains without a documented exception.
- Debug/QA artifacts are not treated as production release artifacts.
- Release build identity, signing, and entitlements match the release policy.
- IPC, exported components, data persistence, and permission behavior have regression coverage.
- Stage documentation lists tested Android API levels, limitations, and unresolved risks.

Physical listening and device-route QA are performed once the stage is otherwise stable, not after every small documentation or non-DSP correction.
