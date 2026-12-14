package com.aistudio.bravova.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.ShoppingBasket
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.ProductPhotos
import com.aistudio.bravova.app.AppTab
import com.aistudio.bravova.domain.FulfillmentMode
import com.aistudio.bravova.domain.OrderProgress
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.Restock
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.ui.kit.Brand
import com.aistudio.bravova.domain.Dates
import com.aistudio.bravova.ui.kit.LocalNavigator
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Money
import com.aistudio.bravova.ui.kit.ProminentButton
import com.aistudio.bravova.ui.kit.Radius
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.SectionIcon
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.TextAction
import com.aistudio.bravova.ui.kit.ToolbarIcon
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.glass
import com.aistudio.bravova.ui.kit.plus
import com.aistudio.bravova.ui.kit.pressable
import com.aistudio.bravova.ui.kit.surface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Inicio: búsqueda, acceso a todas las categorías, carruseles por pasillo y Bravo IA.
 * Todo sale del catálogo real; no hay ofertas ni descuentos inventados.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val search = rememberSearchState()
    val navigator = LocalNavigator.current
    var refreshing by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(app.focusSearch) {
        if (app.focusSearch) {
            runCatching { search.focus.requestFocus() }
            app.focusSearch = false
        }
    }

    Screen(
        app.store.profile.shortName, showTitle = false,
        leading = { StoreMenuButton() },
        actions = {
            ToolbarIcon(Icons.Outlined.DocumentScanner, "Escanear código de barras") { app.showScanner = true }
            CartToolbarButton()
        },
        accessory = { SearchField(search, app.store.profile.searchPrompt) },
        bottomBar = { if (!search.active) CartSummaryBar() },
    ) { padding ->
        SearchHost(search, padding) {
            PullToRefreshBox(
                refreshing,
                onRefresh = {
                    // Deslizar para actualizar: vuelve a cargar las fotos y recalcula avisos y pedidos
                    refreshing = true
                    scope.launch {
                        ProductPhotos.clear()
                        delay(450)
                        refreshKey++
                        refreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                HomeContent(padding, refreshKey) { navigator?.push(it) }
            }
        }
    }
}

@Composable
private fun HomeContent(padding: PaddingValues, refreshKey: Int, push: (@Composable () -> Unit) -> Unit) {
    val app = LocalApp.current
    val catalog = Catalog.shared
    val sections = catalog.sections(app.store)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = padding.plus(top = Space.m - SECTION_GAP, bottom = Space.xl),
    ) {
        section("aviso") { NoticeCard() }
        section("categorias") { AllCategoriesButton { push { CategoriesGrid() } } }
        section("pedido$refreshKey") { ActiveOrderCard() }
        section("bajaron") { PriceDropCard() }
        section("reponer") { RestockCard() }
        section("repetir") { RepeatOrderCard() }
        section("siempre") { ProductRail("Lo de siempre", "Lo que más pides aquí", app.usuals()) }
        section("recientes") { ProductRail("Vistos hace poco", "Para retomar donde ibas", app.recentProducts.take(10)) }
        section("delDia") { DailyPicksSection() }
        if (app.store == StoreMode.BRAVO) section("combos") { SeasonalCombosSection() }
        items(sections, key = { "${app.store.raw}-${it.id}" }) { section ->
            val products = catalog.products(section.id, app.store)
            if (products.isNotEmpty()) {
                Column(Modifier.gapAboveIfShown(), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    SectionHeader(section.name, count = products.size) {
                        TextAction("Ver todos", bold = true) { push { SectionProductsScreen(section.id, section.name) } }
                    }
                    Carousel(products, key = { it.sku }) { ProductCard(it) }
                }
            }
        }
        section("bravia") { BravIaBanner() }
    }
}

private val SECTION_GAP = 36.dp

/** Sección de Inicio: deja el espacio de arriba solo si la tarjeta se dibuja (las vacías no ocupan nada) */
private fun LazyListScope.section(key: String, content: @Composable () -> Unit) =
    item(key = key) { Box(Modifier.gapAboveIfShown()) { content() } }

private fun Modifier.gapAboveIfShown(gap: Dp = SECTION_GAP) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    if (placeable.height == 0) layout(0, 0) {}
    else {
        val top = gap.roundToPx()
        layout(placeable.width, placeable.height + top) { placeable.place(0, top) }
    }
}

