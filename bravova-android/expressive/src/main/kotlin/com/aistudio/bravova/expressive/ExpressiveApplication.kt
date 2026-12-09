package com.aistudio.bravova.expressive

import android.app.Application
import com.aistudio.bravova.adapters.RemoteContentCache
import com.aistudio.bravova.app.AppState
import com.aistudio.bravova.app.Bootstrap
import com.aistudio.bravova.expressive.ui.BrandScheme
import kotlin.concurrent.thread

/**
 * Mismo arranque que BravoVa (Bootstrap, en :core). Esta app todavía no está registrada en
 * Firebase, así que entra sin cliente de inicio de sesión: funciona como invitado.
 */
class ExpressiveApplication : Application() {
    lateinit var app: AppState
        private set
    lateinit var contentCache: RemoteContentCache
        private set

    override fun onCreate() {
        super.onCreate()
        val started = Bootstrap.start(this, BuildConfig.GEMINI_API_KEY, webClientId = "")
        app = started.app
        contentCache = started.contentCache
        // La paleta (cálculo HCT) se prepara mientras Android crea la pantalla
        thread(name = "paleta") { BrandScheme.light; BrandScheme.dark }
    }
}
