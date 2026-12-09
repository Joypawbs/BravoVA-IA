package com.aistudio.bravova.ui

import com.aistudio.bravova.app.BravIaModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.ui.easter.Easter
import com.aistudio.bravova.adapters.Notifier
import com.aistudio.bravova.app.AppState
import com.aistudio.bravova.app.AppTab
import com.aistudio.bravova.app.Router
import com.aistudio.bravova.domain.Restock
import com.aistudio.bravova.ui.easter.EasterOverlay
import com.aistudio.bravova.ui.kit.FullScreenCover
import com.aistudio.bravova.ui.kit.LocalBottomChrome
import com.aistudio.bravova.ui.kit.LocalHaze
import com.aistudio.bravova.ui.kit.NavStack
import com.aistudio.bravova.ui.kit.Navigator
import com.aistudio.bravova.ui.kit.Sheet
import com.aistudio.bravova.ui.kit.SkeletonBlock
import com.aistudio.bravova.ui.kit.Space
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.flow.filterNotNull
import java.time.ZoneId

/** El estado de la app, a mano en cualquier pantalla */
val LocalApp = staticCompositionLocalOf<AppState> { error("Sin AppState") }

/**
 * Las 5 pestañas con su barra flotante desenfocada, y lo que se abre encima: ficha de producto,
 * carrito, carrito compartido, seguimiento, escáner y bienvenida.
 */
@Composable
@OptIn(FlowPreview::class)
fun RootView(app: AppState) {
    val context = LocalContext.current
    val haze = rememberHazeState()
    val holder = rememberSaveableStateHolder()
    val navigators = remember { AppTab.entries.associateWith { Navigator() } }
    val bravia = rememberBravIaModel()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val chrome = TAB_BAR_HEIGHT + navBottom + Space.s

    // Volvió internet (o se abre la app con conexión): se confirman solos los pedidos hechos sin
    // conexión, con sus avisos y la vibración de pedido confirmado
    LaunchedEffect(Unit) {
        snapshotFlow { app.connectivity.isOnline }.filterNotNull().collect { online ->
            if (!online) return@collect
            val confirmed = app.orders.confirmWaiting()
            if (confirmed.isEmpty()) return@collect
            app.haptics.play(HapticEvent.ORDER_PLACED)
            confirmed.forEach { Notifier.schedule(context, it, app.orderNotices) }
        }
    }
    // Pedidos en la nube de la cuenta: al abrir, al iniciar sesión, al volver internet y tras cada
    // cambio (con una pausa corta, para juntar varios cambios seguidos en un solo envío)
    LaunchedEffect(Unit) {
        snapshotFlow { Triple(app.auth.user?.uid, app.connectivity.isOnline, app.orders.revision) }
            .debounce(SYNC_PAUSE_MS)
            .collect { (uid, online, _) -> if (uid != null && online == true) app.orderSync.sync(uid) }
    }
    // "Se te está acabando": al abrir y con cada cambio de pedidos, de "Ahora no" o del ajuste, se
    // deja programado el próximo aviso con el historial al día
    LaunchedEffect(Unit) {
        snapshotFlow { Triple(app.orders.orders.toList(), app.restockSnoozes.toMap(), app.restockNotices) }
            .debounce(SYNC_PAUSE_MS)
            .collect { (_, snoozed, on) ->
                val reminder = Restock.nextReminder(app.restockForecasts, System.currentTimeMillis(), ZoneId.systemDefault(), snoozed)
                Notifier.scheduleRestock(context, reminder, on)
            }
    }
    // Enlaces, atajos y avisos que llegan con la app abierta o al abrirla
    LaunchedEffect(Unit) {
        snapshotFlow { Router.pending }.filterNotNull().collect { action ->
            app.perform(action)
            Router.pending = null
        }
    }

    // Capturas del CI: abre la hoja pedida con un producto real del catálogo
    LaunchedEffect(Unit) {
        val product = Captures.sku?.let { Catalog.shared.product(it) } ?: Catalog.shared.products(app.store).firstOrNull()
        val actions: Map<String, () -> Unit> = mapOf(
            "producto" to { app.open(product) },
            "carrito" to { product?.let { app.cart.add(it.sku, 2.0) }; app.showCart = true },
            // Abre el carrito como está, sin agregar nada (capturas en un teléfono de verdad)
            "ver-carrito" to { app.showCart = true },
        )
        Captures.open?.let { actions[it]?.invoke() }
        Captures.egg?.let { Easter.check(it) }
    }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBottomChrome provides chrome, LocalBravIa provides bravia) {
            Box(Modifier.fillMaxSize().hazeSource(haze)) {
                Crossfade(app.tab, label = "tabs") { tab ->
                    holder.SaveableStateProvider(tab.raw) {
                        NavStack(navigators.getValue(tab)) { TabContent(tab) }
                    }
                }
            }
        }
        TabBar(
            selected = app.tab, haze = haze,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + Space.s),
        ) { tab ->
            // Tocar la pestaña en la que ya estás vuelve a su primera pantalla
            if (tab == app.tab) navigators.getValue(tab).popToRoot() else app.tab = tab
        }

        app.selectedProduct?.let { product ->
            Sheet(onDismiss = { app.open(null) }) { ProductDetailScreen(product) }
        }
        if (app.showCart) Sheet(onDismiss = { app.showCart = false }) { CartScreen() }
        app.incomingCart?.let { shared ->
            Sheet(onDismiss = { app.incomingCart = null }) { IncomingCartScreen(shared) }
        }
        app.trackingOrder?.let { order ->
            Sheet(onDismiss = { app.trackingOrder = null }) { TrackingScreen(order) }
        }
        FullScreenCover(app.showScanner, onDismiss = { app.showScanner = false }) { ScannerScreen() }
        FullScreenCover(app.showWelcome && Captures.tab == null, onDismiss = { app.finishWelcome() }) {
            WelcomeScreen { app.finishWelcome() }
        }
        EasterOverlay()
    }
}

