rootProject.name = "BravoVa"

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

// Dominio, adaptadores y estado compartidos por BravoVa y BravoVa Expressive
include(":core")
include(":app")
// BravDev: la app para administrar BravoVa (precios, aviso, envío) y publicar en la nube
include(":bravdev")
// BravoVa Expressive: interfaz nueva en Material 3 Expressive (Android 17+), mismo :core
include(":expressive")
