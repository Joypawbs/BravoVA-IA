package com.aistudio.bravova.expressive

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.aistudio.bravova.app.AppTab
import com.aistudio.bravova.app.RemoteUpdates
import com.aistudio.bravova.app.RouteAction
import com.aistudio.bravova.app.Router
import com.aistudio.bravova.expressive.ui.ExpressiveRoot
import com.aistudio.bravova.expressive.ui.ExpressiveTheme
import com.aistudio.bravova.expressive.ui.LocalApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val application = application as ExpressiveApplication
        val app = application.app
        if (savedInstanceState == null) handle(intent)

        setContent {
            val scope = rememberCoroutineScope()
            // Lo publicado desde BravDev (precios, aviso): se pinta primero y luego se actualiza
            LaunchedEffect(Unit) { RemoteUpdates.refresh(app, application.contentCache, scope, waitingAtMostMs = 1_000) }
            CompositionLocalProvider(LocalApp provides app) {
                ExpressiveTheme { ExpressiveRoot(app) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Enlaces bravova:// y, para las capturas: adb shell am start … --es tab catalog --es abrir carrito */
    private fun handle(intent: Intent?) {
        intent ?: return
        val app = (application as ExpressiveApplication).app
        AppTab.named(intent.getStringExtra("tab"))?.let { app.tab = it }
        intent.getStringExtra("sku")?.let { Router.pending = RouteAction.ProductLink(it) }
        if (intent.getStringExtra("abrir") == "carrito") app.showCart = true
        intent.getStringExtra("bravia")?.let { Router.pending = RouteAction.Bravia(it) }
        intent.data?.let(RouteAction::from)?.let { Router.pending = it }
        Log.i("BravoVaExpressive", "CAPTURA tab=${intent.getStringExtra("tab")}")
    }
}
