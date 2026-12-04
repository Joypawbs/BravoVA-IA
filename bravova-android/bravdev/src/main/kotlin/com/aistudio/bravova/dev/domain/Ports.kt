package com.aistudio.bravova.dev.domain

import com.aistudio.bravova.domain.CloudData
import com.aistudio.bravova.domain.RemoteContent

/*
 * Puertos de BravDev: lo que el estado necesita del mundo de afuera. Los adaptadores (GitHub, el
 * llavero de Android y el disco) viven en ../adapters; las pruebas usan versiones de mentira.
 */

/** Lo publicado y el identificador del archivo en GitHub (hace falta para reemplazarlo) */
data class Snapshot(val content: RemoteContent, val sha: String?)

/** Errores de la nube contados en palabras de la tienda, no de programador */
sealed class CloudError(val message: String) {
    data object NoToken : CloudError("Falta el token de GitHub. Agrégalo en Ajustes.")
    data object Unauthorized : CloudError("El token no es válido o venció. Crea uno nuevo en Ajustes.")
    data object RepoMissing : CloudError("No existe el repositorio ${CloudData.OWNER}/${CloudData.REPO}.")
    data object NoPermission : CloudError("El token no puede escribir en ${CloudData.REPO}. Dale permiso de Contents: lectura y escritura.")
    data object Conflict : CloudError("Alguien publicó mientras tanto. Se cargó lo nuevo: revisa y vuelve a publicar.")
    data object Offline : CloudError("Sin conexión. Tus cambios quedan guardados en este teléfono.")
    data object InvalidData : CloudError("Lo publicado no se pudo leer.")
    data class Server(val code: Int) : CloudError("GitHub respondió con un error ($code). Inténtalo en un momento.")
}

/** El fallo de una llamada a la nube, con su error ya traducido */
class CloudFailure(val error: CloudError) : Exception(error.message)

/** El repositorio de datos (contenido.json) */
interface Cloud {
    /** Lo publicado ahora mismo; null = todavía no se publicó nada */
    suspend fun read(token: String?): Snapshot?

    /** Publica y devuelve el sha nuevo. Si otro publicó después de `sha`, falla con Conflict */
    suspend fun write(content: RemoteContent, replacing: String?, token: String): String

    /** Que el token sea válido y pueda escribir en el repositorio de datos */
    suspend fun checkAccess(token: String)
}

/** El token de GitHub, solo en este teléfono */
interface TokenStore {
    val token: String?
    fun save(token: String)
    fun remove()
}

/** El borrador y la última revisión conocida, guardados en este teléfono */
interface DraftDisk {
    fun load(key: String): RemoteContent?
    fun save(key: String, content: RemoteContent)
}
