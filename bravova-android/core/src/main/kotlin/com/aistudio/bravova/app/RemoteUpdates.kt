package com.aistudio.bravova.app

import android.util.Log
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.RemoteContentCache
import com.aistudio.bravova.domain.Ports
import com.aistudio.bravova.domain.RemoteContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Trae lo publicado desde BravDev al arrancar, sin hacer esperar a nadie:
 * - si llega en menos de `waitingAtMost`, la tienda se abre ya con los cambios;
 * - si tarda más (o no hay conexión), se guarda y se aplica en el próximo arranque.
 * El aviso de Inicio sí se muestra en cuanto llega.
 */
object RemoteUpdates {
    suspend fun refresh(app: AppState, cache: RemoteContentCache, scope: CoroutineScope, waitingAtMostMs: Long) {
        app.notice = Catalog.shared.content.notice
        val download = scope.async(Dispatchers.IO) { Ports.remoteContent.fetch() }
        val arrived = withTimeoutOrNull(waitingAtMostMs) { download.await() }
        if (arrived != null || download.isCompleted) {
            receive(arrived, app, cache, applyNow = true)
        } else {
            scope.launch { receive(download.await(), app, cache, applyNow = false) }
        }
    }

    private fun receive(content: RemoteContent?, app: AppState, cache: RemoteContentCache, applyNow: Boolean) {
        val valid = content?.takeIf { it.revision > Catalog.shared.content.revision }?.validated(Catalog.shared.knownSkus)
        if (valid == null) {
            Log.i("BravoVa", "NUBE revision=${Catalog.shared.content.revision}")
            return
        }
        cache.save(valid)
        if (applyNow) Catalog.shared.apply(valid)
        app.notice = valid.notice
        Log.i("BravoVa", "NUBE revision=${valid.revision} aplicada=$applyNow")
    }
}
