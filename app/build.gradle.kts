import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// Shared Firebase client settings are committed in firebase.properties. A machine's
// ignored local.properties or environment variables can override them when needed.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use(::load)
}
val sharedFirebaseProperties = Properties().apply {
    val file = rootProject.file("firebase.properties")
    if (file.exists()) file.inputStream().use(::load)
}

fun firebaseSetting(key: String, envName: String, default: String = ""): String =
    localProperties.getProperty("firebase.$key")
        ?: providers.environmentVariable(envName).orNull
        ?: sharedFirebaseProperties.getProperty("firebase.$key")
        ?: default

fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "ca.weeklydeals.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "ca.weeklydeals.app"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "FIREBASE_PROJECT_ID", quoted(firebaseSetting("projectId", "FIREBASE_PROJECT_ID")))
        buildConfigField("String", "FIREBASE_API_KEY", quoted(firebaseSetting("apiKey", "FIREBASE_API_KEY")))
        buildConfigField("String", "FIREBASE_APP_ID", quoted(firebaseSetting("appId", "FIREBASE_APP_ID")))
        buildConfigField("String", "FIREBASE_STORAGE_BUCKET", quoted(firebaseSetting("storageBucket", "FIREBASE_STORAGE_BUCKET")))
        // The project number; push notifications (FCM) stay off without it.
        buildConfigField("String", "FIREBASE_SENDER_ID", quoted(firebaseSetting("senderId", "FIREBASE_SENDER_ID")))
        buildConfigField("String", "FIREBASE_EMULATOR_HOST", quoted(firebaseSetting("emulatorHost", "FIREBASE_EMULATOR_HOST", "127.0.0.1")))

        // The Google Maps key for the admin dashboard map (35.3) comes from the ignored
        // local.properties (`maps.apiKey=...`) or MAPS_API_KEY, never from the repository.
        // Without it the map renders blank and the dashboard falls back to plain coordinates.
        manifestPlaceholders["MAPS_API_KEY"] =
            localProperties.getProperty("maps.apiKey") ?: providers.environmentVariable("MAPS_API_KEY").orNull ?: ""

        // Optional Google Places key for Nearby services (#48), from the ignored local.properties
        // (`places.apiKey=...`) or PLACES_API_KEY, never from the repository. Empty by default:
        // the app then uses OpenStreetMap's keyless Overpass API. See docs/saad/48.1-cloud-safeguards.md.
        // Optional Instacart Developer Platform key (#108) for "Shop at a local store", from the
        // ignored local.properties (`INSTACART_API_KEY=...`), a Gradle property or the environment,
        // never from the repository. Empty by default: the cover then offers Amazon only.
        buildConfigField(
            "String",
            "INSTACART_API_KEY",
            quoted(
                localProperties.getProperty("INSTACART_API_KEY")
                    ?: providers.gradleProperty("INSTACART_API_KEY").orNull
                    ?: providers.environmentVariable("INSTACART_API_KEY").orNull
                    ?: "",
            ),
        )
        // Optional opt-in "Talk it through" chat. The key, service URL and model name come from the
        // ignored local.properties (`GROQ_API_KEY`, `SUPPORT_CHAT_URL`, `SUPPORT_CHAT_MODEL`).
        // Any of them empty (the default) hides the feature.
        buildConfigField(
            "String",
            "SUPPORT_CHAT_URL",
            quoted(localProperties.getProperty("SUPPORT_CHAT_URL") ?: providers.environmentVariable("SUPPORT_CHAT_URL").orNull ?: ""),
        )
        buildConfigField(
            "String",
            "SUPPORT_CHAT_MODEL",
            quoted(localProperties.getProperty("SUPPORT_CHAT_MODEL") ?: providers.environmentVariable("SUPPORT_CHAT_MODEL").orNull ?: ""),
        )
        buildConfigField(
            "String",
            "GROQ_API_KEY",
            quoted(localProperties.getProperty("GROQ_API_KEY") ?: providers.environmentVariable("GROQ_API_KEY").orNull ?: ""),
        )
        buildConfigField(
            "String",
            "PLACES_API_KEY",
            quoted(localProperties.getProperty("places.apiKey") ?: providers.environmentVariable("PLACES_API_KEY").orNull ?: ""),
        )
    }

    buildTypes {
        debug {
            val useEmulator = firebaseSetting("useEmulator", "FIREBASE_USE_EMULATOR", "true").toBoolean()
            buildConfigField("boolean", "FIREBASE_USE_EMULATOR", useEmulator.toString())
        }
        release {
            buildConfigField("boolean", "FIREBASE_USE_EMULATOR", "false")
            optimization {
                enable = false
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // MediaPipe memory-maps assets/yamnet.tflite (backlog 11.2), which needs it stored uncompressed.
    androidResources {
        noCompress += "tflite"
    }

    packaging {
        // JNA (pulled in by Vosk, 39.3) also ships ABIs that no other library here supports and
        // that Android 12+ phones never use; dropping them keeps the APK's ABI list consistent.
        jniLibs.excludes += listOf("lib/armeabi/**", "lib/mips/**", "lib/mips64/**")
    }

    lint {
        // Spanish covers settings only until backlog 19.2; other screens fall back to English on purpose.
        warning += "MissingTranslation"
    }
    testOptions {
        // android.util.Log returns defaults in JVM unit tests instead of throwing.
        unitTests.isReturnDefaultValues = true
        // Robolectric tests (Room, Keystore fakes) need merged Android resources.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric reaches into java.base internals to fake FileDescriptor behaviour.
            // JDK 16+ closes those packages by default, so every other Robolectric project
            // needs this too; without it every Robolectric test dies in beforeTest().
            it.jvmArgs(
                "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
                "--add-opens=java.base/java.lang=ALL-UNNAMED",
                "--add-opens=java.base/java.util=ALL-UNNAMED",
                "--add-opens=java.base/java.io=ALL-UNNAMED",
                "--add-opens=java.base/java.net=ALL-UNNAMED",
                "--add-opens=java.base/java.nio.charset=ALL-UNNAMED",
                "--add-opens=java.base/java.text=ALL-UNNAMED",
                "--add-opens=java.base/java.time=ALL-UNNAMED",
            )
            // Robolectric resolves its android-all jars as URLs and mangles any path that
            // contains a space ("C:\Users\Jane Doe" becomes "C:\Users\Jane%20Doe"), so a
            // workspace under a home directory with a space in it cannot load them at all.
            // Redirect its Maven cache to a space-free directory, which does download the
            // jars on first use. Only Windows needs this; elsewhere Robolectric's default
            // cache works. Override with -ProbolectricCache=<dir> if C: is not writable.
            if (System.getProperty("os.name").startsWith("Windows")) {
                it.systemProperty(
                    "maven.repo.local",
                    (project.findProperty("robolectricCache") as String?) ?: "C:\\robolectric-cache",
                )
            }
        }
    }
}

/**
 * Downloads Vosk's small English speech model for the voice trigger (backlog 39.3) and unpacks it
 * into generated assets, so the 41 MB zip never goes into git. The zip is kept in the Gradle user
 * home, so it is downloaded once per machine and survives `clean`, and it must match [sha256]
 * (pinned below) before it is used. Offline with no cached zip: download [url] by hand and put it
 * at the path in the error message.
 *
 * The unpacked folder gets a `version` file (the zip's checksum); `VoskModelInstaller` copies the
 * model out of the APK again only when that changes.
 */
abstract class FetchVoskModel : DefaultTask() {
    @get:Input abstract val url: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:Input abstract val assetDir: Property<String>

    /** Where the downloaded zip is kept between builds; not an output, so `clean` keeps it. */
    @get:Internal abstract val cacheDir: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @get:Inject abstract val archives: ArchiveOperations
    @get:Inject abstract val fileSystem: FileSystemOperations

    @TaskAction
    fun fetch() {
        val expected = sha256.get()
        val zip = cacheDir.get().file(url.get().substringAfterLast('/')).asFile
        if (!zip.isFile || sha256Of(zip) != expected) download(zip, expected)
        val output = outputDir.get().asFile
        fileSystem.delete { delete(output) }
        fileSystem.copy {
            from(archives.zipTree(zip))
            // Drop the zip's top folder ("vosk-model-small-en-us-0.15/") so the asset path stays fixed.
            eachFile { path = assetDir.get() + "/" + path.substringAfter('/') }
            includeEmptyDirs = false
            into(output)
        }
        File(output, assetDir.get() + "/version").writeText(expected)
    }

    private fun download(zip: File, expected: String) {
        zip.parentFile.mkdirs()
        val partial = File(zip.path + ".part")
        try {
            URI(url.get()).toURL().openStream().use { input -> partial.outputStream().use { input.copyTo(it) } }
        } catch (e: java.io.IOException) {
            partial.delete()
            throw GradleException("Could not download ${url.get()} (${e.message}). Download it by hand to $zip.", e)
        }
        val actual = sha256Of(partial)
        if (actual != expected) {
            partial.delete()
            throw GradleException("${url.get()} has checksum $actual, expected $expected. Not using it.")
        }
        Files.move(partial.toPath(), zip.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

val fetchVoskModel = tasks.register<FetchVoskModel>("fetchVoskModel") {
    url.set("https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip")
    sha256.set("30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498")
    // Must match VoskModelInstaller.ASSET_DIR.
    assetDir.set("vosk-model-en")
    cacheDir.set(File(gradle.gradleUserHomeDir, "caches/weeklydeals-vosk"))
    outputDir.set(layout.buildDirectory.dir("generated/voskModel/assets"))
}

// Every variant (debug, release and the unit tests' merged assets) gets the model.
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(fetchVoskModel, FetchVoskModel::outputDir)
    }
}

// Exported Room schemas are committed so every database change is reviewable (design doc 3.3.3.c).
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    // Only encrypted document sharing uses Functions and Storage.
    implementation(libs.firebase.functions)
    implementation(libs.firebase.storage)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.tink.android)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.play.services.location)
    implementation(libs.maps.compose)
    implementation(libs.mediapipe.tasks.audio)
    implementation(libs.vosk.android)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation("io.coil-kt.coil3:coil-test:3.3.0")
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(libs.androidx.work.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
