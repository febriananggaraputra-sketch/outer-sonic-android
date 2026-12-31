#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "::error::Usage: $0 <release-apk> (APK file must exist and be non-empty)."
  exit 2
fi
apk_path="$1"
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
  echo "::error::Release package ID mismatch: expected com.outersonic.app, got '$package_name'."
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
blocks = re.split(r"(?m)^\s*E:\s*", manifest)[1:]
component_tags = {"activity", "activity-alias", "service", "receiver", "provider"}
package_name = "com.outersonic.app"


def element_header(block: str) -> str:
    lines = block.splitlines()
    return lines[0].strip() if lines else ""


def attribute(block: str, name: str):
    pattern = re.compile(rf"^\s*A:\s+android:{re.escape(name)}\([^)]*\)=(.*)$")
    for line in block.splitlines():
        match = pattern.match(line)
        if not match:
            continue
        raw = match.group(1).strip()
        quoted = re.match(r'^"([^"\\]*(?:\\.[^"\\]*)*)"', raw)
        if quoted:
            return quoted.group(1)
        typed = re.match(r"\(type\s+0x[0-9a-fA-F]+\)(.*)$", raw)
        return (typed.group(1) if typed else raw).strip()
    return None


def normalized_name(name: str) -> str:
    if name.startswith("."):
        return package_name + name
    if "." not in name:
        return package_name + "." + name
    return name


def is_exported(raw):
    if raw is None:
        return False
    lowered = raw.lower()
    if lowered == "true":
        return True
    if lowered == "false":
        return False
    try:
        return int(raw, 0) != 0
    except ValueError:
        raise SystemExit(f"::error::Cannot interpret android:exported value '{raw}'.")


components = []
application = None
for block in blocks:
    header = element_header(block)
    tag = header.split(maxsplit=1)[0] if header else ""
    if tag == "application":
        application = block
    if tag not in component_tags:
        continue
    raw_name = attribute(block, "name")
    if not raw_name:
        raise SystemExit(f"::error::Release manifest has a {tag} without android:name.")
    raw_exported = attribute(block, "exported")
    components.append({
        "tag": tag,
        "name": normalized_name(raw_name),
        "permission": attribute(block, "permission"),
        "exported": is_exported(raw_exported),
    })

# A new exported component or a permission change requires an explicit review here.
expected_components = {
    "com.outersonic.app.MainActivity": (
        "activity", True, None,
    ),
    "com.outersonic.app.player.OuterSonicPlaybackService": (
        "service", True, None,
    ),
    "com.outersonic.app.audio.external.OuterSonicMediaNotificationListenerService": (
        "service", True, "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
    ),
    "com.outersonic.app.audio.external.ExternalAudioEffectService": (
        "service", False, None,
    ),
    "androidx.media3.session.BluetoothValidationActivity": (
        "activity", True, "android.permission.BLUETOOTH_PRIVILEGED",
    ),
    "androidx.profileinstaller.ProfileInstallReceiver": (
        "receiver", True, "android.permission.DUMP",
    ),
    "androidx.startup.InitializationProvider": (
        "provider", False, None,
    ),
}

by_name = {}
for component in components:
    by_name.setdefault(component["name"], []).append(component)

for name, (expected_tag, expected_exported, expected_permission) in expected_components.items():
    matches = by_name.get(name, [])
    if len(matches) != 1:
        raise SystemExit(
            f"::error::Expected exactly one {expected_tag} {name}; found {len(matches)}."
        )
    component = matches[0]
    if component["tag"] != expected_tag:
        raise SystemExit(
            f"::error::{name} must be a {expected_tag}, found {component['tag']}."
        )
    if component["exported"] != expected_exported:
        state = "exported" if expected_exported else "private (not exported)"
        raise SystemExit(f"::error::{name} must remain {state} in Release.")
    if component["permission"] != expected_permission:
        raise SystemExit(
            f"::error::{name} permission mismatch: expected {expected_permission!r}, "
            f"found {component['permission']!r}."
        )

allowed_exports = {
    name: permission
    for name, (_, exported, permission) in expected_components.items()
    if exported
}
for component in components:
    if not component["exported"]:
        continue
    expected_permission = allowed_exports.get(component["name"])
    if component["name"] not in allowed_exports:
        raise SystemExit(
            f"::error::Unexpected exported component in Release: "
            f"{component['tag']} {component['name']}. Add an explicit reviewed allowlist entry only if required."
        )
    if component["permission"] != expected_permission:
        raise SystemExit(
            f"::error::Exported component permission mismatch for {component['name']}: "
            f"expected {expected_permission!r}, found {component['permission']!r}."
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
print("exact exported-component allowlist and permissions, private External Audio/Startup components,")
print("TLS network security configuration, and no Debug-only components.")
PY
