package com.aistudio.bravova.app

import android.app.Application
import com.aistudio.bravova.adapters.AuthService
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.Connectivity
import com.aistudio.bravova.adapters.GeminiAssistant
import com.aistudio.bravova.adapters.GeminiClient
import com.aistudio.bravova.adapters.GitHubContentReader
import com.aistudio.bravova.adapters.Haptics
import com.aistudio.bravova.adapters.Notifier
import com.aistudio.bravova.adapters.PreferencesStore
import com.aistudio.bravova.adapters.ProductPhotos
import com.aistudio.bravova.adapters.RemoteContentCache
import com.aistudio.bravova.domain.Ports

/** Lo que una app de BravoVa necesita después de arrancar */
class Started(val app: AppState, val contentCache: RemoteContentCache, val haptics: Haptics)

/**
 * Arranque compartido por BravoVa y BravoVa Expressive: conecta los puertos del dominio con sus
 * adaptadores (raíz de composición de la arquitectura hexagonal). Cada app solo pone su clave de
 * Gemini y su cliente de inicio de sesión ("" si esa app no está registrada en Firebase).
 */
object Bootstrap {
    fun start(application: Application, geminiKey: String, webClientId: String): Started {
        val prefs = PreferencesStore(application)
        Ports.persistence = prefs
        Ports.remoteContent = GitHubContentReader()
        Ports.assistant = GeminiAssistant(geminiKey)
        val contentCache = RemoteContentCache(application)
        // El catálogo (750 productos) se lee de assets/; lo último publicado ya descargado va encima
        Catalog.install { name -> runCatching { application.assets.open(name).bufferedReader().use { it.readText() } }.getOrNull() }
        contentCache.load()?.let { Catalog.shared.apply(it) }
        ProductPhotos.install(application)
        GeminiClient.warmUp(geminiKey)
        lateinit var state: AppState
        val haptics = Haptics(application) { state.hapticsOn }
        state = AppState(prefs, Connectivity(application), haptics, AuthService(application, webClientId))
        Notifier.createChannels(application)
        return Started(state, contentCache, haptics)
    }
}
