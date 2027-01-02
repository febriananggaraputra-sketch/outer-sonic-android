plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// QA distribution uses one stable package identity. Update-compatible QA APKs
// must be signed with the same dedicated keystore on every CI run. The key is
// injected only from GitHub Actions secrets and is never stored in this repository.
val qaKeystorePath = providers.environmentVariable("OUTERSONIC_QA_KEYSTORE_PATH").orNull
val qaStorePassword = providers.environmentVariable("OUTERSONIC_QA_STORE_PASSWORD").orNull
val qaKeyAlias = providers.environmentVariable("OUTERSONIC_QA_KEY_ALIAS").orNull
val qaKeyPassword = providers.environmentVariable("OUTERSONIC_QA_KEY_PASSWORD").orNull
val hasStableQaSigning = listOf(
    qaKeystorePath,
    qaStorePassword,
    qaKeyAlias,
    qaKeyPassword
).all { !it.isNullOrBlank() }

// CI builds receive monotonically increasing version codes so Android recognizes
// every stable-package QA APK as an update rather than a same/older build.
val ciRunNumber = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull()
val ciRunAttempt = providers.environmentVariable("GITHUB_RUN_ATTEMPT").orNull?.toIntOrNull() ?: 1
val appVersionCode = ciRunNumber?.let { 1_000_000 + it * 1_000 + ciRunAttempt } ?: 19

android {
    namespace = "com.outersonic.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.outersonic.app"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = "0.3.15-os-ultra-external-qa"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasStableQaSigning) {
            create("qa") {
                storeFile = file(qaKeystorePath!!)
                storePassword = qaStorePassword
                keyAlias = qaKeyAlias
                keyPassword = qaKeyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".qa"
            versionNameSuffix = "-qa"
            if (hasStableQaSigning) {
                signingConfig = signingConfigs.getByName("qa")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    implementation(project(":audio-engine"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
