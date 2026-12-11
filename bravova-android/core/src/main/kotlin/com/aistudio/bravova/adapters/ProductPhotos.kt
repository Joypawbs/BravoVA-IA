package com.aistudio.bravova.adapters

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.network.HttpException
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation

/**
 * Fotos de producto como en iOS (ProductPhotos.swift): sin fondo, recortadas y centradas.
 * Primero se intenta el recorte oficial ya hecho por el CI (recorte/<SKU>.webp, PrecutInterceptor);
 * si falta, se baja el JPG y se recorta al vuelo (CutoutTransformation).
 * Orden: memoria → recorte oficial o foto bajada → disco → internet, si el ahorro de datos lo permite.
 */
object ProductPhotos {
    private val precut = Regex("^[A-Z]{3}-\\d+\\.jpg$")

    lateinit var loader: ImageLoader
        private set

    fun install(context: Context) {
        loader = ImageLoader.Builder(context)
            // Antes de bajar nada, intenta el recorte oficial ya hecho por el CI
            .components { add(PrecutInterceptor) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
            .diskCache { DiskCache.Builder().directory(context.filesDir.resolve("Fotos")).maxSizeBytes(150L * 1024 * 1024).build() }
            .crossfade(200)
            .build()
    }

    /** Foto de la app oficial (rama fotos-ia, carpeta oficial/): fondo blanco, ya recortada */
    fun isOfficial(url: String): Boolean = "/oficial/" in url

    /**
     * URL del recorte oficial ya hecho por el CI, o null si no corresponde (igual que PrecutPhotos.swift).
     * Solo para la foto principal ("<SKU>.jpg" en "/fotos-ia/oficial/", no las del carrusel -2/-3):
     * "/oficial/" → "/recorte/" y ".jpg" → ".webp"; la query (?v=…) se conserva (rompecachés).
     */
    fun precutUrl(url: String): String? {
        val q = url.indexOf('?')
        val path = if (q >= 0) url.substring(0, q) else url
        val query = if (q >= 0) url.substring(q) else ""
        if ("/fotos-ia/oficial/" !in path) return null
        if (!precut.matches(path.substringAfterLast('/'))) return null
        return path.replace("/oficial/", "/recorte/").removeSuffix(".jpg") + ".webp" + query
    }

    /** Pedido de la foto. Con ahorro de datos solo se usan las ya guardadas (sin red). */
    fun request(context: Context, url: String, dataSaver: Boolean): ImageRequest {
        return ImageRequest.Builder(context)
            .data(url)
            .memoryCacheKey("$url#recorte")
            .networkCachePolicy(if (dataSaver) CachePolicy.DISABLED else CachePolicy.ENABLED)
            // Las oficiales traen fondo blanco puro: umbral estricto para no comerse los empaques blancos
            .transformations(if (isOfficial(url)) CutoutTransformation.official else CutoutTransformation.standard)
            // El recorte lee píxeles: hace falta un mapa de bits en memoria normal
            .allowHardware(false)
            .build()
    }

    /** Olvida las fotos ya recortadas (deslizar para actualizar en Inicio) */
    fun clear() {
        loader.memoryCache?.clear()
    }
}

/**
 * Antes de bajar una foto oficial, prueba el recorte ya hecho por el CI (recorte/<SKU>.webp).
 * Si no existe (404) se sigue con la foto normal (JPG) y el recorte al vuelo de CutoutTransformation.
 * Los 404 se recuerdan durante la sesión para no volver a pedirlos. La clave de memoria no cambia
 * ("$url#recorte"), así las dos vías comparten la misma entrada.
 */
private object PrecutInterceptor : Interceptor {
    private val misses = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        val cut = ProductPhotos.precutUrl(url)
        if (cut == null || cut in misses) return chain.proceed()
        val pedido = chain.request.newBuilder().data(cut).transformations(emptyList()).build()
        val resultado = chain.withRequest(pedido).proceed()
        if (resultado is SuccessResult) return resultado
        if (resultado is ErrorResult) {
            val t = resultado.throwable
            if (t is HttpException && t.response.code == 404) misses.add(cut)
        }
        // No hay recorte: la foto normal (JPG) con su recorte al vuelo
        return chain.proceed()
    }
}

/** Quita el fondo liso y centra el producto (ProductCutout.kt) */
private class CutoutTransformation(private val lightThreshold: Int, private val padding: Float, name: String) : Transformation() {
    companion object {
        val standard = CutoutTransformation(70, 0.06f, "recorte_v1")
        // Oficiales: umbral estricto y casi sin margen (la foto llena la tarjeta). Solo se quita el
        // fondo pegado al borde; el interior queda opaco (en modo oscuro no se ve el fondo a través).
        val official = CutoutTransformation(24, 0.02f, "recorte_oficial_v3")
    }
    override val cacheKey: String = name
    private val recent = object : LruCache<Int, Bitmap>(96) {}

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = input.width
        val h = input.height
        val pixels = IntArray(w * h)
        input.getPixels(pixels, 0, w, 0, 0, w, h)
        val key = cutoutSignature(pixels, w, h)
        recent.get(key)?.let { if (!it.isRecycled) return it }
        val result = cutoutAndCenter(pixels, w, h, padding, lightThreshold) ?: return input
        val out = Bitmap.createBitmap(result.width, result.height, Bitmap.Config.ARGB_8888)
        out.setPixels(result.pixels, 0, result.width, 0, 0, result.width, result.height)
        recent.put(key, out)
        return out
    }
}
