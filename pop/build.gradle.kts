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
        // Arcade is a website-only look (webPresentationAvailable), so its art stays out of the app.
        exclude("pop/hd-*.webp", "pop/planet-earth.webp", "pop/arena-art.webp", "pop/world-map.webp")
    }
    into(webAssets.map { it.dir("web") })
    doFirst { check(webDist.resolve("index.html").exists()) { "Build the web app first: cd web && npm run build" } }
}

android {
    namespace = "app.padelumpire.pop"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.padelumpire.pop"
        minSdk = 26
        targetSdk = 36
        // Play needs a higher number for every upload: CI passes PP_VERSION_CODE (the watch adds 1,000,000).
        // The phone adds 2,000,000 so it always outnumbers the watch build, which has the same app id: a phone
        // build then installs over a watch file put on a phone by mistake (keeping the saved matches), and the
        // watch file can no longer replace the phone app.
        versionCode = 2_000_000 + (System.getenv("PP_VERSION_CODE")?.toIntOrNull() ?: 11)
        versionName = "4.10"
    }

    signingConfigs {
        // The same fixed debug key as the other apps.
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
    // Play services pulls in an old Fragment; release lint needs 1.3+ for the permission prompts.
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    // The PadelPop watch app (Wear OS): score to the wrist, taps from it.
    implementation(project(":watchshared"))
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
}

