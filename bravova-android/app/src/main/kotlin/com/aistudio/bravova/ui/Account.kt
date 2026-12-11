package com.aistudio.bravova.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocalMall
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.SignalWifiOff
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.DataSaverOn
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import com.aistudio.bravova.ui.kit.GlassMenu
import com.aistudio.bravova.ui.kit.GlassMenuItem
import com.aistudio.bravova.ui.kit.GlassMenuDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.BuildConfig
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.Notifier
import com.aistudio.bravova.domain.FulfillmentMode
import com.aistudio.bravova.domain.Order
import com.aistudio.bravova.domain.OrderProgress
import com.aistudio.bravova.domain.Ports
import com.aistudio.bravova.domain.ShoppingList
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.ui.kit.EmptyState
import com.aistudio.bravova.domain.Dates
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LargeTitle
import com.aistudio.bravova.ui.kit.LocalNavigator
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Money
import com.aistudio.bravova.ui.kit.PickerRow
import com.aistudio.bravova.ui.kit.ProminentButton
import com.aistudio.bravova.ui.kit.RowDivider
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.Segmented
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.TextAction
import com.aistudio.bravova.ui.kit.ToggleRow
import com.aistudio.bravova.ui.kit.ToolbarIcon
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.ValueRow
import com.aistudio.bravova.ui.kit.plus
import com.aistudio.bravova.ui.kit.pressable
import com.aistudio.bravova.ui.kit.surface

private const val ICON_INSET = 52

/** Cuenta: pedidos, listas, tienda y datos de la app. Sin perfiles de ejemplo. */
@Composable
fun AccountScreen() {
    val app = LocalApp.current
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val list = rememberLazyListState()
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }

    Screen(
        "Cuenta", showTitle = scrolled, background = LocalPalette.current.groupedBackground,
        leading = { StoreMenuButton() }, actions = { CartToolbarButton() },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = padding.plus(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
            item("titulo") { LargeTitle("Cuenta") }
            item("sesion") {
                AccountSessionSection()
            }
            item("compras") {
                GroupSection(header = "Compras") {
                    val rows: List<Triple<String, androidx.compose.ui.graphics.vector.ImageVector, Pair<String?, () -> Unit>>> = listOf(
                        Triple("Mis pedidos", Icons.Outlined.LocalMall, "${app.orders.orders.size}" to { navigator?.push { OrdersScreen() } }),
                        Triple("Mis listas", Icons.AutoMirrored.Outlined.ListAlt, "${app.lists.lists.size}" to { navigator?.push { ListsScreen() } }),
                        Triple("Mis direcciones", Icons.Outlined.Place, "${app.addresses.all.size}" to { navigator?.push { AddressesScreen() } }),
                        Triple("Avisos", Icons.Outlined.NotificationsNone, null to { navigator?.push { NoticesScreen() } }),
                        Triple("Favoritos", Icons.Outlined.FavoriteBorder, "${app.favorites.skus.size}" to { navigator?.push { FavoritesScreen() } }),
                    )
                    rows.forEachIndexed { i, (title, icon, action) ->
                        if (i > 0) RowDivider(inset = ICON_INSET.dp)
                        GroupRow(title, icon = icon, value = action.first, chevron = true, onClick = action.second)
                    }
                    RowDivider(inset = ICON_INSET.dp)
                    GroupRow("Carrito", icon = Icons.Outlined.ShoppingCart, value = "${app.cart.itemCount(app.store)}", iconTint = LocalPalette.current.label, valueColor = LocalPalette.current.label, onClick = { app.showCart = true })
                    RowDivider(inset = ICON_INSET.dp)
                    GroupRow("Bravísima", icon = Icons.Outlined.CreditCard, value = "${app.bravisimaPoints.balance} pts", iconTint = LocalPalette.current.label, valueColor = LocalPalette.current.label, onClick = { app.tab = com.aistudio.bravova.app.AppTab.BRAVISIMA })
                }
            }
            item("tienda") {
                GroupSection(header = "Tienda") {
                    PickerRow("Tienda", app.store, StoreMode.entries.map { it to it.title }, icon = Icons.Outlined.Storefront) { app.switchStore(it) }
                }
            }
            item("ayuda") {
                GroupSection(header = "Ayuda") {
                    GroupRow("Ajustes", icon = Icons.Outlined.Settings, chevron = true, onClick = { navigator?.push { SettingsScreen() } })
                    RowDivider(inset = ICON_INSET.dp)
                    GroupRow("Ayuda y comprobantes", icon = Icons.AutoMirrored.Outlined.HelpOutline, chevron = true, onClick = { navigator?.push { HelpScreen() } })
                    RowDivider(inset = ICON_INSET.dp)
                    GroupRow("superbravo.com.do", icon = Icons.Outlined.Language, titleColor = accent, onClick = { openWeb(context, "https://superbravo.com.do") })
                    RowDivider(inset = ICON_INSET.dp)
                    GroupRow("Reglas del Bravísimo Club", icon = Icons.AutoMirrored.Outlined.Article, titleColor = accent, onClick = { openWeb(context, "https://superbravo.com.do/bravisimo-club") })
                }
            }
            item("version") {
                GroupSection {
                    ValueRow("Versión", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    RowDivider()
                    ValueRow("Bravo IA", if (Ports.assistant.isAvailable) "Conectada" else "Sin conexión")
                }
            }
        }
    }
}

