package com.aistudio.bravova.adapters

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation

/**
 * Fotos de producto como en iOS (ProductPhotos.swift): sin fondo, recortadas y centradas.
 * Orden: memoria → dentro del APK (las 750 de estudio, tools/preparar_fotos_android.sh) →
 * disco (las ya bajadas) → internet, si el ahorro de datos lo permite.
 */
object ProductPhotos {
    private val studio = Regex("^[A-Z]{3}-\\d{3}\\.png$")
    @Volatile private var bundled: Set<String> = emptySet()

    lateinit var loader: ImageLoader
        private set

    fun install(context: Context) {
        bundled = runCatching { context.assets.list("fotos")?.toSet() }.getOrNull().orEmpty()
        loader = ImageLoader.Builder(context)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
            .diskCache { DiskCache.Builder().directory(context.filesDir.resolve("Fotos")).maxSizeBytes(150L * 1024 * 1024).build() }
            .crossfade(200)
            .build()
    }

    /** Foto de estudio incluida en el APK para esta URL, si la hay */
    private fun bundledAsset(url: String): String? {
        val name = url.substringAfterLast('/')
        return if (studio.matches(name) && name in bundled) "file:///android_asset/fotos/$name" else null
    }

    /** Foto de la app oficial (rama fotos-ia, carpeta oficial/): fondo blanco, ya recortada */
    fun isOfficial(url: String): Boolean = "/oficial/" in url

    /** Pedido de la foto. Con ahorro de datos solo se usan las incluidas y las ya guardadas. */
    fun request(context: Context, url: String, dataSaver: Boolean): ImageRequest {
        val local = bundledAsset(url)
        return ImageRequest.Builder(context)
            .data(local ?: url)
            .memoryCacheKey("$url#recorte")
            .networkCachePolicy(if (dataSaver && local == null) CachePolicy.DISABLED else CachePolicy.ENABLED)
            // Las fotos oficiales ya vienen recortadas (van sobre una tarjeta clara): sin quitar el fondo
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
