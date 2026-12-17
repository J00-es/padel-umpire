plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// PadelPop 4: the PadelPop web app (web/) shipped inside an Android app, so it looks and works exactly like the
// web version, plus what only an app can do: read the clicker's volume buttons, use the phone's own speech
// recognition and voices, and keep the screen on. Its own app id, so it installs next to Padel Umpire and PadelPop.
// Build the web app first (cd web && npm run build): its dist/ folder is packed into the APK as it is.

val webDist = rootProject.file("web/dist")
val webAssets = layout.buildDirectory.dir("generated/webAssets")

val copyWeb by tasks.registering(Sync::class) {
    from(webDist) {
        // No service worker in the app: the files are already on the phone.
        exclude("sw.js", "workbox-*.js", "registerSW.js", "manifest.webmanifest", "*.apk")
    }
    into(webAssets.map { it.dir("web") })
    doFirst { check(webDist.resolve("index.html").exists()) { "Build the web app first: cd web && npm run build" } }
}

android {
    namespace = "app.padelumpire.pop"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.padelumpire.pop"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "4.0"
    }

    signingConfigs {
        // The same fixed debug key as the other apps.
        getByName("debug") {
            storeFile = rootProject.file("app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("debug") }
        release { isMinifyEnabled = false }
    }
    sourceSets["main"].assets.srcDir(webAssets)
    // The umpire clips are already compressed.
    androidResources { noCompress += listOf("m4a", "mp3", "ogg", "png", "ttf", "woff2") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

tasks.named("preBuild") { dependsOn(copyWeb) }

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.webkit:webkit:1.12.1")
    // The PadelPop watch app (Wear OS): score to the wrist, taps from it.
    implementation(project(":watchshared"))
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
}
