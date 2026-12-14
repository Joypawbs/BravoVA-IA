// Núcleo compartido por BravoVa y BravoVa Expressive: dominio (reglas del negocio),
// adaptadores (catálogo, nube, servidor de Bravo IA, sesión) y el estado de la app. Sin pantallas: cada app
// dibuja su propia interfaz encima de esto.
plugins {
    alias(libs.plugins.android.library)
    // El estado observable (mutableStateOf) se lee desde Compose en las dos apps
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.aistudio.bravova.core"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 26
        // Las reglas de R8 que hagan falta viajan con el módulo hasta cada app
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    // api: las apps leen directamente el estado y los modelos de aquí
    api(libs.compose.runtime)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.android)
    implementation(libs.core.ktx)
    implementation(libs.coil)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    // api: la versión de firebase-auth (que va en api) la fija este BOM también para las apps
    api(platform(libs.firebase.bom))
    api(libs.firebase.auth)
    // App Check: el token que el servidor de Bravo IA pide (cada app elige su proveedor)
    api(libs.firebase.appcheck)
    implementation(libs.credentials)
    implementation(libs.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.kotlinx.coroutines.play.services)
    testImplementation(libs.junit)
}
