package com.aistudio.bravova

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.aistudio.bravova.app.AppTab
import com.aistudio.bravova.app.RemoteUpdates
import com.aistudio.bravova.app.RouteAction
import com.aistudio.bravova.app.Router
import com.aistudio.bravova.ui.Captures
import com.aistudio.bravova.ui.LocalApp
import com.aistudio.bravova.ui.RootView
import com.aistudio.bravova.ui.StartupSkeleton
import com.aistudio.bravova.ui.kit.BravoTheme
import com.aistudio.bravova.ui.kit.IphoneProportions
import com.aistudio.bravova.ui.kit.LocalHaptic
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.accent
import kotlinx.coroutines.yield

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val application = application as BravoVaApplication
        val app = application.app
        readCaptureArguments(intent)?.let { app.tab = it }
        if (savedInstanceState == null) handle(intent)

        setContent {
            var ready by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            LaunchedEffect(Unit) {
                // Primero se pinta el esqueleto; luego lo publicado desde BravDev: hasta 1 s de
                // espera; si tarda, entra en el próximo arranque
                yield()
                RemoteUpdates.refresh(app, application.contentCache, scope, waitingAtMostMs = 1_000)
                ready = true
            }
            // Todo en la misma proporción que en el iPhone, y la vibración de los controles por el adaptador
            IphoneProportions {
                BravoTheme(accent = app.store.accent, appearance = app.appearance) {
                    CompositionLocalProvider(LocalApp provides app, LocalHaptic provides app.haptics::play) {
                        Box(Modifier.fillMaxSize().background(LocalPalette.current.background)) {
                            Crossfade(ready, label = "arranque") { done -> if (done) RootView(app) else StartupSkeleton() }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readCaptureArguments(intent)?.let { (application as BravoVaApplication).app.tab = it }
        handle(intent)
    }

    /** Enlaces bravova://, el enlace web del carrito compartido y los atajos del ícono */
    private fun handle(intent: Intent?) {
        intent ?: return
        val action = intent.data?.let(RouteAction::from) ?: RouteAction.shortcut(intent.getStringExtra("atajo"))
        if (action != null) Router.pending = action
    }

    /** Capturas del CI: adb shell am start -n … --es tab catalog --es abrir carrito --es sku BRV-020 */
    private fun readCaptureArguments(intent: Intent?): AppTab? {
        intent ?: return null
        Captures.tab = intent.getStringExtra("tab")
        Captures.open = intent.getStringExtra("abrir")
        Captures.sku = intent.getStringExtra("sku")
        Captures.egg = intent.getStringExtra("huevo")
        Captures.bravia = intent.getStringExtra("bravia")
        if (Captures.tab != null) Log.i("BravoVa", "CAPTURA tab=${Captures.tab} abrir=${Captures.open}")
        return AppTab.named(Captures.tab)
    }
}
