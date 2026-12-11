package com.aistudio.bravova

import android.app.Application
import android.provider.Settings
import com.aistudio.bravova.adapters.AppCheckProviders
import com.aistudio.bravova.adapters.RemoteContentCache
import com.aistudio.bravova.app.AppState
import com.aistudio.bravova.app.Bootstrap
import com.aistudio.bravova.ui.easter.Easter
import com.aistudio.bravova.ui.easter.EasterEffects

/** Arma los adaptadores una sola vez (sobreviven a girar o recrear la pantalla). */
class BravoVaApplication : Application() {
    lateinit var app: AppState
        private set
    lateinit var contentCache: RemoteContentCache
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        val started = Bootstrap.start(
            this, BuildConfig.BRAVIA_SERVER, getString(R.string.default_web_client_id),
            // App Check: Play Integrity (publicada) o depuración (pruebas)
            appCheck = AppCheckProviders.factory(),
        )
        app = started.app
        contentCache = started.contentCache
        Easter.celebrate = started.haptics::play
        // "Quitar animaciones" del sistema: los huevos solo muestran la frase y suenan
        EasterEffects.reduceMotion = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    companion object {
        lateinit var instance: BravoVaApplication
            private set
    }
}
