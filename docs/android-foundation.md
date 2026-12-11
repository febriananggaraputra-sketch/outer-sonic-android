# Android Foundation — Stage 1

## Scope of this change

This stage creates the first native Android application project. It is deliberately limited to a maintainable build foundation, the Sonic dark theme, and a real Android output-device inventory screen.

It does not implement audio playback, DSP, equalizer processing, AI recommendations, or external-app processing. Those features must not be presented as active until implemented and tested.

## Project configuration

- Android Gradle Plugin: 9.5.0
- Gradle: 9.6.0 (installed by the CI workflow)
- JDK: 17
- Built-in Kotlin support supplied by AGP 9.5; Compose compiler plugin: 2.2.10
- Jetpack Compose BOM: 2026.12.00
- Compile SDK: Android 17 QPR2 (API 37.2)
- Target SDK: 36 (runtime behavior opt-in is deliberately deferred)
- Minimum SDK: 26
- Android SDK Build Tools: 37.0.0
- Application ID: com.outersonic.app

The selected Compose BOM resolves to Compose 1.13.1, whose Android library metadata requires compile SDK 37.1 or later. The project therefore compiles against Android 17 QPR2 (37.2), while keeping target SDK 36 until Android 17 runtime behavior and compatibility have been deliberately reviewed.

The version choices follow official Android and Kotlin compatibility guidance. See:
- https://developer.android.com/build/releases/agp-9-5-0-release-notes
- https://developer.android.com/build/migrate-to-built-in-kotlin
- https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler
- https://developer.android.com/blog/posts/android-17-qpr-2-is-live-in-aosp
- https://developer.android.com/build/releases/about-agp
- https://kotlinlang.org/docs/gradle-configure-project.html

## Implemented in this stage

- Native Kotlin Android app entry point.
- Jetpack Compose dark theme using the Outer Sonic black/cyan/turquoise palette.
- Home and Device Center navigation.
- Android output inventory using AudioManager.getDevices(GET_DEVICES_OUTPUTS).
- Device family mapping for built-in, wired, Bluetooth, BLE, USB, HDMI, line, and dock outputs.
- Unit tests for key output-device mappings.
- GitHub Actions workflow for lint, local unit tests, and debug APK assembly.

The device inventory is a point-in-time list of outputs reported by Android. It does not prove that a device is the active media route or that Outer Sonic DSP is processing its audio.

## Build requirements

- JDK 17.
- Gradle 9.6.0.
- Android SDK platform 37.2.
- Android SDK Build Tools 37.0.0.

The CI workflow installs Gradle and the required Android SDK packages. It runs the following commands:

    gradle --no-daemon :app:lintDebug :app:testDebugUnitTest :app:assembleDebug

## Exit criteria

- CI build succeeds.
- Lint and unit tests pass.
- Debug APK is produced and uploaded as a workflow artifact.
- App launches in an Android emulator.
- Device Center displays the output devices reported by the emulator.

Physical Bluetooth routing, codec behavior, acoustic response, and DSP output remain outside the scope of emulator-only verification.
