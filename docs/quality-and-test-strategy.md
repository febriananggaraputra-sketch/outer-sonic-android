# Outer Sonic — Quality and Test Strategy

## 1. Testing philosophy

Test software behavior and digital audio deterministically without requiring physical hardware for every development cycle. Use emulator/cloud devices for application behavior and digital signal fixtures for DSP behavior. Physical testing remains mandatory before making claims about real acoustic, Bluetooth, OEM, or hardware compatibility.

## 2. Test layers

### A. Static and build checks
- Gradle configuration and dependency resolution.
- Kotlin compilation and lint.
- Android manifest and permission review.
- Dependency vulnerability/license review.
- Reproducible release build checks where possible.

### B. Unit tests
- Preset serialization and migrations.
- DSP parameter validation and bounds.
- Gain staging and bypass logic.
- Device classification rules.
- Compatibility-state logic.
- AI recommendation constraints.
- Subscription entitlement rules.
- Offline behavior.

### C. DSP signal tests
Use generated and checked-in test fixtures such as silence, impulse, sine sweeps, multi-tone signals, pink noise, and representative speech/music samples where licensing permits.

Measure:
- Frequency response.
- Output peak and clipping.
- RMS/peak gain changes.
- Channel balance and routing.
- NaN/Inf and invalid-state behavior.
- Sample-rate and channel reconfiguration.
- Bypass equivalence.
- Processing stability over sustained runs.

Thresholds must be defined from the DSP design and test harness before declaring each module production-ready. Do not invent measurement results.

### D. Android emulator/instrumented tests
- Install, launch, navigation, and lifecycle.
- Audio focus and background playback behavior.
- Media loading, seek, pause/resume, and error states.
- Rotation, screen sizes, and accessibility checks.
- Route/device event handling where the emulator supports it.
- Permission flows and denial behavior.
- No-crash and process-recovery tests.

### E. Cloud device tests
Use Firebase Test Lab or equivalent supported device-cloud testing for:
- Android versions and screen configurations.
- App install/startup.
- UI journeys and regression tests.
- Crash and ANR detection.
- Test logs, screenshots, and videos when available.

Cloud virtual devices do not prove actual acoustic behavior, Bluetooth codec compatibility, vendor audio effects, or every OEM route.

### F. AI evaluation
- Curated test scenarios for known and unknown devices.
- Verify recommendations stay within DSP-safe bounds.
- Compare AI recommendations against expected profile rules.
- Measure consistency across repeated runs.
- Test hallucinated device characteristics and unsupported claims.
- Test offline fallback and network failures.
- Keep a regression dataset for every model/prompt update.

### G. External integration matrix
Track each app/device/Android combination separately:
- Supported integration path.
- Processing attachment success.
- Processing verification method.
- Known restrictions.
- Last test date and test evidence.

Do not mark an app as supported solely because its audio can be detected.

## 3. Example acceptance criteria

### Equalizer
- Every band changes the expected frequency region.
- Band gain remains within approved bounds.
- Combined gain does not create unbounded peaks.
- Bypass returns the intended original path.
- Parameter changes do not cause audible clicks beyond the agreed test threshold.

### Limiter and clipping protection
- Over-threshold test input is constrained according to the configured ceiling.
- Output does not produce digital overflow.
- Recovery after overload is stable and does not remain unintentionally muted.

### Player
- Supported test media opens and plays.
- Pause, seek, stop, and resume work.
- Audio focus/lifecycle behavior is handled.
- Errors are visible and recoverable.
- Video audio remains synchronized within the agreed tolerance.

### Device profiles
- Route changes are detected when Android reports them.
- Correct profile is selected when a verified matching profile exists.
- Unknown devices receive a safe generic profile.
- Disconnect/reconnect does not leave stale device state.

### Compatibility status
- A feature is only marked active after the actual processing path is attached and verified using a known method.
- Unsupported/unknown status is clearly distinguished from success.
- Loss of processing is reflected in UI state.

### AI Pickup
- Recommendations identify the profile source/confidence.
- Recommendations stay within DSP bounds.
- Unknown device claims are avoided.
- User can accept, reject, or reset recommendations.
- Offline fallback works.

## 4. Performance and stability

Measure on emulators and later confirm on physical devices:
- CPU and memory usage.
- App startup time.
- Playback interruptions and underruns.
- Battery impact during sustained playback.
- Thermal behavior on physical devices.
- Background service and notification behavior.
- Recovery from audio route changes and process death.

Numeric release thresholds must be set after the initial baseline measurement and documented per target device class.

## 5. Release gates

A release candidate must have:
- Successful clean build.
- Passing unit and instrumented test suites.
- Passing DSP regression suite.
- No unresolved release-blocking or critical security bugs.
- Reviewed permissions and privacy behavior.
- Known limitations documented.
- Release APK/AAB signed and install-tested.
- Test report attached to the release.

## 6. Physical verification

Before final public release, verify on a practical hardware sample:
- Android phone speaker.
- Wired headset or USB DAC.
- Bluetooth TWS, including the user's AirPods Pro.
- Bluetooth speaker.
- Car audio or compatible external audio path when accessible.

Physical verification is also necessary for real microphone acoustics, Bluetooth codec/offload behavior, OEM audio effects, and external PA/DSP integrations.