internal fun openWeb(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Historial: deslizar a la izquierda borra el pedido (y sus avisos) */
@Composable
fun OrdersScreen() {
    val app = LocalApp.current
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val palette = LocalPalette.current
    Screen("Mis pedidos", background = palette.groupedBackground) { padding ->
        if (app.orders.orders.isEmpty()) {
            EmptyState(Icons.Outlined.LocalMall, "Sin pedidos todavía", "Cuando confirmes un carrito, tu pedido aparece aquí.", Modifier.padding(padding))
            return@Screen
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l)) {
            item {
                GroupSection {
                    app.orders.orders.toList().forEachIndexed { i, order ->
                        if (i > 0) RowDivider()
                        SwipeToRemove(order.id, onRemove = { app.orders.remove(order); Notifier.cancel(context, order) }) {
                            OrderSummaryRow(order) { navigator?.push { OrderDetailScreen(order) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderSummaryRow(order: Order, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().pressable(label = "Ver el pedido ${order.id}", onClick = onClick).padding(horizontal = Space.l, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(order.id, style = Type.headline, color = palette.label, modifier = Modifier.weight(1f))
            Text(Money.rd(order.total), style = Type.headline, color = palette.label)
        }
        Text("${StoreMode.named(order.store).profile.shortName} · ${Dates.full(order.date)} · ${order.itemCount} artículos", style = Type.subheadline, color = palette.secondaryLabel)
        if (order.isWaitingForConnection) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Outlined.SignalWifiOff, null, tint = Color(0xFFFF9500), modifier = Modifier.size(14.dp))
            Text("Esperando conexión", style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = Color(0xFFFF9500))
        }
    }
}

@Composable
fun OrderDetailScreen(order: Order) {
    val app = LocalApp.current
    val navigator = LocalNavigator.current
    val palette = LocalPalette.current
    // El pedido como está ahora en el historial (con lo añadido después)
    val live = app.orders.order(order.id) ?: order
    val accepts = OrderProgress(live).acceptsAdditions

    Screen(order.id, background = palette.groupedBackground) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
            item("datos") {
                GroupSection {
                    val x = live.extras
                    val rows = listOfNotNull(
                        "Fecha" to Dates.full(live.date),
                        "Entrega" to live.mode.title,
                        (if (live.mode == FulfillmentMode.PICKUP) "Sucursal" else "Dirección") to (if (live.mode == FulfillmentMode.PICKUP) live.branch else live.address),
                        "Pago" to live.payment.title,
                        x?.let { "Horario" to it.slot },
                        x?.reference?.takeIf { it.isNotBlank() }?.let { "Referencia" to it },
                        x?.let { "Comprobante" to if (it.ncf == "B01") "Crédito fiscal · ${it.rnc}" else "Consumidor final" },
                        x?.recipient?.takeIf { it.isNotBlank() }?.let { "Recibe" to "$it · ${x.recipientPhone}" },
                        x?.let { "Si algo se agota" to SubstitutionPref.named(it.substitution).title },
                    )
                    rows.forEachIndexed { i, (k, v) ->
                        if (i > 0) RowDivider()
                        ValueRow(k, v)
                    }
                }
            }
            item("seguimiento") {
                GroupSection(footer = if (accepts) "Mientras se prepara puedes sumar productos a este pedido." else null) {
                    GroupRow("Seguimiento del pedido", icon = Icons.Outlined.Map, chevron = true, onClick = { navigator?.push { TrackingScreen(live) } })
                    if (accepts) {
                        RowDivider(inset = ICON_INSET.dp)
                        GroupRow("Se me olvidó algo", icon = Icons.Outlined.AddShoppingCart, titleColor = accent, onClick = { navigator?.push { AddToOrderScreen(live) } })
                    }
                }
            }
            live.pin?.let { pin -> item("codigo") { DeliveryCodeSection(pin) } }
            item("calificar") {
                GroupSection(header = "Califica tu ${if (live.mode == FulfillmentMode.PICKUP) "recogida" else "entrega"}") {
                    val current = live.rating ?: 0
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.Center) {
                        (1..5).forEach { star ->
                            Icon(
                                if (star <= current) Icons.Rounded.Star else Icons.Rounded.StarOutline, null,
                                tint = if (star <= current) Color(0xFFFFCC00) else palette.secondaryLabel,
                                modifier = Modifier.padding(horizontal = 5.dp).size(30.dp)
                                    .pressable(label = "$star de 5 estrellas") { app.orders.rate(live, star); app.haptics.play(HapticEvent.SELECTION) },
                            )
                        }
                    }
                }
            }
            item("productos") {
                GroupSection(header = "Productos", footer = if (live.hasWeighed) "Lo que se vende por libra se pesa al preparar: el total puede variar un poco." else null) {
                    live.lines.forEachIndexed { i, line ->
                        if (i > 0) RowDivider()
                        GroupRow(
                            line.title,
                            subtitle = listOfNotNull(line.note, "Añadido después".takeIf { line.addedLater == true }).joinToString(" · ").ifBlank { null },
                            value = Money.rd(line.total),
                        )
                    }
                    if (live.deliveryFee > 0) { RowDivider(); ValueRow("Envío", Money.rd(live.deliveryFee)) }
                    live.extras?.tip?.takeIf { it > 0 }?.let { RowDivider(); ValueRow("Propina", Money.rd(it)) }
                    if (live.pointsDiscount > 0) { RowDivider(); ValueRow("Puntos Bravísima", "−" + Money.rd(live.pointsDiscount)) }
                    RowDivider()
                    ValueRow("Total", (if (live.hasWeighed) "≈ " else "") + Money.rd(live.total), bold = true)
                }
            }
            item("repetir") {
                GroupSection(footer = "Se usan los precios actuales del catálogo.") {
                    GroupRow("Volver a pedir", icon = Icons.Outlined.Refresh, titleColor = accent, onClick = { app.reorder(order); app.showCart = true })
                }
            }
        }
    }
}

/** Nombre de lista nueva o renombrada (diálogo de Compose, no del navegador) */
@Composable
private fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val palette = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.cell,
        title = { Text(title, style = Type.headline, color = palette.label) },
        text = {
            BasicTextField(
                name, { name = it }, singleLine = true, textStyle = Type.body.copy(color = palette.label),
                modifier = Modifier.fillMaxWidth().surface(10.dp, palette.fill).padding(12.dp),
                decorationBox = { inner -> if (name.isEmpty()) Text("Nombre", style = Type.body, color = palette.tertiaryLabel); inner() },
            )
        },
        confirmButton = { TextAction(confirm, bold = true) { onConfirm(name); onDismiss() } },
        dismissButton = { TextAction("Cancelar") { onDismiss() } },
    )
}

@Composable
fun ListsScreen() {
    val app = LocalApp.current
    val navigator = LocalNavigator.current
    var naming by remember { mutableStateOf<Boolean?>(null) } // null = cerrado; true = desde el carrito
    var menu by remember { mutableStateOf(false) }

    Screen(
        "Mis listas", background = LocalPalette.current.groupedBackground,
        actions = {
            androidx.compose.foundation.layout.Box {
                ToolbarIcon(Icons.Rounded.Add, "Nueva lista") { menu = true }
                GlassMenu(menu, { menu = false }, alignEnd = true) {
                    GlassMenuItem("Lista vacía", { naming = false }, icon = Icons.Rounded.Add)
                    GlassMenuItem("Desde el carrito", { naming = true }, icon = Icons.Outlined.ShoppingCart, enabled = app.cart.itemCount(app.store) > 0)
                }
            }
        },
    ) { padding ->
        if (app.lists.lists.isEmpty()) {
            EmptyState(Icons.AutoMirrored.Outlined.ListAlt, "Sin listas", "Guarda lo que compras siempre y pásalo al carrito con un toque.", Modifier.padding(padding)) {
                ProminentButton("Crear lista", large = false) { naming = false }
            }
        } else LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l)) {
            item {
                GroupSection {
                    app.lists.lists.toList().forEachIndexed { i, list ->
                        if (i > 0) RowDivider()
                        SwipeToRemove(list.id, onRemove = { app.lists.delete(list.id) }) {
                            GroupRow(list.name, subtitle = "${list.items.size} productos", value = Money.rd(list.total), chevron = true,
                                onClick = { navigator?.push { ListDetailScreen(list.id) } })
                        }
                    }
                }
            }
        }
    }
    naming?.let { fromCart ->
        NameDialog("Nueva lista", "", "Crear", onDismiss = { naming = null }) { name ->
            app.lists.create(name.ifBlank { "Mi lista" }, if (fromCart) app.cart.quantities(app.store) else emptyMap())
        }
    }
}

