package com.aistudio.bravova.expressive

import android.app.Application
import com.aistudio.bravova.adapters.RemoteContentCache
import com.aistudio.bravova.app.AppState
import com.aistudio.bravova.app.Bootstrap
import com.aistudio.bravova.expressive.ui.BrandScheme
import kotlin.concurrent.thread

/**
 * Mismo arranque que BravoVa (Bootstrap, en :core). Esta app todavía no está registrada en
 * Firebase, así que entra sin cliente de inicio de sesión (funciona como invitado) y sin App Check:
 * mientras el servidor esté en «vigilar», Bravo IA le responde igual.
 */
class ExpressiveApplication : Application() {
    lateinit var app: AppState
        private set
    lateinit var contentCache: RemoteContentCache
        private set

    override fun onCreate() {
        super.onCreate()
        val started = Bootstrap.start(this, BuildConfig.BRAVIA_SERVER, webClientId = "")
        app = started.app
        contentCache = started.contentCache
        // La paleta (cálculo HCT) se prepara mientras Android crea la pantalla
        thread(name = "paleta") { BrandScheme.light; BrandScheme.dark }
    }
}
