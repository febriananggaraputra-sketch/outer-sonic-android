# Outer Sonic QA APK distribution

## Stable QA install identity

The CI Debug APK uses the fixed application ID `com.outersonic.app.qa` and a monotonically increasing CI `versionCode` (`1000 + GITHUB_RUN_NUMBER`).
Every distributed QA update must use the same dedicated QA signing keystore.
A fixed package name without a stable signing certificate is not sufficient for
Android in-place updates.

The QA keystore is intentionally not committed to this public repository.
Configure these GitHub Actions repository secrets before expecting an
installable Debug APK artifact:

- `OUTERSONIC_QA_KEYSTORE_BASE64`: base64-encoded JKS or PKCS12 keystore.
- `OUTERSONIC_QA_STORE_PASSWORD`: keystore password.
- `OUTERSONIC_QA_KEY_ALIAS`: key alias.
- `OUTERSONIC_QA_KEY_PASSWORD`: private-key password.

Use a dedicated QA key, not the future production signing key. Keep a secure
backup of the QA keystore and its credentials. Losing or rotating this key
breaks in-place updates for the installed QA application.

Once these secrets exist, CI signs the Debug APK with that key, verifies the
stable package ID and increasing `versionCode`, and uploads the installable artifact. Without the secrets,
CI still runs build, lint, JVM and emulator checks, but deliberately does not
publish the Debug APK because a runner-generated debug key changes between
runs and cannot provide reliable updates.

## One-time migration from old QA snapshots

Older CI snapshots used per-run package IDs such as
`com.outersonic.app.osultraqa.r600.a1`. Android treats each one as a different
application. Before installing the first stable `.qa` APK, uninstall those
old per-run QA snapshots. This is a one-time migration; uninstalling removes
that old package's private local data, so export any personal presets or
settings first where applicable.

After migration, subsequent QA APKs can update the single
`com.outersonic.app.qa` installation only when the same QA signing key is
used and the incoming version is not older.

## Notification permission behavior

On Android 13 and newer, Internal Player and External Audio request the notification runtime permission when the user explicitly starts playback or the external EQ service. Denying permission does not block audio; the app explains that Android may hide the media/foreground notification and offers the app notification settings page. When External Audio notification access is re-enabled while its service is still running, the app explicitly refreshes the unchanged notification.

## Production identity remains separate

The production application ID remains `com.outersonic.app`. Production
distribution still requires a separately protected production signing key and
a signed Release build. The QA key must never sign a production Release APK.
