#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd "$(dirname "$0")" && pwd)"
repo_root="$(cd "$script_dir/../.." && pwd)"
verifier="$repo_root/.github/scripts/verify-release-apk-security.sh"
work_dir="$(mktemp -d)"
trap 'rm -rf "$work_dir"' EXIT

sdk="$work_dir/android-sdk"
fixture="$work_dir/manifest.xmltree"
mkdir -p "$sdk/build-tools/37.0.0"
printf 'synthetic APK fixture\n' > "$work_dir/fake.apk"

cat > "$fixture" <<'MANIFEST'
N: android=http://schemas.android.com/apk/res/android
E: manifest (line=2)
  A: package="com.outersonic.app"
  E: application (line=4)
    A: android:networkSecurityConfig(0x01010527)=@0x7f120000
    E: activity (line=8)
      A: android:name(0x01010003)="com.outersonic.app.MainActivity" (Raw: "com.outersonic.app.MainActivity")
      A: android:exported(0x01010010)=(type 0x12)0xffffffff
    E: service (line=14)
      A: android:name(0x01010003)="com.outersonic.app.player.OuterSonicPlaybackService" (Raw: "com.outersonic.app.player.OuterSonicPlaybackService")
      A: android:exported(0x01010010)=(type 0x12)0xffffffff
    E: service (line=20)
      A: android:name(0x01010003)="com.outersonic.app.audio.external.OuterSonicMediaNotificationListenerService" (Raw: "com.outersonic.app.audio.external.OuterSonicMediaNotificationListenerService")
      A: android:permission(0x01010006)="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" (Raw: "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE")
      A: android:exported(0x01010010)=(type 0x12)0xffffffff
    E: service (line=26)
      A: android:name(0x01010003)="com.outersonic.app.audio.external.ExternalAudioEffectService" (Raw: "com.outersonic.app.audio.external.ExternalAudioEffectService")
      A: android:exported(0x01010010)=(type 0x12)0x00000000
    E: activity (line=32)
      A: android:name(0x01010003)="androidx.media3.session.BluetoothValidationActivity" (Raw: "androidx.media3.session.BluetoothValidationActivity")
      A: android:permission(0x01010006)="android.permission.BLUETOOTH_PRIVILEGED" (Raw: "android.permission.BLUETOOTH_PRIVILEGED")
      A: android:exported(0x01010010)=(type 0x12)0xffffffff
    E: receiver (line=38)
      A: android:name(0x01010003)="androidx.profileinstaller.ProfileInstallReceiver" (Raw: "androidx.profileinstaller.ProfileInstallReceiver")
      A: android:permission(0x01010006)="android.permission.DUMP" (Raw: "android.permission.DUMP")
      A: android:exported(0x01010010)=(type 0x12)0xffffffff
    E: provider (line=44)
      A: android:name(0x01010003)="androidx.startup.InitializationProvider" (Raw: "androidx.startup.InitializationProvider")
      A: android:exported(0x01010010)=(type 0x12)0x00000000
MANIFEST

cat > "$sdk/build-tools/37.0.0/aapt" <<'AAPT'
#!/usr/bin/env bash
set -euo pipefail
case "$1" in
  dump)
    case "$2" in
      badging)
        echo "package: name='com.outersonic.app' versionCode='19' versionName='synthetic-test'"
        if [[ "$AAPT_FIXTURE_CASE" == debuggable ]]; then
          echo application-debuggable
        fi
        ;;
      permissions)
        if [[ "$AAPT_FIXTURE_CASE" == forbidden_permission ]]; then
          echo "uses-permission: name='android.permission.RECORD_AUDIO'"
        fi
        ;;
      xmltree)
        case "$AAPT_FIXTURE_CASE" in
          unknown_export)
            cat "$AAPT_FIXTURE_MANIFEST"
            cat <<'EXTRA'
    E: service (line=51)
      A: android:name(0x01010003)="com.example.UnreviewedService" (Raw: "com.example.UnreviewedService")
      A: android:exported(0x01010010)=(type 0x12)0xffffffff
EXTRA
            ;;
          mismatch_listener_permission)
            sed 's#android.permission.BIND_NOTIFICATION_LISTENER_SERVICE#android.permission.INTERNET#g' "$AAPT_FIXTURE_MANIFEST"
            ;;
          mismatch_media3_permission)
            sed 's#android.permission.BLUETOOTH_PRIVILEGED#android.permission.INTERNET#g' "$AAPT_FIXTURE_MANIFEST"
            ;;
          missing_expected_component)
            sed '/androidx.profileinstaller.ProfileInstallReceiver/,+2d' "$AAPT_FIXTURE_MANIFEST"
            ;;
          external_audio_exported)
            python3 - "$AAPT_FIXTURE_MANIFEST" <<'PY'
import sys
text = open(sys.argv[1], encoding="utf-8").read()
start = text.index('ExternalAudioEffectService')
end = text.index('    E:', start)
chunk = text[start:end].replace('0x00000000', '0xffffffff')
print(text[:start] + chunk + text[end:], end="")
PY
            ;;
          tls_removed)
            sed '/networkSecurityConfig/d' "$AAPT_FIXTURE_MANIFEST"
            ;;
          debug_component)
            cat "$AAPT_FIXTURE_MANIFEST"
            echo '      A: android:name="AudioEffectControlSessionProbeReceiver"'
            ;;
          *)
            cat "$AAPT_FIXTURE_MANIFEST"
            ;;
        esac
        ;;
      *) exit 2 ;;
    esac
    ;;
  *) exit 2 ;;
esac
AAPT
chmod +x "$sdk/build-tools/37.0.0/aapt"

export ANDROID_HOME="$sdk"
export AAPT_FIXTURE_MANIFEST="$fixture"
export AAPT_FIXTURE_CASE=normal

expect_pass() {
  local output
  if ! output="$(AAPT_FIXTURE_CASE=normal "$verifier" "$work_dir/fake.apk" 2>&1)"; then
    echo "FAIL: baseline fixture was rejected: $output" >&2
    exit 1
  fi
  echo "PASS: allowlisted release manifest accepted"
}

expect_fail() {
  local case_name="$1"
  local output
  if output="$(AAPT_FIXTURE_CASE="$case_name" "$verifier" "$work_dir/fake.apk" 2>&1)"; then
    echo "FAIL: $case_name fixture unexpectedly passed" >&2
    exit 1
  fi
  echo "PASS: $case_name fixture rejected"
}

bash -n "$verifier"
expect_pass
expect_fail unknown_export
expect_fail mismatch_listener_permission
expect_fail mismatch_media3_permission
expect_fail missing_expected_component
expect_fail external_audio_exported
expect_fail tls_removed
expect_fail debug_component
expect_fail debuggable
expect_fail forbidden_permission

echo "All Release APK security-gate regression fixtures passed."
