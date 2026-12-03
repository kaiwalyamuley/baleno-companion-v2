plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    lint { abortOnError = false; checkReleaseBuilds = false; xmlReport = true }
    namespace = "com.baleno.phonelink"
    compileSdk = 35

    val buildNumber = (System.getenv("V2_BUILD") ?: System.getenv("GITHUB_RUN_NUMBER"))?.toIntOrNull() ?: 1

    defaultConfig {
        applicationId = "com.baleno.phonelink"
        minSdk = 26
        targetSdk = 34
        versionCode = 2000 + buildNumber
        versionName = System.getenv("V2_VERSION") ?: "2.0.${buildNumber - 1}"
    }

    // Signed with the same key as the head-unit app (written by CI).
    val releaseKeystore = rootProject.file("app/release.jks")
    signingConfigs {
        create("release") {
            if (releaseKeystore.exists()) {
                storeFile = releaseKeystore
                storeType = "pkcs12"
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "baleno"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = if (releaseKeystore.exists()) signingConfigs.getByName("release")
            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
}
