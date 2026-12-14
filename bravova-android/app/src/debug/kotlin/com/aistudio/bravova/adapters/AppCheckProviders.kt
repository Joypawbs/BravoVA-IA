package com.aistudio.bravova.adapters

import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Versión de prueba (emulador, CI): proveedor de depuración. Su token se registra en la consola de
 * Firebase (App Check → Apps → Administrar tokens de depuración); el CI lo pasa con APPCHECK_DEBUG_TOKEN.
 */
object AppCheckProviders {
    fun factory(): AppCheckProviderFactory = DebugAppCheckProviderFactory.getInstance()
}
