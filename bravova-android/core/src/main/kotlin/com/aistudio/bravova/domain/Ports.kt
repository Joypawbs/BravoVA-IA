package com.aistudio.bravova.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

/*
 * Puertos de la arquitectura hexagonal: lo que el dominio necesita del mundo exterior.
 * El dominio solo conoce estas interfaces; los adaptadores (carpeta adapters/) las implementan.
 */

/** Guardado local de datos del usuario (carrito, listas, pedidos, favoritos...). Mismas claves que iOS. */
interface PersistencePort {
    /** Valor guardado como JSON */
    fun <T> load(serializer: KSerializer<T>, key: String): T?
    fun <T> save(serializer: KSerializer<T>, value: T, key: String)
    fun string(key: String): String?
    fun setString(key: String, value: String?)
}

inline fun <reified T> PersistencePort.load(key: String): T? = load(serializer<T>(), key)
inline fun <reified T> PersistencePort.save(value: T, key: String) = save(serializer<T>(), value, key)

/** Un turno anterior de la conversación con el asistente. */
data class AssistantTurn(val fromUser: Boolean, val text: String)

/** Asistente de IA que responde por fragmentos. El adaptador decide modelos, reintentos y plazos. */
interface AssistantPort {
    val isAvailable: Boolean
    fun stream(
        instruction: String, schema: String, history: List<AssistantTurn>,
        prompt: String, imageJpeg: ByteArray?,
    ): Flow<String>
}

/**
 * Contenido publicado desde BravDev (precios, nombres, avisos). null = no hay o no se pudo leer:
 * la app sigue con lo que trae dentro y con la última copia buena.
 */
fun interface RemoteContentPort {
    suspend fun fetch(): RemoteContent?
}

/** Punto de inyección: la app usa el adaptador real; las pruebas pueden cambiarlo. */
object Ports {
    lateinit var persistence: PersistencePort
    lateinit var assistant: AssistantPort
    lateinit var remoteContent: RemoteContentPort
}
