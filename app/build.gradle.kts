plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "app.padelumpire"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.padelumpire"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // Two apps from one codebase. "classic" is the original Padel Umpire, unchanged.
    // "v3" is the esports redesign: its own app id, so both install side by side on the same phone.
    flavorDimensions += "ui"
    productFlavors {
        create("classic") {
            dimension = "ui"
            resValue("string", "app_name", "Padel Umpire")
            buildConfigField("boolean", "V3", "false")
        }
        create("v3") {
            dimension = "ui"
            applicationIdSuffix = ".v3"
            versionNameSuffix = "-v3"
            resValue("string", "app_name", "PadelPop")
            buildConfigField("boolean", "V3", "true")
        }
    }

    signingConfigs {
        // A fixed debug key kept in the repo, so the SHA-1 you register for Google sign-in never changes.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("debug") }
        release { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    androidResources { noCompress += "ogg" }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
                it.systemProperty("robolectric.dependency.repo.id", "central-mirror")
                it.maxHeapSize = "2g"
                // The shared tests in src/test describe the classic app (its screens and full calls).
                // The v3 flavor runs its own screen walk-through and scoreboard themes, plus the shared engine tests in :engine.
                if (it.name.contains("V3")) {
                    it.filter.includeTestsMatching("app.padelumpire.V3ScreensTest")
                    it.filter.includeTestsMatching("app.padelumpire.ThemeScreensTest")
                    it.filter.includeTestsMatching("app.padelumpire.WatchLinkTest")
                    it.filter.includeTestsMatching("app.padelumpire.ScoreFixScreensTest")
                }
            }
        }
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":watchshared"))
    // PadelPop only: the link to the PadelPop watch app (Wear OS data layer).
    "v3Implementation"("com.google.android.gms:play-services-wearable:19.0.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2025.04.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    // Optional AI helper: only used when the player turns it on with their own Anthropic API key.
    implementation("com.anthropic:anthropic-java:3.16.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
