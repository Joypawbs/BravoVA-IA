import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    // Firebase Auth (mismo proyecto que iOS): lee app/google-services.json
    alias(libs.plugins.google.services)
}

// Clave de Gemini: solo de la variable de entorno GEMINI_API_KEY (secreto del CI) o de
// local.properties, que no se sube. Nunca en el repo ni en la línea de comandos. Si el secreto
// trae algo alrededor (comillas, "GEMINI_API_KEY=", espacios) se toma solo la parte con forma de clave.
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

/** Valor de la variable de entorno (CI) o de local.properties (esta PC); nunca del repo. */
fun secret(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() } ?: local.getProperty(name)

val geminiKey: String = run {
    val raw = (System.getenv("GEMINI_API_KEY") ?: local.getProperty("GEMINI_API_KEY") ?: "").trim()
    Regex("AIza[0-9A-Za-z_-]{35}").find(raw)?.value ?: raw.trim('"', '\'', ' ')
}

// vX.Y.Z → X*10000 + Y*100 + Z, igual que la IPA (el CI pasa -PappVersion=4.3.0)
val appVersion = (findProperty("appVersion") as String?) ?: "4.3.0"
val appVersionCode = appVersion.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    .let { (it.getOrElse(0) { 0 } * 10000) + (it.getOrElse(1) { 0 } * 100) + it.getOrElse(2) { 0 } }

android {
    namespace = "com.aistudio.bravova"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        // Mismo identificador que la app de Android de antes: se instala encima
        applicationId = "com.aistudio.bravova.rdshop"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"")
    }

    // Firma de lanzamiento. El keystore y su contraseña llegan de los secretos del CI
    // (BRAVOVA_KEYSTORE_FILE + BRAVOVA_KEYSTORE_PASSWORD) o de local.properties en esta PC
    // (BRAVOVA_KEYSTORE_FILE + BRAVOVA_KEYSTORE_PASSWORD_FILE, un archivo fuera del repo).
    // Sin keystore, la versión optimizada se firma con la clave de depuración para poder probarla.
    val releaseKeystore = secret("BRAVOVA_KEYSTORE_FILE")?.let(::file)?.takeIf { it.exists() }
    val releasePassword = secret("BRAVOVA_KEYSTORE_PASSWORD")
        ?: secret("BRAVOVA_KEYSTORE_PASSWORD_FILE")?.let { file(it).takeIf { f -> f.exists() }?.readText()?.trim() }
    signingConfigs {
        if (releaseKeystore != null && releasePassword != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releasePassword
                keyAlias = secret("BRAVOVA_KEY_ALIAS") ?: "bravova"
                keyPassword = releasePassword
            }
        }
    }

    buildTypes {
        release {
            // R8: la versión que se publica va optimizada (Compose sin depuración es mucho más fluido)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Un solo catálogo para las dos apps: los JSON salen de la carpeta de iOS. Las fotos de
    // estudio (tools/preparar_fotos_android.sh) se copian a build/fotos antes de compilar.
    sourceSets.getByName("main").assets.srcDirs("../../bravova-ios/BravoVa/Resources/Datos", "build/fotos")

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.biometric)
    implementation(libs.osmdroid)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.credentials)
    implementation(libs.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.kotlinx.coroutines.play.services)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
}
