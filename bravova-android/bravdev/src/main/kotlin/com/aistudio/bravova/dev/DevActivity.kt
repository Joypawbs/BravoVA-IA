package com.aistudio.bravova.dev

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.aistudio.bravova.dev.adapters.CatalogReader
import com.aistudio.bravova.dev.adapters.GitHubClient
import com.aistudio.bravova.dev.adapters.PrefsDraftDisk
import com.aistudio.bravova.dev.adapters.TokenVault
import com.aistudio.bravova.dev.app.AppLock
import com.aistudio.bravova.dev.app.DevStore
import com.aistudio.bravova.dev.domain.DevCatalog
import com.aistudio.bravova.dev.ui.DevRoot
import com.aistudio.bravova.dev.ui.DevTab
import com.aistudio.bravova.dev.ui.DevTheme
import com.aistudio.bravova.dev.ui.LaunchArguments

/**
 * BravDev: la app para administrar BravoVa desde el teléfono. Cambia precios, nombres, etiquetas,
 * venta por libra, el envío y el aviso de Inicio, y los publica en la nube; BravoVa los aplica
 * sin reinstalar. FragmentActivity porque el candado usa BiometricPrompt.
 */
class DevActivity : FragmentActivity() {
    private lateinit var lock: AppLock

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // En el selector de apps se ve una tapa lisa, no los precios ni el token
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)

        val arguments = readCaptureArguments(intent)
        lock = AppLock(enforced = !BuildConfig.SIN_CANDADO && !captureWithoutLock(intent))
        val store = DevStore(DevCatalog(CatalogReader.read(this)), GitHubClient(), TokenVault(this), PrefsDraftDisk(this))

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) = lock.unlockIfPending(this@DevActivity)
            override fun onStop(owner: LifecycleOwner) = lock.lock()
        })

        setContent {
            DevTheme {
                DevRoot(store, lock, arguments) { lock.unlock(this) }
            }
        }
    }

    /** Capturas del CI: adb shell am start -n … --es tab publicar --es sku BRV-001 */
    private fun readCaptureArguments(intent: Intent?): LaunchArguments =
        LaunchArguments(DevTab.named(intent?.getStringExtra("tab")), intent?.getStringExtra("sku"))

    /**
     * Las capturas del CI corren sin candado (como el simulador en iOS), salvo con --ez bloqueo
     * true para ver la pantalla del candado. Solo en la versión de prueba: la publicada no tiene
     * este atajo, así ninguna otra app puede abrir BravDev sin candado.
     */
    private fun captureWithoutLock(intent: Intent?): Boolean =
        BuildConfig.DEBUG && intent?.getStringExtra("tab") != null && intent.getBooleanExtra("bloqueo", false).not()
}
