import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// BravoVa Expressive: la misma app (dominio y adaptadores de :core) con una interfaz nueva hecha
// solo con Material 3 Expressive, para Android 17 en adelante. Se instala junto a BravoVa.

// Clave de Gemini: igual que en :app, solo de GEMINI_API_KEY (secreto del CI) o de local.properties
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

val geminiKey: String = run {
    val raw = (System.getenv("GEMINI_API_KEY") ?: local.getProperty("GEMINI_API_KEY") ?: "").trim()
    Regex("AIza[0-9A-Za-z_-]{35}").find(raw)?.value ?: raw.trim('"', '\'', ' ')
}

val appVersion = (findProperty("appVersion") as String?) ?: "4.8.0"
val appVersionCode = appVersion.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    .let { (it.getOrElse(0) { 0 } * 10000) + (it.getOrElse(1) { 0 } * 100) + it.getOrElse(2) { 0 } }

android {
    namespace = "com.aistudio.bravova.expressive"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.aistudio.bravova.expressive"
        // Android 17 (API 37). Android 18 todavía no tiene número de API propio (su beta reporta 37)
        minSdk = 37
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"")
    }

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
        release {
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

    // El mismo catálogo y las mismas fotos de estudio que BravoVa
    sourceSets.getByName("main").assets.srcDirs("../../bravova-ios/BravoVa/Resources/Datos", "../app/build/fotos")

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions {
        // Las piezas Expressive de Material 3 1.5 todavía piden aceptarlas: se acepta una vez aquí
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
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
    implementation(libs.coil.compose)
    implementation(libs.material.kolor)
    debugImplementation(libs.compose.ui.tooling)
}
