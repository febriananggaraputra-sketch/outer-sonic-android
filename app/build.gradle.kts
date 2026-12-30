plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// GitHub-hosted runners create a fresh default debug keystore for each job attempt.
// Give every CI QA snapshot a distinct package identity so it can be installed beside
// an older snapshot without uninstalling the app or losing its local data.
val qaRunNumber = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull
val qaRunAttempt = providers.environmentVariable("GITHUB_RUN_ATTEMPT").orNull ?: "1"
val qaApplicationIdSuffix = qaRunNumber?.let {
    ".osultraqa.r${it}.a${qaRunAttempt}"
} ?: ".osultraqa.local"
val qaVersionNameSuffix = qaRunNumber?.let {
    "-qa${it}a${qaRunAttempt}"
} ?: "-qa-local"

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
        versionCode = 19
        versionName = "0.3.15-os-ultra-external-qa"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = qaApplicationIdSuffix
            versionNameSuffix = qaVersionNameSuffix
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
