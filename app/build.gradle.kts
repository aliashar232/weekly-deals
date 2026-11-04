import java.util.Properties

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

// Exported Room schemas are committed so every database change is reviewable (design doc 3.3.3.c).
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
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
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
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
}
