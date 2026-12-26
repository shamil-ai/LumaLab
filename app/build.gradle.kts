plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val gitCommitSha = runCatching {
    providers.exec {
        commandLine("git", "rev-parse", "--short", "HEAD")
    }.standardOutput.asText.get().trim().ifBlank { "unknown" }
}.getOrDefault("unknown")
val buildTimeUtc = System.currentTimeMillis()

android {
    namespace = "org.lumalab.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.lumalab.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 28
        versionName = "1.0.28"
        buildConfigField("String", "GIT_COMMIT_SHA", "\"$gitCommitSha\"")
        buildConfigField("long", "BUILD_TIME_UTC", "${buildTimeUtc}L")

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        create("release") {
            val envKeystorePath = System.getenv("LUMALAB_KEYSTORE_PATH")
            if (!envKeystorePath.isNullOrBlank()) {
                storeFile = file(envKeystorePath)
                storePassword = System.getenv("LUMALAB_KEYSTORE_PASSWORD") ?: "android"
                keyAlias = System.getenv("LUMALAB_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = System.getenv("LUMALAB_KEY_PASSWORD") ?: "android"
            } else {
                val debugCfg = signingConfigs.findByName("debug")
                storeFile = debugCfg?.storeFile
                    ?: file("${System.getProperty("user.home")}/.android/debug.keystore")
                storePassword = debugCfg?.storePassword ?: "android"
                keyAlias = debugCfg?.keyAlias ?: "androiddebugkey"
                keyPassword = debugCfg?.keyPassword ?: "android"
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        noCompress += listOf("ttf", "otf", "png", "jpg", "jpeg", "webp", "plab", "mp3", "mp4", "tflite", "traineddata")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            pickFirsts += listOf("**/libc++_shared.so")
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation("org.opencv:opencv:4.10.0")
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    implementation("com.caverock:androidsvg-aar:1.4")

    debugImplementation(libs.androidx.compose.ui.tooling)
}
