package com.aistudio.bravova

import android.app.Application
import android.provider.Settings
import com.aistudio.bravova.ui.easter.Easter
import com.aistudio.bravova.ui.easter.EasterEffects
import com.aistudio.bravova.adapters.AuthService
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.Connectivity
import com.aistudio.bravova.adapters.AppCheckProviders
import com.aistudio.bravova.adapters.BraviaServerAssistant
import com.aistudio.bravova.adapters.ProductPhotos
import com.aistudio.bravova.adapters.GitHubContentReader
import com.aistudio.bravova.adapters.Haptics
import com.aistudio.bravova.adapters.Notifier
import com.aistudio.bravova.adapters.PreferencesStore
import com.aistudio.bravova.adapters.RemoteContentCache
import com.aistudio.bravova.app.AppState
import com.aistudio.bravova.domain.Ports
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck

/** Arma los adaptadores una sola vez (sobreviven a girar o recrear la pantalla). */
class BravoVaApplication : Application() {
    lateinit var app: AppState
        private set
    lateinit var contentCache: RemoteContentCache
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        val prefs = PreferencesStore(this)
        Ports.persistence = prefs
        Ports.remoteContent = GitHubContentReader()
        // App Check antes de cualquier consulta: Play Integrity (publicada) o depuración (pruebas)
        if (FirebaseApp.getApps(this).isNotEmpty()) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(AppCheckProviders.factory())
        }
        val assistant = BraviaServerAssistant(BuildConfig.BRAVIA_SERVER)
        Ports.assistant = assistant
        contentCache = RemoteContentCache(this)
        // El catálogo (750 productos) se lee de assets/; lo último publicado ya descargado va encima
        Catalog.install { name -> runCatching { assets.open(name).bufferedReader().use { it.readText() } }.getOrNull() }
        contentCache.load()?.let { Catalog.shared.apply(it) }
        ProductPhotos.install(this)
        assistant.warmUp()
        lateinit var state: AppState
        val haptics = Haptics(this) { state.hapticsOn }
        state = AppState(prefs, Connectivity(this), haptics, AuthService(this))
        app = state
        Easter.celebrate = haptics::play
        // "Quitar animaciones" del sistema: los huevos solo muestran la frase y suenan
        EasterEffects.reduceMotion = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        Notifier.createChannels(this)
    }

    companion object {
        lateinit var instance: BravoVaApplication
            private set
    }
}
