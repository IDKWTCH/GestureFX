import java.net.URI
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Optional local signing config via gitignored android/keystore.properties or CI environment variables.
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun signingProp(envName: String, propName: String): String? =
    System.getenv(envName)?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty(propName)?.takeIf { it.isNotBlank() }

val releaseKeystorePath = signingProp("KEYSTORE_FILE", "storeFile")
val releaseKeystorePassword = signingProp("KEYSTORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingProp("KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingProp("KEY_PASSWORD", "keyPassword")
val hasReleaseSigning = !releaseKeystorePath.isNullOrBlank() &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank() &&
    file(releaseKeystorePath).exists()
val requireReleaseSigning = System.getenv("REQUIRE_RELEASE_SIGNING") == "true"

android {
    namespace = "com.gesturefx.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.gesturefx.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 4
        versionName = "1.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = when {
                hasReleaseSigning -> signingConfigs.getByName("release")
                requireReleaseSigning -> throw GradleException(
                    "Release signing credentials are missing. Configure GitHub Actions secrets " +
                        "(ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, " +
                        "ANDROID_KEY_PASSWORD) or android/keystore.properties. See docs/RELEASE_SIGNING.md."
                )
                else -> signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Keep MediaPipe .task/.tflite models uncompressed so TFLite/MediaPipe can mmap them directly.
        noCompress += listOf("task", "tflite")
    }

    packaging {
        jniLibs {
            // Compress native .so libraries inside the APK to shrink download size (~50% smaller);
            // Android extracts them on install while .task/.tflite models stay uncompressed for mmap.
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Jetpack Compose
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // CameraX
    val cameraxVersion = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")

    // MediaPipe Tasks Vision (Hand Landmarker + Gesture Recognizer)
    implementation("com.google.mediapipe:tasks-vision:0.10.20")

    // Unit testing
    testImplementation("junit:junit:4.13.2")
}

tasks.register("downloadModels") {
    group = "gesturefx"
    description = "Downloads MediaPipe Gesture Recognizer model into src/main/assets/models/"

    val modelsDir = file("src/main/assets/models")
    val modelFiles = mapOf(
        "gesture_recognizer.task" to
            "https://storage.googleapis.com/mediapipe-models/gesture_recognizer/gesture_recognizer/float16/latest/gesture_recognizer.task",
        "selfie_segmenter.tflite" to
            "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_segmenter/float16/latest/selfie_segmenter.tflite"
    )

    outputs.dir(modelsDir)

    doLast {
        modelsDir.mkdirs()
        modelFiles.forEach { (name, url) ->
            val target = File(modelsDir, name)
            if (target.exists() && target.length() > 1_000_000L) {
                logger.lifecycle("Model already present: ${target.name} (${target.length()} bytes)")
            } else {
                logger.lifecycle("Downloading $name from $url ...")
                URI(url).toURL().openStream().use { input ->
                    target.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                logger.lifecycle("Saved ${target.name} (${target.length()} bytes)")
            }
        }
    }
}