@Composable
fun ListDetailScreen(listId: String) {
    val app = LocalApp.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val list = app.lists.list(listId)
    var renaming by remember { mutableStateOf(false) }

    Screen(
        list?.name ?: "Lista", background = palette.groupedBackground,
        actions = {
            if (list != null) {
                ToolbarIcon(Icons.Outlined.Edit, "Renombrar lista") { renaming = true }
                if (list.products.isNotEmpty()) ToolbarIcon(Icons.Outlined.IosShare, "Compartir lista") { share(context, shareText(list)) }
            }
        },
    ) { padding ->
        if (list == null) {
            EmptyState(Icons.AutoMirrored.Outlined.ListAlt, "Lista eliminada", modifier = Modifier.padding(padding))
            return@Screen
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
            item("productos") {
                GroupSection {
                    if (list.products.isEmpty()) GroupRow("Añade productos desde su ficha con «Guardar en lista».", titleColor = palette.secondaryLabel)
                    list.products.forEachIndexed { i, line ->
                        if (i > 0) RowDivider()
                        SwipeToRemove(line.product.sku, onRemove = { app.lists.remove(line.product.sku, listId) }) {
                            GroupRow(line.title, value = Money.rd(line.total))
                        }
                    }
                }
            }
            if (list.products.isNotEmpty()) item("pasar") {
                GroupSection(footer = "Total con los precios actuales: ${Money.rd(list.total)}") {
                    GroupRow("Pasar todo al carrito", icon = Icons.Outlined.AddShoppingCart, titleColor = accent, onClick = {
                        list.products.forEach { app.cart.add(it.product.sku, it.amount) }
                        app.haptics.play(HapticEvent.ADD_TO_CART)
                        app.showCart = true
                    })
                }
            }
        }
    }
    if (renaming && list != null) NameDialog("Renombrar lista", list.name, "Guardar", onDismiss = { renaming = false }) { app.lists.rename(listId, it) }
}

