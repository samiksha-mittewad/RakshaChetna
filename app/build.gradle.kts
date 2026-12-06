import java.net.URI
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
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
        release {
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
        download(
            "https://www.apache.org/licenses/LICENSE-2.0.txt",
            "cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30",
            destination.resolve("yamnet-LICENSE.txt")
        )
    }

    private fun download(url: String, checksum: String, file: File) {
        val bytes = URI(url).toURL().openConnection().apply {
            connectTimeout = 15_000
            readTimeout = 30_000
        }.getInputStream().use { it.readNBytes(4_200_001) }
        check(bytes.size <= 4_200_000 && HexFormat.of().formatHex(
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
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.ktor.android)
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
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}