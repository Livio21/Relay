import java.net.URI
import java.security.MessageDigest
import java.util.Properties

plugins { alias(libs.plugins.android.application) }

/** The AI model is 27 MB, so it is not kept in the repository. A build fetches exactly this file once. */
abstract class FetchModel : DefaultTask() {
    @get:Input abstract val address: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:OutputFile abstract val model: RegularFileProperty

    @TaskAction
    fun fetch() {
        val file = model.get().asFile
        fun right() = file.isFile && MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) } == sha256.get()
        if (right()) return
        file.parentFile.mkdirs()
        URI(address.get()).toURL().openStream().use { input -> file.outputStream().use(input::copyTo) }
        if (!right()) { file.delete(); throw GradleException("The model at ${address.get()} is not the expected one.") }
    }
}

val fetchModel = tasks.register<FetchModel>("fetchModel") {
    address = "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/4472b7362082ad9968fee890ca0f1e5aca36b93d/onnx/model_quantized.onnx"
    sha256 = "fcf51f1b230362b28690bb9d1809bf0431f29cad20534e3f589bd7285547f20d"
    model = layout.buildDirectory.file("model/depth-anything-v2-small-uint8.onnx")
}

val relayId = providers.gradleProperty("RELAY_APPLICATION_ID").get()

/** The same key as Relay's own, because Relay trusts no other. */
val keystore = Properties().apply { rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use(::load) }

android {
    namespace = "dev.relay.depth"
    compileSdk = 36
    defaultConfig {
        applicationId = "$relayId.depth"
        // The first Android that can draw depth.
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "1"
        // Another ABI is only for trying it on an emulator.
        ndk { abiFilters += providers.gradleProperty("depth.abi").getOrElse("arm64-v8a") }
        manifestPlaceholders["relayId"] = relayId
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    if (keystore.isNotEmpty()) signingConfigs.create("release") {
        storeFile = rootProject.file(keystore.getProperty("storeFile"))
        storePassword = keystore.getProperty("storePassword")
        keyAlias = keystore.getProperty("keyAlias")
        keyPassword = keystore.getProperty("keyPassword")
    }
    buildTypes.named("release") { signingConfig = signingConfigs.getByName(if (keystore.isNotEmpty()) "release" else "debug") }
    // Smaller to download; Android unpacks the library when it installs the add-on.
    packaging { jniLibs { useLegacyPackaging = true } }
    sourceSets["main"].assets.directories += layout.buildDirectory.dir("model").get().asFile.path
}

kotlin { jvmToolchain(17) }

tasks.named("preBuild") { dependsOn(fetchModel) }

dependencies {
    implementation(libs.onnxruntime.android)
    testImplementation(kotlin("test-junit"))
}