/** "Todas las categorías": degradado de la tienda con un brillo diagonal suave */
@Composable
private fun AllCategoriesButton(onClick: () -> Unit) {
    val accent = accent
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.l).height(64.dp)
            .shadow(14.dp, RoundedCornerShape(Radius.card), ambientColor = accent.copy(alpha = 0.35f), spotColor = accent.copy(alpha = 0.35f))
            .clip(RoundedCornerShape(Radius.card))
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.88f), accent)))
            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent, Color.Black.copy(alpha = 0.08f))))
            .pressable(label = "Abre la lista de pasillos", onClick = onClick)
            .padding(horizontal = Space.xl),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Todas las categorías", style = Type.headline, color = Color.White, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.GridView, null, tint = Color.White, modifier = Modifier.size(28.dp))
    }
}

/** Bravo IA, la asistente: banner de vidrio al final de Inicio */
@Composable
private fun BravIaBanner() {
    val app = LocalApp.current
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.l)
            .glass(RoundedCornerShape(Radius.panel))
            .pressable { app.tab = AppTab.BRAVIA }
            .padding(Space.l),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).glass(CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = accent, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.store.profile.braviaTitle, style = Type.headline, color = palette.label)
            Text(app.store.profile.braviaPitch, style = Type.subheadline, color = palette.secondaryLabel)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = palette.tertiaryLabel)
    }
}

/** Aviso de la tienda publicado desde BravDev (horarios, ofertas, cierres). Se puede cerrar. */
@Composable
private fun NoticeCard() {
    val app = LocalApp.current
    val palette = LocalPalette.current
    val notice = app.notice
    val key = notice?.let { it.title + "|" + it.message }
    AnimatedVisibility(notice != null && notice.active && key != app.dismissedNotice) {
        if (notice == null || key == null) return@AnimatedVisibility
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.l).surface(Radius.card, tint = accent).padding(Space.m + 2.dp),
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Icon(Icons.Rounded.Campaign, null, tint = accent, modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (notice.title.isNotEmpty()) Text(notice.title, style = Type.headline, color = palette.label)
                if (notice.message.isNotEmpty()) Text(notice.message, style = Type.subheadline, color = palette.secondaryLabel)
            }
            Icon(
                Icons.Rounded.Close, "Cerrar aviso", tint = palette.secondaryLabel,
                modifier = Modifier.size(28.dp).clip(CircleShape).clickable(role = Role.Button) { app.dismissNotice(key) }.padding(6.dp),
            )
        }
    }
}

/** Ícono de cada etapa del pedido */
fun OrderProgress.icon(stage: OrderProgress.Stage): ImageVector = when (stage) {
    OrderProgress.Stage.WAITING -> Icons.Outlined.WifiOff
    OrderProgress.Stage.RECEIVED -> Icons.Outlined.CheckCircle
    OrderProgress.Stage.PREPARING -> Icons.Outlined.ShoppingBasket
    OrderProgress.Stage.ON_THE_WAY -> Icons.Outlined.TwoWheeler
    OrderProgress.Stage.DONE -> if (order.mode == FulfillmentMode.PICKUP) Icons.Outlined.Inventory2 else Icons.Outlined.Home
}

/** La hora, actualizada cada 30 s (para las etapas del pedido) */
@Composable
fun rememberNow(periodMs: Long = 30_000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) {
        while (true) {
            delay(periodMs)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** "Tu pedido va en camino": aparece mientras hay un pedido en curso */
@Composable
private fun ActiveOrderCard() {
    val app = LocalApp.current
    val order = app.activeOrder ?: return
    val palette = LocalPalette.current
    val now = rememberNow()
    val track = OrderProgress(order)
    val stage = track.stage(now)
    // Cada vez que el pedido avanza de etapa se siente un doble toque
    var lastStage by remember { mutableStateOf(stage) }
    LaunchedEffect(stage) {
        if (stage != lastStage) app.haptics.play(HapticEvent.STAGE_CHANGE)
        lastStage = stage
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.l).surface(Radius.card, tint = accent)
            .pressable { app.trackingOrder = order }.padding(Space.m + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
            Icon(track.icon(stage), null, tint = Color.White)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (stage == OrderProgress.Stage.ON_THE_WAY) "Tu pedido va en camino" else track.title(stage), style = Type.headline, color = palette.label)
            LinearProgressIndicator(
                progress = { track.progress(now).toFloat() }, color = accent, trackColor = palette.fill,
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)), drawStopIndicator = {},
            )
            Text(
                if (stage == OrderProgress.Stage.WAITING) "${order.id} · se confirma al volver internet"
                else "${order.id} · cerca de las ${Dates.time(track.arrival)}",
                style = Type.caption, color = palette.secondaryLabel,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = palette.tertiaryLabel)
    }
}

