plugins {
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":composeApp"))
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.jaudiotagger)
    testImplementation(kotlin("test"))
}

// The app ships for Apple silicon. The Linux library is for running and testing it on other computers.
val onMac = System.getProperty("os.name").startsWith("Mac")
val nativeOutput = layout.buildDirectory.dir("generated/native")
val compileNativeAudio = tasks.register<Exec>("compileNativeAudio") {
    val javaInclude = javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(17))
    }.get().metadata.installationPath.asFile.resolve("include")
    // The sound itself is shared with the iPhone app.
    val sound = rootProject.file("audio")
    val sources = files(fileTree("src/main/cpp"), fileTree(sound))
    val output = nativeOutput.get().file(System.mapLibraryName("relay_audio")).asFile
    inputs.files(sources)
    outputs.file(output)
    doFirst { output.parentFile.mkdirs() }
    commandLine(
        if (onMac) listOf("clang", "-dynamiclib", "-arch", "arm64", "-mmacosx-version-min=11.0") else listOf("cc", "-shared", "-fPIC"),
    )
    args("-O2", "-I$sound", "-I$javaInclude", "-I${javaInclude.resolve(if (onMac) "darwin" else "linux")}")
    args("-o", output, file("src/main/cpp/relay_audio_jni.c"), sound.resolve("relay_audio.c"))
    args(
        if (onMac) listOf("AudioToolbox", "AudioUnit", "CoreAudio", "CoreFoundation").flatMap { listOf("-framework", it) }
        else listOf("-lm", "-lpthread", "-ldl"),
    )
}

tasks.processResources {
    dependsOn(compileNativeAudio)
    from(nativeOutput) { into("native") }
}

tasks.test {
    // Plays to nowhere, since a build server has no speakers.
    environment("RELAY_AUDIO_NULL", "1")
    // File names in any language, which a Mac has by itself.
    if (!onMac) environment("LC_ALL", "C.UTF-8")
}

compose.desktop {
    application {
        mainClass = "dev.relay.music.desktop.MainKt"
        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Dmg)
            packageName = "Relay"
            description = "Relay music player"
            // The last two are for going online, which the packaged Java leaves out otherwise.
            modules("jdk.unsupported", "java.net.http", "jdk.crypto.ec")
            // Mirrors RELAY_VERSION's numeric triple (see gradle.properties).
            packageVersion = providers.gradleProperty("RELAY_VERSION").get().removeSuffix("-SNAPSHOT")
            macOS {
                bundleID = "dev.relay.music.desktop"
                appCategory = "public.app-category.music"
                minimumSystemVersion = "11.0"
                iconFile.set(file("icons/Relay.icns"))
                // macOS shows these when it asks whether Relay may open the folder.
                infoPlist {
                    extraKeysRawXml = listOf(
                        "NSAppleMusicUsageDescription", "NSDesktopFolderUsageDescription", "NSDocumentsFolderUsageDescription",
                        "NSDownloadsFolderUsageDescription", "NSRemovableVolumesUsageDescription", "NSNetworkVolumesUsageDescription",
                    ).joinToString("\n") { "<key>$it</key><string>Relay plays the music in the folder you choose.</string>" }
                }
            }
        }
    }
}
