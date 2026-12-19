import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing: secrets never touch the repository.
// They are read from environment variables (LECTOR_STORE_FILE, LECTOR_STORE_PASSWORD,
// LECTOR_KEY_ALIAS, LECTOR_KEY_PASSWORD) and, if missing, from the
// keystore.properties file at the project root (already in .gitignore).
val signingProperties = Properties()
val signingPropertiesFile = rootProject.file("keystore.properties")
if (signingPropertiesFile.exists()) {
    signingPropertiesFile.inputStream().use { signingProperties.load(it) }
}

fun signingValue(envVar: String, property: String): String? =
    System.getenv(envVar)?.takeIf { it.isNotBlank() }
        ?: signingProperties.getProperty(property)?.takeIf { it.isNotBlank() }

android {
    namespace = "com.ziracode.qrreader"
    compileSdk = 36

    // Signing data; if any value is missing, the release is built unsigned,
    // so the project never breaks because of this.
    val releaseStoreFile = signingValue("LECTOR_STORE_FILE", "storeFile")?.let { rootProject.file(it) }
    val releaseStorePassword = signingValue("LECTOR_STORE_PASSWORD", "storePassword")
    val releaseKeyAlias = signingValue("LECTOR_KEY_ALIAS", "keyAlias")
    val releaseKeyPassword = signingValue("LECTOR_KEY_PASSWORD", "keyPassword")

    if (releaseStoreFile != null && releaseStorePassword != null &&
        releaseKeyAlias != null && releaseKeyPassword != null
    ) {
        signingConfigs {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "com.ziracode.qrreader"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
    }

    buildTypes {
        // Own package: the debug build installs next to the Play version
        // (signed with another key) instead of having to replace it.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    // Camera: CameraX (Apache-2.0)
    val camerax = "1.6.2"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // QR decoding: ZXing core (Apache-2.0), no network
    implementation("com.google.zxing:core:3.5.4")

    // JVM unit tests
    testImplementation("junit:junit:4.13.2")
}