/** "Bajaron de precio": los productos con alerta (precio real del catálogo) */
@Composable
private fun PriceDropCard() {
    val app = LocalApp.current
    val palette = LocalPalette.current
    val drops = app.priceAlerts.drops(Catalog.shared)
    if (drops.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.l).surface(Radius.card, tint = Brand.positive).padding(Space.m + 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.NotificationsActive, null, tint = Brand.positive)
            Text("Bajaron de precio", style = Type.headline, color = Brand.positive)
        }
        drops.forEach { (p, old) ->
            Row(Modifier.fillMaxWidth().clickable { app.open(p) }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(p.name, style = Type.subheadline, color = palette.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(Money.rd(old), style = Type.subheadline.copy(textDecoration = TextDecoration.LineThrough), color = palette.secondaryLabel)
                Text(Money.rd(p.price), style = Type.subheadline.copy(fontWeight = FontWeight.Bold), color = palette.label)
            }
        }
        TextAction("Entendido", Modifier.offset(x = (-8).dp), bold = true) { drops.forEach { app.priceAlerts.acknowledge(it.first) } }
    }
}

/**
 * "Se te está acabando": lo que se compra con regularidad y, según cada cuánto se pide, está por
 * acabarse (ver domain/Restock.kt). Cada producto se suma con su cantidad de costumbre, o todo de
 * un toque; "Ahora no" lo esconde media vuelta de su ciclo.
 */
@Composable
private fun RestockCard() {
    val app = LocalApp.current
    val palette = LocalPalette.current
    val now = rememberNow()
    val due = app.restockDue(now = now)
    if (due.isEmpty()) return
    val shown = due.take(4)
    val total = due.sumOf { f -> Catalog.shared.product(f.sku)?.let { SaleUnit.total(it.price, app.restockAmount(f)) } ?: 0 }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.l).surface(Radius.card, tint = accent).padding(Space.m + 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Autorenew, null, tint = accent)
            Column(Modifier.weight(1f)) {
                Text("Se te está acabando", style = Type.headline, color = palette.label)
                Text("Según cada cuánto lo pides", style = Type.caption, color = palette.secondaryLabel)
            }
        }
        shown.forEach { f ->
            val product = Catalog.shared.product(f.sku) ?: return@forEach
            val amount = app.restockAmount(f)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProductThumb(product, Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(palette.background).clickable { app.open(product) })
                Column(Modifier.weight(1f).clickable { app.open(product) }, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(product.name, style = Type.subheadline, color = palette.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Restock.status(f.daysLeft(now))} · cada ~${f.everyDays} días", style = Type.caption, color = palette.secondaryLabel)
                }
                Icon(
                    Icons.Rounded.Close, "Ahora no: ${product.name}", tint = palette.tertiaryLabel,
                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable { app.snoozeRestock(f) }.padding(5.dp),
                )
                ProminentButton("+${product.saleUnit.format(amount)}", large = false) {
                    app.addRestock(listOf(f))
                    app.haptics.play(HapticEvent.ADD_TO_CART)
                }
            }
        }
        if (due.size > shown.size) Text("Y ${due.size - shown.size} más", style = Type.caption, color = palette.secondaryLabel)
        if (due.size > 1) {
            ProminentButton("Agregar todo · ${Money.rd(total)}", Modifier.fillMaxWidth(), icon = Icons.Outlined.AddShoppingCart, large = false) {
                app.addRestock(due)
                app.haptics.play(HapticEvent.BULK_ADD)
            }
        }
    }
}

/** "¿Repetimos tu última compra?" con el último pedido real de esta tienda */
@Composable
private fun RepeatOrderCard() {
    val app = LocalApp.current
    val order = app.lastOrder ?: return
    val palette = LocalPalette.current
    // Otra tienda, otro "último pedido"
    var done by remember(app.store) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.l).surface(Radius.card).padding(Space.m + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Refresh, null, tint = accent)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("¿Repetimos tu última compra?", style = Type.headline, color = palette.label)
            Text("${order.itemCount} artículos · ${Money.rd(order.total)} · ${Dates.dayMonth(order.date)}", style = Type.subheadline, color = palette.secondaryLabel)
        }
        ProminentButton(if (done) "Listo" else "Repetir", large = false, enabled = !done) {
            app.reorder(order)
            app.haptics.play(HapticEvent.BULK_ADD)
            done = true
        }
    }
}

// MARK: Lo del día

