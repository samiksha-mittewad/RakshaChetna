import java.net.URI
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Properties
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val localConfig = Properties().apply {
    val configFile = rootProject.file("local.properties")
    if (configFile.isFile) configFile.inputStream().use(::load)
}
val supabaseUrl = localConfig.getProperty("SUPABASE_URL", "").trim()
    .replace(Regex("/(?:rest|auth)/v1/?$"), "")
    .takeIf { it.matches(Regex("https://[a-z0-9-]+\\.supabase\\.co/?")) }.orEmpty()
val supabaseKey = localConfig.getProperty("SUPABASE_PUBLISHABLE_KEY", "").trim()
    .takeIf { it.matches(Regex("sb_publishable_[A-Za-z0-9_-]+")) }.orEmpty()

fun backendUrl(value: String?, debug: Boolean): String {
    val normalized = value?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
        ?: return if (debug) "http://127.0.0.1:8000/api/v1" else ""
    val parsed = runCatching { URI(normalized) }.getOrNull() ?: return ""
    val host = parsed.host?.trimEnd('.')?.lowercase() ?: return ""
    val namedHttpsHost = parsed.scheme == "https" && host.contains('.') &&
        host.any { it in 'a'..'z' } && !host.endsWith(".localhost") && !host.endsWith(".local") &&
        !host.endsWith(".test") && !host.endsWith(".invalid") && !host.endsWith(".example")
    val trustedTransport = namedHttpsHost ||
        (debug && parsed.scheme == "https") ||
        (debug && parsed.scheme == "http" && host == "127.0.0.1" && parsed.port == 8000)
    return normalized.takeIf {
        trustedTransport && parsed.host != null && parsed.rawPath == "/api/v1" &&
            parsed.rawUserInfo == null && parsed.rawQuery == null && parsed.rawFragment == null
    }.orEmpty()
}

val hostedBackend = "https://rakshachetna-backend.onrender.com/api/v1"
val debugBackend = backendUrl(localConfig.getProperty("FASTAPI_DEBUG_BASE_URL")
    ?: localConfig.getProperty("FASTAPI_BASE_URL"), debug = true)

android {
    namespace = "com.rakshachetna.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.rakshachetna.app"
        minSdk = 26
        targetSdk = 37
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$supabaseKey\"")
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            buildConfigField("String", "FASTAPI_BASE_URL", "\"$debugBackend\"")
        }
        release {
            val releaseBackend = backendUrl(hostedBackend, debug = false).also { check(it.isNotEmpty()) }
            buildConfigField("String", "FASTAPI_BASE_URL", "\"$releaseBackend\"")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

@CacheableTask
abstract class PrepareYamnetAssets : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun fetch() {
        val destination = outputDirectory.get().asFile.apply { mkdirs() }
        download(
            "https://storage.googleapis.com/mediapipe-models/audio_classifier/yamnet/float32/1/yamnet.tflite",
            "4d8b4a53282dc83ef04e3e7dbc4fbc98082e34e44ed798e16c3a0cdd4c584faf",
            destination.resolve("yamnet.tflite")
        )
        ZipFile(destination.resolve("yamnet.tflite")).use { model ->
            model.getInputStream(model.getEntry("yamnet_label_list.txt")).use { input ->
                destination.resolve("yamnet_labels.txt").outputStream().use { input.copyTo(it) }
            }
        }
        download(
            "https://huggingface.co/rhasspy/vosk-models/resolve/e7ac2109d134b5f2404ba95389b2fb51916d4cab/en/vosk-model-small-en-us-0.15.zip",
            "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498",
            destination.resolve("vosk-en.zip"),
            45_000_000
        )
        download(
            "https://www.apache.org/licenses/LICENSE-2.0.txt",
            "cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30",
            destination.resolve("yamnet-LICENSE.txt")
        )
    }

    private fun download(url: String, checksum: String, file: File, limit: Int = 4_200_000) {
        val bytes = URI(url).toURL().openConnection().apply {
            connectTimeout = 15_000
            readTimeout = 90_000
        }.getInputStream().use { it.readNBytes(limit + 1) }
        check(bytes.size <= limit && HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(bytes)
        ) == checksum) { "Integrity check failed for ${file.name}" }
        file.writeBytes(bytes)
    }
}

val prepareYamnetAssets = tasks.register<PrepareYamnetAssets>("prepareYamnetAssets") {
    outputDirectory.set(layout.buildDirectory.dir("generated/yamnet"))
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(prepareYamnetAssets, PrepareYamnetAssets::outputDirectory)
}

dependencies {
    implementation(libs.litert.cpu)
    implementation(libs.vosk.android) { exclude(group = "net.java.dev.jna", module = "jna") }
    implementation(variantOf(libs.jna.android) { artifactType("aar") })
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.ktor.android)
    implementation(libs.ktor.okhttp)
    implementation(libs.androidx.work.runtime)
    implementation(libs.serialization.json)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.ktor.mock)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}