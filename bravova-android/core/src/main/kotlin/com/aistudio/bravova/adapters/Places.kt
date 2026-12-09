package com.aistudio.bravova.adapters

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import com.aistudio.bravova.domain.DeliveryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Ubicación actual y búsqueda de direcciones escritas (para marcar la puerta en el mapa). */
object Places {
    /** Centro de Santo Domingo: donde abre el mapa si no hay punto */
    val santoDomingo = DeliveryPoint(18.4861, -69.9312)

    /** Una lectura de la ubicación (null si no hay permiso o no responde en 15 s) */
    @SuppressLint("MissingPermission")
    suspend fun currentLocation(context: Context): DeliveryPoint? = runCatching {
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        // El combinado (Android 12+) es el más rápido; si no, GPS o red, el que esté encendido
        val candidates = listOfNotNull(
            LocationManager.FUSED_PROVIDER.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
            LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER,
        )
        val provider = candidates.firstOrNull { manager.isProviderEnabled(it) } ?: return null
        val fresh = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val cancel = CancellationSignal()
                    cont.invokeOnCancellation { cancel.cancel() }
                    manager.getCurrentLocation(provider, cancel, context.mainExecutor) { if (cont.isActive) cont.resume(it) }
                }
            }
        } else null
        (fresh ?: manager.getLastKnownLocation(provider))?.let { DeliveryPoint(it.latitude, it.longitude) }
    }.getOrNull()

    /** Busca lo escrito (en República Dominicana) y devuelve el primer punto */
    @Suppress("DEPRECATION")
    suspend fun find(context: Context, text: String): DeliveryPoint? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        runCatching {
            Geocoder(context, Locale("es", "DO")).getFromLocationName("$text, República Dominicana", 1)
                ?.firstOrNull()?.let { DeliveryPoint(it.latitude, it.longitude) }
        }.getOrNull()
    }
}
