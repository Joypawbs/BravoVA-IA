package com.aistudio.bravova.dev.adapters

import com.aistudio.bravova.dev.domain.Cloud
import com.aistudio.bravova.dev.domain.CloudError
import com.aistudio.bravova.dev.domain.CloudFailure
import com.aistudio.bravova.dev.domain.Snapshot
import com.aistudio.bravova.domain.CloudData
import com.aistudio.bravova.domain.RemoteContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * API de contenidos de GitHub sobre un solo archivo (contenido.json del repositorio de datos).
 * El token solo viaja en la cabecera Authorization y nunca se imprime.
 */
class GitHubClient(
    private val http: OkHttpClient = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build(),
) : Cloud {
    /**
     * Con token: API de GitHub (al instante y con el sha para publicar). Sin token: la misma CDN
     * pública que lee BravoVa (sin límite de consultas; sin token no se publica).
     */
    override suspend fun read(token: String?): Snapshot? {
        if (token.isNullOrEmpty()) return readPublic()
        val (code, body) = send(request("$API_URL?ref=${CloudData.BRANCH}", token).get().build())
        return when (code) {
            200 -> parse { json.decodeFromString<ContentFile>(body) }.let { file ->
                val raw = parse { String(Base64.getMimeDecoder().decode(file.content), Charsets.UTF_8) }
                Snapshot(parse { RemoteContent.json.decodeFromString<RemoteContent>(raw) }, file.sha)
            }
            // ¿Falta el archivo (nada publicado aún) o falta el repositorio entero?
            404 -> if (repoExists(token)) null else throw CloudFailure(CloudError.RepoMissing)
            else -> throw CloudFailure(error(code))
        }
    }

    /** Si otro publicó después de leer `sha`, GitHub lo rechaza en vez de pisar su trabajo */
    override suspend fun write(content: RemoteContent, replacing: String?, token: String): String {
        val body = WriteBody(
            message = "BravDev: revisión ${content.revision}",
            content = Base64.getEncoder().encodeToString(content.encodedForCloud().toByteArray(Charsets.UTF_8)),
            sha = replacing?.takeIf { it.isNotEmpty() },
            branch = CloudData.BRANCH,
        )
        val put = request(API_URL, token).put(json.encodeToString(WriteBody.serializer(), body).toRequestBody(JSON)).build()
        val (code, reply) = send(put)
        return when {
            code == 200 || code == 201 -> parse { json.decodeFromString<WriteReply>(reply).content.sha }
            code == 409 -> throw CloudFailure(CloudError.Conflict)
            // GitHub responde 422 cuando el sha ya no es el del archivo: otro publicó antes
            code == 422 && body.sha != null -> throw CloudFailure(CloudError.Conflict)
            code == 404 -> throw CloudFailure(CloudError.RepoMissing)
            else -> throw CloudFailure(error(code))
        }
    }

    override suspend fun checkAccess(token: String) {
        val (code, body) = send(request(REPO_URL, token).get().build())
        when (code) {
            200 -> if (runCatching { json.decodeFromString<RepoInfo>(body) }.getOrNull()?.permissions?.push != true) {
                throw CloudFailure(CloudError.NoPermission)
            }
            404 -> throw CloudFailure(CloudError.RepoMissing)
            else -> throw CloudFailure(error(code))
        }
    }

    private suspend fun readPublic(): Snapshot? {
        val (code, body) = send(Request.Builder().url(CloudData.RAW_URL).cacheControl(CacheControl.FORCE_NETWORK).build())
        return when (code) {
            200 -> Snapshot(parse { RemoteContent.json.decodeFromString<RemoteContent>(body) }, sha = null)
            404 -> null
            else -> throw CloudFailure(CloudError.Server(code))
        }
    }

    private suspend fun repoExists(token: String): Boolean = send(request(REPO_URL, token).get().build()).first == 200

    private fun request(url: String, token: String?): Request.Builder = Request.Builder().url(url)
        .cacheControl(CacheControl.FORCE_NETWORK)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "BravDev-Android")
        .apply { token?.takeIf { it.isNotEmpty() }?.let { header("Authorization", "Bearer $it") } }

    private suspend fun send(request: Request): Pair<Int, String> = withContext(Dispatchers.IO) {
        try {
            http.newCall(request).execute().use { it.code to it.body.string() }
        } catch (_: IOException) {
            throw CloudFailure(CloudError.Offline)
        }
    }

    private inline fun <T> parse(block: () -> T): T =
        runCatching(block).getOrElse { throw CloudFailure(CloudError.InvalidData) }

    @Serializable private class ContentFile(val sha: String, val content: String)
    @Serializable private class WriteBody(val message: String, val content: String, val sha: String? = null, val branch: String)
    @Serializable private class WriteReply(val content: File) {
        @Serializable class File(val sha: String)
    }
    @Serializable private class RepoInfo(val permissions: Permissions? = null) {
        @Serializable class Permissions(val push: Boolean = false)
    }

    companion object {
        private const val REPO_URL = "https://api.github.com/repos/${CloudData.OWNER}/${CloudData.REPO}"
        private const val API_URL = "$REPO_URL/contents/${CloudData.PATH}"
        private val JSON = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

        /** Errores comunes de GitHub en palabras de la tienda */
        fun error(code: Int): CloudError = when (code) {
            401 -> CloudError.Unauthorized
            403 -> CloudError.NoPermission
            else -> CloudError.Server(code)
        }
    }
}
