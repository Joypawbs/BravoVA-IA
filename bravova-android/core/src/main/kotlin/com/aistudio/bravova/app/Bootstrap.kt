package com.aistudio.bravova.app

import android.app.Application
import com.aistudio.bravova.adapters.AuthService
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.Connectivity
import com.aistudio.bravova.adapters.BraviaServerAssistant
import com.aistudio.bravova.adapters.GitHubContentReader
import com.aistudio.bravova.adapters.Haptics
import com.aistudio.bravova.adapters.Notifier
import com.aistudio.bravova.adapters.PreferencesStore
import com.aistudio.bravova.adapters.ProductPhotos
import com.aistudio.bravova.adapters.RemoteContentCache
import com.aistudio.bravova.domain.Ports
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.FirebaseAppCheck

/** Lo que una app de BravoVa necesita después de arrancar */
class Started(val app: AppState, val contentCache: RemoteContentCache, val haptics: Haptics)

/**
 * Arranque compartido por BravoVa y BravoVa Expressive: conecta los puertos del dominio con sus
 * adaptadores (raíz de composición de la arquitectura hexagonal). Cada app pone la dirección del
 * servidor de Bravo IA, su cliente de inicio de sesión ("" si esa app no está registrada en
 * Firebase) y su proveedor de App Check (depende de si es versión de prueba o publicada).
 */
object Bootstrap {
    fun start(application: Application, braviaServer: String, webClientId: String, appCheck: AppCheckProviderFactory? = null): Started {
        // App Check antes de cualquier consulta (solo si la app trae google-services.json)
        if (appCheck != null && FirebaseApp.getApps(application).isNotEmpty()) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(appCheck)
        }
        val prefs = PreferencesStore(application)
        Ports.persistence = prefs
        Ports.remoteContent = GitHubContentReader()
        val assistant = BraviaServerAssistant(braviaServer)
        Ports.assistant = assistant
        val contentCache = RemoteContentCache(application)
        // El catálogo (750 productos) se lee de assets/; lo último publicado ya descargado va encima
        Catalog.install { name -> runCatching { application.assets.open(name).bufferedReader().use { it.readText() } }.getOrNull() }
        contentCache.load()?.let { Catalog.shared.apply(it) }
        ProductPhotos.install(application)
        assistant.warmUp()
        lateinit var state: AppState
        val haptics = Haptics(application) { state.hapticsOn }
        state = AppState(prefs, Connectivity(application), haptics, AuthService(application, webClientId))
        Notifier.createChannels(application)
        return Started(state, contentCache, haptics)
    }
}