/**
 * "Lo del día": cada día de la semana tiene su tema y cinco productos del catálogo que rotan.
 * Precio real: no se inventan descuentos ni precios tachados.
 */
object DailyPicks {
    private class Day(val theme: String, val categories: Set<String>)

    private val week = mapOf(
        StoreMode.BRAVO to listOf(
            Day("Domingo familiar y de embutidos", setOf("Embutidos", "Panes y galletas", "Picaderas, Snacks, Chips")),
            Day("Lunes de frutas y vegetales", setOf("Frutas y vegetales", "Víveres")),
            Day("Martes de pollo y mariscos", setOf("Pollo y aves", "Pescados y mariscos")),
            Day("Miércoles de despensa y bebidas", setOf("Alimentación general", "Aceites y vinagres", "Agua y refrescos")),
            Day("Jueves de lácteos y panadería", setOf("Lácteos", "Panes y galletas")),
            Day("Viernes de bodega y picaderas", setOf("Bodega (Vinos 3X2)", "Picaderas, Snacks, Chips", "Aceitunas y encurtidos")),
            Day("Sábado de cocina, bebés y vida sana", setOf("Desechables", "Bebés", "Vida sana", "Comida mascotas")),
        ),
        StoreMode.ARCA to listOf(
            Day("Domingo de treats y accesorios", setOf("Treats caninos", "Accesorios caninos", "Accesorios felinos y otros")),
            Day("Lunes de acuario y otras mascotas", setOf("Acuario", "Alimentos otras mascotas")),
            Day("Martes de nutrición canina", setOf("Pro Plan caninos", "Royal Canin caninos", "Taste of the Wild caninos")),
            Day("Miércoles de gatos felices", setOf("Alimentos felinos", "Accesorios felinos y otros")),
            Day("Jueves de salud y bienestar", setOf("Salud y bienestar")),
            Day("Viernes de higiene y cuidado", setOf("Higiene caninos", "Higiene felinos")),
            Day("Sábado de ofertas y paseos", setOf("OFERTAS", "Accesorios caninos", "Treats caninos")),
        ),
    )
    val dayNames = listOf("Domingo", "Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado")

    data class Picks(val title: String, val theme: String, val items: List<Product>)

    fun picks(store: StoreMode, offset: Int, today: LocalDate = LocalDate.now()): Picks {
        val dayOfYear = today.dayOfYear + offset
        // getDayOfWeek: lunes = 1 … domingo = 7 → domingo = 0, como en iOS
        val weekday = ((today.dayOfWeek.value % 7 + offset) % 7 + 7) % 7
        val day = week[store]?.get(weekday) ?: return Picks("", "", emptyList())
        val pool = Catalog.shared.products(store)
        val dayPool = pool.filter { it.category in day.categories }.ifEmpty { pool }
        if (dayPool.isEmpty()) return Picks("", "", emptyList())
        val base = (dayOfYear * 3) % dayPool.size
        val items = (0 until minOf(5, dayPool.size)).map { dayPool[(base + it) % dayPool.size] }
        val title = if (offset == 0) "Hoy ${dayNames[weekday].lowercase()}" else dayNames[weekday]
        return Picks(title, day.theme, items)
    }
}

@Composable
private fun DailyPicksSection() {
    val app = LocalApp.current
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val day = DailyPicks.picks(app.store, offset)
    if (day.items.isEmpty()) return
    val change = { d: Int ->
        offset = (offset + d).coerceIn(0, 6)
        app.haptics.play(HapticEvent.SELECTION)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SectionHeader("Lo del día · ${day.title}", day.theme) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DayArrow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Día anterior", offset > 0) { change(-1) }
                DayArrow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Día siguiente", offset < 6) { change(1) }
            }
        }
        // Cada día entra deslizándose desde el lado hacia el que se avanza
        AnimatedContent(offset, label = "dia", transitionSpec = {
            val forward = targetState > initialState
            (slideInHorizontally { if (forward) it / 3 else -it / 3 } + fadeIn()) togetherWith fadeOut()
        }) { o ->
            Carousel(DailyPicks.picks(app.store, o).items, key = { it.sku }) { ProductCard(it) }
        }
    }
}

@Composable
private fun DayArrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(palette.fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = if (enabled) accent else palette.tertiaryLabel, modifier = Modifier.size(20.dp)) }
}

// MARK: Combos de temporada

