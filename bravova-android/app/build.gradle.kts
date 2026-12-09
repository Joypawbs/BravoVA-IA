import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    // Firebase Auth (mismo proyecto que iOS): lee app/google-services.json
    alias(libs.plugins.google.services)
}

// La app ya no lleva clave de Gemini: Bravo IA pasa por el servidor (servidor/ en el repo).
// Su dirección no es secreta; se puede cambiar con -PbraviaServidor=https://… para pruebas.
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val braviaServer: String = (findProperty("braviaServidor") as String?)
    ?: "https://us-east1-gen-lang-client-0590253686.cloudfunctions.net/bravia"

// Token de depuración de App Check (solo versión de prueba en TU emulador), de local.properties o
// de la variable APPCHECK_DEBUG_TOKEN. No se pone en el CI: quedaría dentro del APK de prueba,
// que se puede descargar de los artefactos de un repo público.
val appCheckDebugToken: String =
    (System.getenv("APPCHECK_DEBUG_TOKEN") ?: local.getProperty("APPCHECK_DEBUG_TOKEN") ?: "").trim()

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
        buildConfigField("String", "BRAVIA_SERVER", "\"$braviaServer\"")
    }

    // Firma de lanzamiento: la resuelve el build.gradle.kts de la raíz (compartida con BravDev).
    // Sin keystore, la versión optimizada se firma con la clave de depuración para poder probarla.
    val releaseKeystore = rootProject.extra["firmaArchivo"] as File?
    val releasePassword = rootProject.extra["firmaClave"] as String?
    signingConfigs {
        if (releaseKeystore != null && releasePassword != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releasePassword
                keyAlias = rootProject.extra["firmaAlias"] as String
                keyPassword = releasePassword
            }
        }
    }

    buildTypes {
        debug {
            // La librería de depuración de App Check lo lee (y lo ignora en versiones no depurables)
            if (appCheckDebugToken.isNotEmpty()) resValue("string", "firebase_app_check_debug_token", appCheckDebugToken)
        }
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
    implementation(project(":core"))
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
    implementation(libs.firebase.appcheck.playintegrity)
    debugImplementation(libs.firebase.appcheck.debug)
    implementation(libs.credentials)
    implementation(libs.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.kotlinx.coroutines.play.services)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
}
