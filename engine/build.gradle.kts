import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// One engine, two homes: the Android app (jvm) and the web app (js, built into web/src/engine).
kotlin {
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        testRuns["test"].executionTask.configure { testLogging { events("passed", "failed"); showStandardStreams = false } }
    }
    js(IR) {
        outputModuleName.set("padel-engine")
        browser()
        binaries.library()
        useEsModules()
        generateTypeScriptDefinitions()
        compilerOptions { target.set("es2015") }
    }
    sourceSets {
        commonMain.dependencies { api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1") }
        commonTest.dependencies { implementation(kotlin("test")) }
        jvmTest.dependencies { implementation("junit:junit:4.13.2") }
    }
}

java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

// Writes the clip id -> text list used to pre-render the bundled umpire voice.
tasks.register<JavaExec>("dumpClips") {
    val jvmMain = kotlin.jvm().compilations["main"]
    dependsOn(jvmMain.compileTaskProvider)
    classpath = files(jvmMain.output.allOutputs, jvmMain.runtimeDependencyFiles)
    mainClass.set("app.padelumpire.engine.DumpClipsKt")
    args(rootProject.file("tools").absolutePath)
}

// Keeps `./gradlew :engine:test` working: it runs the engine tests on the JVM.
tasks.register("test") { dependsOn("jvmTest") }

// Use the Node.js already on the machine (CI installs one): the settings forbid the extra download repository.
plugins.withType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin> {
    the<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec>().download.set(false)
}
rootProject.plugins.withType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin> {
    rootProject.the<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec>().download.set(false)
}
