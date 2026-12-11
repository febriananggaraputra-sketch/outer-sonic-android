# ADR 0001: Android build toolchain

- Status: Accepted for Stage 1
- Date: 2026-12-12

## Decision

Use a native Android application with Kotlin, Jetpack Compose, Android Gradle Plugin 9.5.0, Gradle 9.6.0, JDK 17, and built-in Kotlin support. Use the Kotlin Compose compiler plugin at 2.2.10, the Compose BOM 2026.12.00, compile SDK Android 17 QPR2 (37.2), target SDK 36, and minimum SDK 26.

## Context

The initial product is Android-first. The project needs a currently supported toolchain that can compile against the current Compose stable line and API 37.2 while retaining a broad runtime floor.

AGP 9.5.0 lists Gradle 9.6.0 and JDK 17 as its default build requirements and supports API 37. AGP 9.0 and later provide built-in Kotlin support. For AGP 9.0 through 9.5, the built-in Kotlin runtime uses Kotlin Gradle Plugin 2.2.10. The Compose compiler plugin is therefore aligned to 2.2.10 for this project stage.

The Compose BOM 2026.12.00 resolves to Compose 1.13.1, whose AAR metadata requires compile SDK 37.1 or later. Android 17 QPR2 provides minor SDK 37.2, which satisfies that requirement. The application keeps target SDK 36 to defer Android 17 runtime behavior opt-in until compatibility review.

## Consequences

- Do not also apply org.jetbrains.kotlin.android; AGP built-in Kotlin is enabled.
- Keep Java source and target compatibility at 17.
- Compile against Android 17 QPR2 (37.2); keep target SDK at 36 for this foundation stage.
- CI installs Gradle 9.6.0, Android SDK platform 37.2, and Build Tools 37.0.0.
- Revisit the toolchain only when a required library or platform API forces a controlled update.

## References

- https://developer.android.com/build/releases/agp-9-5-0-release-notes
- https://developer.android.com/build/migrate-to-built-in-kotlin
- https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler
- https://developer.android.com/blog/posts/android-17-qpr-2-is-live-in-aosp
- https://kotlinlang.org/docs/gradle-configure-project.html