/** Texto simple para pegar en WhatsApp */
private fun shareText(list: ShoppingList): String {
    val lines = list.products.map { "• ${it.title} – ${Money.rd(it.total)}" }
    return (listOf("🛒 ${list.name}") + lines + listOf("Total: ${Money.rd(list.total)}", "Hecha con BravoVa")).joinToString("\n")
}

@Composable
fun FavoritesScreen() {
    val app = LocalApp.current
    val items = app.favorites.skus.mapNotNull { Catalog.shared.product(it) }
    Screen("Favoritos", background = LocalPalette.current.groupedBackground) { padding ->
        if (items.isEmpty()) {
            EmptyState(Icons.Outlined.FavoriteBorder, "Sin favoritos", "Mantén presionado un producto o toca el corazón para guardarlo aquí.", Modifier.padding(padding))
            return@Screen
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l)) {
            item {
                GroupSection {
                    items.forEachIndexed { i, product ->
                        if (i > 0) RowDivider(inset = 92.dp)
                        SwipeToRemove(product.sku, onRemove = { app.favorites.toggle(product.sku) }) {
                            TappableProductRow(product, Modifier.padding(horizontal = Space.l, vertical = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NoticesScreen() {
    val app = LocalApp.current
    val palette = LocalPalette.current
    val now = rememberNow()
    val feed = remember { mutableStateListOf<com.aistudio.bravova.adapters.AppNotice>().apply { addAll(Notifier.load()) } }
    val arrived = feed.filter { it.date <= now }.sortedByDescending { it.date }

    Screen("Avisos", background = palette.groupedBackground) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
            item("ajuste") {
                GroupSection(footer = "Te avisamos cuando tu pedido se prepara, sale y llega (según el tiempo estimado).") {
                    ToggleRow("Avisos del pedido", app.orderNotices) { app.changeOrderNotices(it) }
                }
            }
            item("reponer") {
                GroupSection(footer = "Te avisamos cuando algo que compras seguido está por acabarse, según cada cuánto lo pides.") {
                    ToggleRow("Se te está acabando", app.restockNotices) { app.changeRestockNotices(it) }
                }
            }
            item("lista") {
                if (arrived.isEmpty()) EmptyState(Icons.Outlined.NotificationsNone, "Sin avisos", "Aquí verás los avisos de tus pedidos.")
                else GroupSection {
                    arrived.forEachIndexed { i, n ->
                        if (i > 0) RowDivider()
                        SwipeToRemove(n.id, onRemove = { feed.removeAll { it.id == n.id }; Notifier.save(feed.toList()) }) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .pressable(label = n.title) { n.orderId?.let(app.orders::order)?.let { app.trackingOrder = it } }
                                    .padding(horizontal = Space.l, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(n.title, style = Type.headline, color = palette.label)
                                Text(n.body, style = Type.subheadline, color = palette.secondaryLabel)
                                Text(Dates.relative(n.date, now), style = Type.caption, color = palette.tertiaryLabel)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Ajustes: apariencia, ahorro de datos y vibraciones. Se guardan en el teléfono. */
@Composable
fun SettingsScreen() {
    val app = LocalApp.current
    Screen("Ajustes", background = LocalPalette.current.groupedBackground) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
            item("tema") {
                GroupSection(header = "Apariencia") {
                    Segmented(
                        listOf("system" to "Automático", "light" to "Claro", "dark" to "Oscuro"), app.appearance,
                        Modifier.fillMaxWidth().padding(Space.m),
                    ) { app.changeAppearance(it) }
                }
            }
            item("datos") {
                GroupSection(footer = "Las fotos de estudio vienen dentro de la app y se ven sin conexión. Con el ahorro activo no se descarga ninguna otra imagen.") {
                    ToggleRow("Ahorro de datos", app.dataSaver, icon = Icons.Outlined.DataSaverOn) { app.changeDataSaver(it) }
                }
            }
            item("vibrar") {
                GroupSection(footer = "Cada momento se siente distinto: agregar al carrito, cambiar de tienda, confirmar el pedido, cuando Bravo IA termina de responder.") {
                    ToggleRow("Vibraciones", app.hapticsOn, icon = Icons.Outlined.Vibration) { app.changeHaptics(it) }
                }
            }
        }
    }
}

/** Ayuda: horario, comprobantes fiscales, pedidos, fotos y contacto */
@Composable
fun HelpScreen() {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val sections = listOf(
        "Horario" to "El horario cambia según la sucursal. Consúltalo en superbravo.com.do o llamando a tu sucursal.",
        "Comprobante fiscal (NCF)" to "Al confirmar el pedido eliges consumidor final (B02) o crédito fiscal (B01). Para B01 escribe tu RNC (9 dígitos) o cédula (11 dígitos); el comprobante lo emite la tienda al cobrar.",
        "Pedidos en BravoVa" to "BravoVa guarda tu pedido en el teléfono con los precios del catálogo; se paga con Google Pay o con tarjeta de crédito o débito, y el cobro lo hace Bravo al confirmar. Los precios pueden variar en tienda.",
        "Fotos de productos" to "Imágenes ilustrativas; el empaque puede variar. Todas se generaron con IA (Gemini) como producto genérico sin marca.",
    )
    Screen("Ayuda", background = palette.groupedBackground) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
            sections.forEach { (title, text) ->
                item(title) {
                    GroupSection(header = title) {
                        Text(text, style = Type.body, color = palette.label, modifier = Modifier.padding(horizontal = Space.l, vertical = 12.dp))
                    }
                }
            }
            item("contacto") {
                GroupSection(header = "Contacto") {
                    GroupRow("Supermercados Bravo", icon = Icons.Outlined.Language, titleColor = accent, onClick = { openWeb(context, "https://superbravo.com.do") })
                }
            }
        }
    }
}
