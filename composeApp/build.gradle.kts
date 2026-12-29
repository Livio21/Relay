import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose.compiler)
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
        commonMain.dependencies {
            implementation(libs.compose.foundation)
            implementation(compose.components.resources)
            implementation(libs.coil.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            // Its file paths are part of what the Mac and iPhone apps hand over.
            api(libs.okio)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        val desktopTest by getting {
            dependencies {
                // Offscreen ComposeScene screenshots; test-only, never shipped.
                implementation(compose.desktop.currentOs)
            }
        }
    }
}