@Composable
private fun TabContent(tab: AppTab) {
    when (tab) {
        AppTab.HOME -> HomeScreen()
        AppTab.CATALOG -> CatalogScreen()
        AppTab.BRAVIA -> BravIaScreen()
        AppTab.BRAVISIMA -> BravisimaScreen()
        AppTab.ACCOUNT -> AccountScreen()
    }
}

/** Pantalla de carga al abrir: bloques grises quietos con la forma de Inicio (sin brillo) */
@Composable
fun StartupSkeleton() {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(Space.l).semantics { contentDescription = "Cargando" },
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SkeletonBlock(Modifier.size(64.dp, 26.dp), 6.dp)
            Spacer(Modifier.weight(1f))
            SkeletonBlock(Modifier.size(30.dp), 15.dp)
        }
        SkeletonBlock(Modifier.fillMaxWidth().height(44.dp), 18.dp)
        SkeletonBlock(Modifier.fillMaxWidth().height(60.dp), 18.dp)
        repeat(2) {
            SkeletonBlock(Modifier.size(160.dp, 20.dp), 6.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(3) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonBlock(Modifier.fillMaxWidth().height(120.dp), 14.dp)
                        SkeletonBlock(Modifier.fillMaxWidth().height(12.dp), 4.dp)
                        SkeletonBlock(Modifier.size(60.dp, 12.dp), 4.dp)
                    }
                }
            }
        }
    }
}

/** Argumentos de las capturas del CI (adb shell am start ... --es tab catalog --es abrir carrito) */
object Captures {
    var tab: String? = null
    var open: String? = null
    var sku: String? = null
    var egg: String? = null
    /** Pregunta para Bravo IA al abrir (prueba del CI) */
    var bravia: String? = null
}

/** Pausa antes de sincronizar los pedidos, para juntar varios cambios seguidos */
private const val SYNC_PAUSE_MS = 1_500L
