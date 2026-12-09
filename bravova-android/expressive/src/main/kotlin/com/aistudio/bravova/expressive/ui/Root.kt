package com.aistudio.bravova.expressive.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Loyalty
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Loyalty
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.Notifier
import com.aistudio.bravova.app.AppState
import com.aistudio.bravova.app.AppTab
import com.aistudio.bravova.app.BravIaModel
import com.aistudio.bravova.app.Router
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull

/** Cada pestaña con sus íconos (lleno al estar elegida) y su texto: la guía pide no quitar etiquetas */
private data class TabSpec(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs: Map<AppTab, TabSpec> = mapOf(
    AppTab.HOME to TabSpec("Inicio", Icons.Outlined.Home, Icons.Rounded.Home),
    AppTab.CATALOG to TabSpec("Catálogo", Icons.Outlined.GridView, Icons.Rounded.GridView),
    AppTab.BRAVIA to TabSpec("Bravo IA", Icons.Outlined.AutoAwesome, Icons.Rounded.AutoAwesome),
    AppTab.BRAVISIMA to TabSpec("Bravísima", Icons.Outlined.Loyalty, Icons.Rounded.Loyalty),
    AppTab.ACCOUNT to TabSpec("Cuenta", Icons.Outlined.AccountCircle, Icons.Rounded.AccountCircle),
)

/** Lo que muestra cada pestaña (un mapa, sin cadena de if) */
private val screens: Map<AppTab, @Composable (BravIaModel) -> Unit> = mapOf(
    AppTab.HOME to { _ -> HomeScreen() },
    AppTab.CATALOG to { _ -> CatalogScreen() },
    AppTab.BRAVIA to { model -> BravIaScreen(model) },
    AppTab.BRAVISIMA to { _ -> BravisimaScreen() },
    AppTab.ACCOUNT to { _ -> AccountScreen() },
)

@Composable
@OptIn(FlowPreview::class)
fun ExpressiveRoot(app: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bravia = remember { BravIaModel(scope) }
    val holder = rememberSaveableStateHolder()
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos { }; ready = true }

    // Pedidos hechos sin conexión: se confirman solos al volver internet
    LaunchedEffect(Unit) {
        snapshotFlow { app.connectivity.isOnline }.filterNotNull().collect { online ->
            if (!online) return@collect
            val confirmed = app.orders.confirmWaiting()
            if (confirmed.isEmpty()) return@collect
            app.haptics.play(HapticEvent.ORDER_PLACED)
            confirmed.forEach { Notifier.schedule(context, it, app.orderNotices) }
        }
    }
    // Pedidos en la nube (solo con sesión, que esta app todavía no ofrece)
    LaunchedEffect(Unit) {
        snapshotFlow { Triple(app.auth.user?.uid, app.connectivity.isOnline, app.orders.revision) }
            .debounce(1_500)
            .collect { (uid, online, _) -> if (uid != null && online == true) app.orderSync.sync(uid) }
    }
    // Enlaces bravova:// y argumentos de captura
    LaunchedEffect(Unit) {
        snapshotFlow { Router.pending }.filterNotNull().collect { action ->
            app.perform(action)
            Router.pending = null
        }
    }

    Scaffold(
        bottomBar = {
            ShortNavigationBar {
                AppTab.entries.forEach { tab ->
                    val spec = tabs.getValue(tab)
                    val selected = app.tab == tab
                    ShortNavigationBarItem(
                        selected = selected,
                        onClick = { app.tab = tab },
                        icon = { Icon(if (selected) spec.selectedIcon else spec.icon, null) },
                        label = { Text(spec.label) },
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        val enter = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val exit = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        Box(Modifier.padding(bottom = padding.calculateBottomPadding())) {
            AnimatedContent(
                app.tab,
                transitionSpec = { fadeIn(enter) togetherWith fadeOut(exit) },
                label = "pestaña",
            ) { tab ->
                // Primer cuadro liviano (solo la barra y el indicador); la pantalla entra en el siguiente
                if (ready) holder.SaveableStateProvider(tab.raw) { screens.getValue(tab)(bravia) } else StartupIndicator()
            }
        }
    }

    Sheets(app)
}

@Composable
private fun StartupIndicator() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
}

/** Hojas que se abren encima de cualquier pestaña */
@Composable
private fun Sheets(app: AppState) {
    app.selectedProduct?.let { product ->
        ModalBottomSheet(onDismissRequest = { app.open(null) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            ProductSheet(product)
        }
    }
    if (app.showCart) {
        ModalBottomSheet(onDismissRequest = { app.showCart = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            CartSheet(onClose = { app.showCart = false })
        }
    }
    app.trackingOrder?.let { order ->
        ModalBottomSheet(onDismissRequest = { app.trackingOrder = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            TrackingSheet(order)
        }
    }
    app.incomingCart?.let { shared -> IncomingCartDialog(shared) }
    if (app.showWelcome) WelcomeDialog()
}
