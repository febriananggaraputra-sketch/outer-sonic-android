#!/usr/bin/env bash
set -euo pipefail

apk_path="${1:-}"
if [[ -z "$apk_path" || ! -s "$apk_path" ]]; then
  echo "::error::Usage: $0 <release-apk> (APK file must exist and be non-empty)."
  exit 2
fi

build_tools_version="37.0.0"
aapt="$ANDROID_HOME/build-tools/$build_tools_version/aapt"
if [[ ! -x "$aapt" ]]; then
  echo "::error::Android aapt not found at $aapt"
  exit 2
fi

badging="$("$aapt" dump badging "$apk_path")"
permissions="$("$aapt" dump permissions "$apk_path")"
manifest="$("$aapt" dump xmltree "$apk_path" AndroidManifest.xml)"

package_name="$(sed -n "s/^package: name='\\([^']*\\)'.*/\\1/p" <<< "$badging")"
if [[ "$package_name" != "com.outersonic.app" ]]; then
  echo "::error::Release package ID mismatch: expected com.outersonic.app, got '${package_name:-missing}'."
  exit 1
fi

if grep -qx 'application-debuggable' <<< "$badging"; then
  echo "::error::Release APK is marked debuggable."
  exit 1
fi

for forbidden_permission in \
  android.permission.RECORD_AUDIO \
  android.permission.QUERY_ALL_PACKAGES \
  android.permission.MANAGE_EXTERNAL_STORAGE; do
  if grep -Fq "$forbidden_permission" <<< "$permissions"; then
    echo "::error::Release APK unexpectedly requests $forbidden_permission."
    exit 1
  fi
done

python3 - "$manifest" <<'PY'
import re
import sys

manifest = sys.argv[1]
blocks = re.split(r"(?m)^\\s*E:\\s*", manifest)[1:]

def find_element(tag: str, name_fragment: str) -> str:
    for block in blocks:
        header = block.splitlines()[0].strip() if block.splitlines() else ""
        if header.startswith(tag + " ") and name_fragment in block:
            return block
    raise SystemExit(f"::error::Release manifest is missing {tag} {name_fragment}.")

def exported_value(block: str) -> bool:
    match = re.search(
        r"android:exported\\([^)]*\\)=\\(type 0x12\\)(0x[0-9a-fA-F]+)",
        block
    )
    if not match:
        raise SystemExit("::error::Release component is missing an explicit android:exported value.")
    return int(match.group(1), 16) != 0

external_audio = find_element("service", "ExternalAudioEffectService")
if exported_value(external_audio):
    raise SystemExit("::error::ExternalAudioEffectService must not be exported in Release.")

media_service = find_element("service", "OuterSonicPlaybackService")
if not exported_value(media_service):
    raise SystemExit("::error::MediaSessionService must remain exported for Android media controllers.")

listener_service = find_element("service", "OuterSonicMediaNotificationListenerService")
if not exported_value(listener_service):
    raise SystemExit("::error::Notification listener must remain exported for the Android binding contract.")
if "BIND_NOTIFICATION_LISTENER_SERVICE" not in listener_service:
    raise SystemExit("::error::Notification listener is missing its protected binding permission.")

application = next(
    (b for b in blocks if b.splitlines() and b.splitlines()[0].strip().startswith("application ")),
    None
)
if application is None or "android:networkSecurityConfig" not in application:
    raise SystemExit("::error::Release application is missing its explicit TLS network security configuration.")

for debug_component in (
    "AudioEffectControlSessionProbeReceiver",
    "AudioEffectForwardingTestSenderService",
):
    if debug_component in manifest:
        raise SystemExit(f"::error::Debug-only component leaked into Release: {debug_component}.")

print("Verified Release APK: package identity, non-debuggable build, scoped permissions,")
print("private External Audio service, Android media/listener contracts, and no Debug-only components.")
PY
