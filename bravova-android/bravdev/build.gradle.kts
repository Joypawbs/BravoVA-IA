plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Misma versión que BravoVa (el CI pasa -PappVersion=4.5.0)
val appVersion = (findProperty("appVersion") as String?) ?: "4.3.0"
val appVersionCode = appVersion.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    .let { (it.getOrElse(0) { 0 } * 10000) + (it.getOrElse(1) { 0 } * 100) + it.getOrElse(2) { 0 } }

// Igual que el target de iOS (project.yml): de BravoVa solo se toma lo que no depende de nada
// más, archivo por archivo, y el catálogo. Se copia antes de compilar; nunca se edita aquí.
val shared = tasks.register<Sync>("compartirConBravoVa") {
    from("../app/src/main/kotlin") {
        include(
            "com/aistudio/bravova/domain/Models.kt",
            "com/aistudio/bravova/domain/Text.kt",
            "com/aistudio/bravova/domain/Weighing.kt",
            "com/aistudio/bravova/domain/RemoteContent.kt",
            "com/aistudio/bravova/ui/kit/BrandColors.kt",
            "com/aistudio/bravova/ui/kit/Money.kt",
        )
        into("kotlin")
    }
    // Inter, la misma letra de BravoVa (la más cercana a SF Pro)
    from("../app/src/main/res/font") {
        include("inter.ttf")
        into("res/font")
    }
    from("../../bravova-ios/BravoVa/Resources/Datos") {
        include("catalogo.json")
        into("assets")
    }
    into(layout.buildDirectory.dir("compartido"))
}
tasks.named("preBuild") { dependsOn(shared) }

android {
    namespace = "com.aistudio.bravova.dev"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        // El mismo identificador que la BravDev de iOS
        applicationId = "com.aistudio.bravova.dev"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        // Solo para un teléfono sin pantalla ni bloqueo (se compila a mano con -PsinCandado=true):
        // abre sin pedir huella ni código. El CI nunca lo usa, así lo publicado siempre lleva candado.
        buildConfigField("boolean", "SIN_CANDADO", (findProperty("sinCandado") == "true").toString())
    }

    // Firma de lanzamiento: la misma de BravoVa (ver build.gradle.kts de la raíz)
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

    sourceSets.getByName("main") {
        kotlin.directories += layout.buildDirectory.dir("compartido/kotlin").get().asFile.path
        assets.directories += layout.buildDirectory.dir("compartido/assets").get().asFile.path
        res.directories += layout.buildDirectory.dir("compartido/res").get().asFile.path
    }
    sourceSets.getByName("test") {
        // Las pruebas usan el mismo catálogo que la app
        resources.directories += layout.buildDirectory.dir("compartido/assets").get().asFile.path
    }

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
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.biometric)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
}
