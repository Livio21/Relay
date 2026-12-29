import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose.compiler)
}

/** Puts the Last.fm key of whoever builds Relay into the shared code. Without one the app says so on the tracking page. */
abstract class WriteBuildKeys : DefaultTask() {
    @get:Input
    abstract val keys: MapProperty<String, String>

    @get:OutputDirectory
    abstract val folder: DirectoryProperty

    @TaskAction
    fun write() {
        val lines = keys.get().toSortedMap().map { (name, value) ->
            check(value.all { it.isLetterOrDigit() }) { "$name may only hold letters and digits." }
            "    const val $name = \"$value\""
        }
        folder.file("dev/relay/music/BuildKeys.kt").get().asFile.apply { parentFile.mkdirs() }
            .writeText("package dev.relay.music\n\nobject BuildKeys {\n${lines.joinToString("\n")}\n}\n")
    }
}

val localProperties = providers.fileContents(rootProject.layout.projectDirectory.file("local.properties")).asText.map { text ->
    Properties().apply { load(text.reader()) }
}
val writeBuildKeys = tasks.register<WriteBuildKeys>("writeBuildKeys") {
    // From local.properties, or from the environment where GitHub builds.
    listOf("LASTFM_API_KEY", "LASTFM_SHARED_SECRET").forEach { name ->
        keys.put(name, localProperties.map { it.getProperty(name).orEmpty() }.filter { it.isNotBlank() }.orElse(providers.environmentVariable(name)).orElse("").map { it.trim() })
    }
    folder.set(layout.buildDirectory.dir("generated/buildKeys"))
}

kotlin {
    android {
        namespace = "dev.relay.music.shared"
        compileSdk = 36
        minSdk = 23
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        androidResources {
            enable = true
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    // What the Xcode project in iosApp links, on a Mac.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "RelayShared"
            isStatic = true
            binaryOption("bundleId", "dev.relay.music.shared")
        }
    }
    jvmToolchain(17)

    sourceSets {
        commonMain { kotlin.srcDir(writeBuildKeys) }
        commonMain.dependencies {
            implementation(libs.compose.foundation)
            implementation(compose.components.resources)
            implementation(libs.coil.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            // Lyrics and listening history online; every platform brings its own engine below.
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            // Its file paths are part of what the Mac and iPhone apps hand over.
            api(libs.okio)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.android)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        val desktopMain by getting {
            dependencies {
                implementation(libs.ktor.client.java)
            }
        }
        val desktopTest by getting {
            dependencies {
                // Offscreen ComposeScene screenshots; test-only, never shipped.
                implementation(compose.desktop.currentOs)
            }
        }
    }
}