/** Combos de temporada con productos elegidos uno a uno del catálogo real */
private class SeasonalCombo(val id: String, val title: String, val subtitle: String, val skus: List<String>) {
    /** Los productos que siguen en el catálogo (si alguno sale, el combo se achica) */
    val products: List<Product> get() = skus.mapNotNull { Catalog.shared.product(it) }

    companion object {
        val all = listOf(
            SeasonalCombo("sancocho", "Todo para el sancocho", "Pollo, víveres y sazón",
                listOf("BRV-6607", "BRV-2441", "BRV-2060", "BRV-8481", "BRV-32304", "BRV-5206", "BRV-25300")),
            SeasonalCombo("habichuelas_dulce", "Habichuelas con dulce", "Para Semana Santa",
                listOf("BRV-32620", "BRV-28363", "BRV-31186", "BRV-4717", "BRV-29866", "BRV-2210", "BRV-4555")),
            SeasonalCombo("nochebuena", "La cena de Nochebuena", "Telera, ensalada rusa, uvas y sidra",
                listOf("BRV-32656", "BRV-4787", "BRV-2860", "BRV-27306", "BRV-5787", "BRV-14198", "BRV-2827")),
            SeasonalCombo("desayuno", "Mangú completo", "Los tres golpes", listOf("BRV-8481", "BRV-1389", "BRV-2617", "BRV-30158", "BRV-7556")),
        )
    }
}

@Composable
private fun SeasonalCombosSection() {
    val app = LocalApp.current
    val palette = LocalPalette.current
    var added by rememberSaveable { mutableStateOf(setOf<String>()) }
    val combos = SeasonalCombo.all.map { it to it.products }.filter { it.second.size >= 3 }
    if (combos.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SectionHeader("Combos de temporada", "Todo lo que necesitas con un toque")
        Carousel(combos, key = { it.first.id }) { (combo, items) ->
            Column(Modifier.width(250.dp).surface(Radius.panel).padding(Space.l), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(combo.title, style = Type.headline, color = palette.label)
                Text(combo.subtitle, style = Type.subheadline, color = palette.secondaryLabel)
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    items.take(5).forEach { p ->
                        ProductThumb(p, Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(palette.background)
                            .border(1.dp, palette.secondaryBackground, RoundedCornerShape(14.dp)))
                    }
                }
                Text(items.joinToString(" · ") { it.name }, style = Type.caption, color = palette.secondaryLabel, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Money.rd(items.sumOf { it.price }), style = Type.subheadline.copy(fontWeight = FontWeight.Bold), color = palette.label, modifier = Modifier.weight(1f))
                    // Una vez por combo: tocar de nuevo no duplica el carrito
                    val done = combo.id in added
                    ProminentButton(if (done) "Agregado" else "Agregar todo", large = false, enabled = !done, icon = if (done) null else Icons.Outlined.AddShoppingCart) {
                        items.forEach { app.cart.add(it.sku, 1.0) }
                        app.haptics.play(HapticEvent.BULK_ADD)
                        added = added + combo.id
                    }
                }
            }
        }
    }
}

// MARK: Categorías y pasillos

/** Cuadrícula de pasillos en tarjetas */
@Composable
fun CategoriesGrid() {
    val app = LocalApp.current
    val navigator = LocalNavigator.current
    val palette = LocalPalette.current
    Screen("Categorías") { padding ->
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(start = Space.l, end = Space.l, top = padding.calculateTopPadding() + Space.l, bottom = padding.calculateBottomPadding() + Space.l),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(Catalog.shared.sections(app.store), key = { it.id }) { s ->
                Column(
                    Modifier.fillMaxWidth().surface(Radius.card).pressable { navigator?.push { SectionProductsScreen(s.id, s.name) } }.padding(Space.m + 2.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(SectionIcon.icon(s.iconType), null, tint = accent, modifier = Modifier.size(28.dp))
                    Text(s.name, style = Type.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.label, maxLines = 2, minLines = 2)
                }
            }
        }
    }
}

/** Todos los productos de un pasillo */
@Composable
fun SectionProductsScreen(id: String, name: String) {
    val app = LocalApp.current
    val items = Catalog.shared.products(id, app.store)
    Screen(name, bottomBar = { CartSummaryBar() }, actions = { CartToolbarButton() }) { padding ->
        if (items.isEmpty()) {
            com.aistudio.bravova.ui.kit.EmptyState(Icons.Outlined.Inventory2, "Sin productos", "Esta sección todavía no tiene productos.", Modifier.padding(padding))
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.s, bottom = Space.s)) {
                items(items, key = { it.sku }) { TappableProductRow(it) }
            }
        }
    }
}
