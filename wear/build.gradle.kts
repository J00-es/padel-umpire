plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// PadelPop for Wear OS watches (Pixel Watch, Galaxy Watch…). It is a remote and a score display for PadelPop on
// the phone, plus shot counting from the watch's motion sensors. It must share the phone app's id (PadelPop 4, app.padelumpire.pop) and signing
// key: Wear OS only lets an app talk to its own phone app.
android {
    namespace = "app.padelumpire.wear"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.padelumpire.pop"
        minSdk = 30
        targetSdk = 35
        // Same app id as the phone app, so Play needs its own numbers: 1,000,000 + the phone's.
        versionCode = 1_000_000 + (System.getenv("PP_VERSION_CODE")?.toIntOrNull() ?: 3)
        versionName = "2.1-watch"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // Store builds (Google Play): the upload key comes from the environment, never from the repo.
        // See STORE.md. Without it, release builds are left unsigned.
        System.getenv("PP_KEYSTORE")?.takeIf { it.isNotBlank() }?.let { path ->
            create("upload") {
                storeFile = file(path)
                storePassword = System.getenv("PP_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PP_KEY_ALIAS") ?: "upload"
                keyPassword = System.getenv("PP_KEY_PASSWORD") ?: System.getenv("PP_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("debug") }
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("upload")?.let { signingConfig = it }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
                it.systemProperty("robolectric.dependency.repo.id", "central-mirror")
                it.maxHeapSize = "2g"
            }
        }
    }
}

dependencies {
    implementation(project(":watchshared"))
    // The same scoring engine as the phone and the web app, for a quick match on the watch alone.
    implementation(project(":engine"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation(platform("androidx.compose:compose-bom:2025.04.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.wear.compose:compose-material:1.4.1")
    implementation("androidx.wear.compose:compose-foundation:1.4.1")
    implementation("androidx.wear:wear:1.3.0")
    // Keeps PadelPop on the watch screen during a match, with its icon on the watch face.
    implementation("androidx.wear:wear-ongoing:1.0.0")
    // Play services pulls an old Fragment library; the permission request needs 1.3 or newer.
    implementation("androidx.fragment:fragment-ktx:1.8.6")
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
