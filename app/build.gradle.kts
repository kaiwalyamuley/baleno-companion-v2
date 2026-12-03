plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    lint { abortOnError = false; checkReleaseBuilds = false; xmlReport = true }
    namespace = "com.baleno.companion"
    compileSdk = 35

    // v2 build counter (set by the "Build v2" workflow). Version codes start at 2001, above every
    // v0.1.x build, so v2 installs as an update over v0.1.20 and keeps all data.
    val buildNumber = (System.getenv("V2_BUILD") ?: System.getenv("GITHUB_RUN_NUMBER"))?.toIntOrNull() ?: 1

    // Google Maps key: from the MAPS_API_KEY GitHub secret (CI) or a local gradle property.
    // Without it the app still builds; the Map screen then shows setup steps instead.
    val mapsKey = System.getenv("MAPS_API_KEY")?.trim().orEmpty()
        .ifEmpty { (project.findProperty("MAPS_API_KEY") as String?).orEmpty() }

    defaultConfig {
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey
        buildConfigField("boolean", "HAS_MAPS_KEY", if (mapsKey.isBlank()) "false" else "true")
        applicationId = "com.baleno.companion"
        minSdk = 24          // Android 7.0 — covers almost every aftermarket head unit
        targetSdk = 34
        versionCode = 2000 + buildNumber
        // "2.1.0" etc. from the Build v2 workflow (major.minor in version.txt, patch counted per release).
        versionName = System.getenv("V2_VERSION") ?: "2.0.${buildNumber - 1}"
    }

    // CI writes app/release.jks from a repository secret. The same key must sign every
    // build, otherwise Android refuses to install an update over the previous version.
    val releaseKeystore = file("release.jks")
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (releaseKeystore.exists()) signingConfigs.getByName("release")
            else signingConfigs.getByName("debug")
        }
    }

    // "full" declares a NotificationListenerService (Now Playing track info + Maps turn-by-turn).
    // Play Protect in India blocks browser-installed apps that declare one, so "lite" (Standard)
    // leaves it out and installs normally.
    flavorDimensions += "edition"
    productFlavors {
        create("lite") {
            dimension = "edition"
            buildConfigField("boolean", "MEDIA_ACCESS", "false")
        }
        create("full") {
            dimension = "edition"
            buildConfigField("boolean", "MEDIA_ACCESS", "true")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.maps.android:maps-compose:6.2.1")
    // OpenStreetMap map view: used when no Google Maps key is configured.
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // Play Services Maps pulls an old androidx.fragment; the Activity Result API needs >= 1.3.
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    // QR code for "where I parked" (pure Java encoder, no camera / scanning).
    implementation("com.google.zxing:core:3.5.3")

    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    testImplementation("junit:junit:4.13.2")
}
