import java.util.Properties

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.google.services) apply false
}

// Firma de lanzamiento, la misma para BravoVa y BravDev. El keystore y su contraseña llegan de los
// secretos del CI (BRAVOVA_KEYSTORE_FILE + BRAVOVA_KEYSTORE_PASSWORD) o de local.properties en esta
// PC (BRAVOVA_KEYSTORE_FILE + BRAVOVA_KEYSTORE_PASSWORD_FILE, un archivo fuera del repo). Nunca en
// el repo ni en la línea de comandos. Sin keystore, cada app firma con la clave de depuración.
val local = Properties().apply {
    file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun secret(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() } ?: local.getProperty(name)

extra["firmaArchivo"] = secret("BRAVOVA_KEYSTORE_FILE")?.let(::File)?.takeIf { it.exists() }
extra["firmaClave"] = secret("BRAVOVA_KEYSTORE_PASSWORD")
    ?: secret("BRAVOVA_KEYSTORE_PASSWORD_FILE")?.let { File(it).takeIf { f -> f.exists() }?.readText()?.trim() }
extra["firmaAlias"] = secret("BRAVOVA_KEY_ALIAS") ?: "bravova"
