import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Firma del release: los secretos nunca tocan el repositorio.
// Se leen de variables de entorno (LECTOR_STORE_FILE, LECTOR_STORE_PASSWORD,
// LECTOR_KEY_ALIAS, LECTOR_KEY_PASSWORD) y, si faltan, del archivo
// keystore.properties de la raíz del proyecto (ya está en .gitignore).
val propiedadesFirma = Properties()
val archivoFirma = rootProject.file("keystore.properties")
if (archivoFirma.exists()) {
    archivoFirma.inputStream().use { propiedadesFirma.load(it) }
}

fun datoFirma(entorno: String, propiedad: String): String? =
    System.getenv(entorno)?.takeIf { it.isNotBlank() }
        ?: propiedadesFirma.getProperty(propiedad)?.takeIf { it.isNotBlank() }

android {
    namespace = "com.ziracode.qrreader"
    compileSdk = 36

    // Datos de la firma; si falta alguno, el release se compila sin firmar
    // (igual que hasta ahora), asi que el proyecto nunca se rompe por esto.
    val ficheroAlmacen = datoFirma("LECTOR_STORE_FILE", "storeFile")?.let { rootProject.file(it) }
    val claveAlmacen = datoFirma("LECTOR_STORE_PASSWORD", "storePassword")
    val aliasFirma = datoFirma("LECTOR_KEY_ALIAS", "keyAlias")
    val claveFirma = datoFirma("LECTOR_KEY_PASSWORD", "keyPassword")

    if (ficheroAlmacen != null && claveAlmacen != null && aliasFirma != null && claveFirma != null) {
        signingConfigs {
            create("release") {
                storeFile = ficheroAlmacen
                storePassword = claveAlmacen
                keyAlias = aliasFirma
                keyPassword = claveFirma
            }
        }
    }

    defaultConfig {
        applicationId = "com.ziracode.qrreader"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }

    buildTypes {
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

    // Cámara: CameraX (Apache-2.0)
    val camerax = "1.6.2"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // Decodificación de QR: ZXing core (Apache-2.0), sin red
    implementation("com.google.zxing:core:3.5.4")

    // Tests unitarios en la JVM
    testImplementation("junit:junit:4.13.2")
}
