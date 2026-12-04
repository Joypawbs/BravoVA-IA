package com.aistudio.bravova.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.Notifier
import com.aistudio.bravova.adapters.Places
import com.aistudio.bravova.domain.DeliveryPoint
import com.aistudio.bravova.domain.FulfillmentMode
import com.aistudio.bravova.domain.Order
import com.aistudio.bravova.domain.OrderProgress
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.ui.kit.BravoMap
import com.aistudio.bravova.ui.kit.Dates
import com.aistudio.bravova.ui.kit.EmptyState
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LocalNavigator
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.MapPin
import com.aistudio.bravova.ui.kit.Money
import com.aistudio.bravova.ui.kit.Motion
import com.aistudio.bravova.ui.kit.RowDivider
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.TextAction
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.ValueRow
import com.aistudio.bravova.ui.kit.glassCapsule
import com.aistudio.bravova.ui.kit.plus
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Seguimiento del pedido: mapa, etapas, hora estimada, código de entrega y "Se me olvidó algo".
 * BravoVa no recibe la ubicación del repartidor: la etapa se estima con la hora del pedido y la
 * distancia en el mapa (y se dice así).
 */
@Composable
fun TrackingScreen(order: Order) {
    val app = LocalApp.current
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val palette = LocalPalette.current
    // El pedido vivo del historial: si estaba esperando conexión, aquí se ve confirmarse
    val live = app.orders.order(order.id) ?: order
    val store = StoreMode.named(order.store)
    var origin by remember { mutableStateOf<DeliveryPoint?>(null) }
    var destination by remember { mutableStateOf(order.latitude?.let { lat -> order.longitude?.let { DeliveryPoint(lat, it) } }) }
    var travel by remember { mutableIntStateOf(20) }
    val track = OrderProgress(live, travel)
    val now = rememberNow()
    val stage = track.stage(now)

    LaunchedEffect(order.id) {
        // Sucursal elegida si la hay; si no, el nombre de la tienda
        val branchQuery = if (store == StoreMode.BRAVO && order.branch.isNotBlank()) "Supermercados Bravo ${order.branch}" else store.title
        origin = Places.find(context, branchQuery)
        // La puerta marcada en el mapa manda; si no se marcó, se busca lo escrito
        if (order.mode == FulfillmentMode.DELIVERY && destination == null && order.address.isNotBlank()) {
            destination = Places.find(context, order.address)
        }
        val a = origin
        val b = destination
        if (a != null && b != null) travel = travelMinutes(a, b)
    }
    LaunchedEffect(stage) { Notifier.live(context, live, track, stage) }

    Screen("Pedido ${order.id}", background = palette.groupedBackground) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
            item("mapa") {
                val pins = listOfNotNull(
                    origin?.let { MapPin(it, "Sucursal", accent) },
                    destination?.let { MapPin(it, "Entrega", palette.label) },
                )
                val (center, zoom) = framing(pins.map { it.point })
                GroupSection { BravoMap(center, zoom, pins, Modifier.fillMaxWidth().height(240.dp)) }
            }
            item("estado") {
                GroupSection(
                    header = "Estado",
                    footer = if (stage == OrderProgress.Stage.WAITING)
                        "Lo hiciste sin conexión. Se confirma solo en cuanto vuelva internet (con BravoVa abierta) y desde ese momento empieza el seguimiento."
                    else "Estimado con la hora del pedido y la distancia en el mapa. La tienda confirma por teléfono si hay cambios.",
                ) {
                    track.stages.forEachIndexed { i, s ->
                        if (i > 0) RowDivider(inset = 52.dp)
                        val reached = s.ordinal <= stage.ordinal
                        GroupRow(
                            track.title(s), icon = track.icon(s), iconTint = if (reached) accent else palette.tertiaryLabel,
                            titleStyle = Type.body.copy(fontWeight = if (s == stage) FontWeight.SemiBold else FontWeight.Normal),
                            titleColor = if (reached) palette.label else palette.secondaryLabel,
                        )
                    }
                    if (stage != OrderProgress.Stage.DONE && stage != OrderProgress.Stage.WAITING) {
                        RowDivider()
                        ValueRow(if (order.mode == FulfillmentMode.PICKUP) "Listo cerca de las" else "Llega cerca de las", Dates.time(track.arrival))
                    }
                }
            }
            if (OrderProgress.allowsAdditions(stage)) item("olvido") {
                GroupSection(footer = "Mientras se prepara puedes sumar productos a este pedido.") {
                    GroupRow("Se me olvidó algo", icon = Icons.Outlined.AddShoppingCart, titleColor = accent, onClick = { navigator?.push { AddToOrderScreen(order) } })
                }
            }
            live.pin?.let { pin -> item("codigo") { DeliveryCodeSection(pin) } }
            item("acciones") {
                GroupSection {
                    origin?.let { o ->
                        GroupRow(
                            if (order.mode == FulfillmentMode.PICKUP) "Cómo llegar a la sucursal" else "Ver la sucursal en Mapas",
                            icon = Icons.Outlined.Map, titleColor = accent,
                            onClick = {
                                val uri = Uri.parse("geo:${o.latitude},${o.longitude}?q=${o.latitude},${o.longitude}(${Uri.encode(store.title)})")
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            },
                        )
                        RowDivider(inset = 52.dp)
                    }
                    GroupRow("Compartir por WhatsApp", icon = Icons.Outlined.IosShare, titleColor = accent, onClick = {
                        val code = live.pin?.let { " Código de entrega: $it." }.orEmpty()
                        share(context, "Mi pedido ${order.id} de ${store.profile.shortName}: ${track.title(stage)}. Llega cerca de las ${Dates.time(track.arrival)}.$code")
                    })
                }
            }
        }
    }
}

/** Código de 4 cifras para quien recibe el pedido */
@Composable
fun DeliveryCodeSection(pin: String) {
    GroupSection(footer = "Compártelo solo con quien va a recibir el pedido, para que sepa que es el tuyo. La tienda todavía no lo pide: BravoVa aún no le envía los pedidos.") {
        GroupRow("Código de entrega", icon = Icons.Outlined.Shield, modifier = Modifier.semantics(mergeDescendants = true) {}) {
            Text(pin, style = Type.title3.copy(fontWeight = FontWeight.Bold, letterSpacing = 4.sp), color = accent)
        }
    }
}

/** Minutos en carro a ~25 km/h por ciudad, con 30 % más por las calles (mínimo 5) */
private fun travelMinutes(a: DeliveryPoint, b: DeliveryPoint): Int {
    val r = 6371.0
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2).let { it * it } + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2).let { it * it }
    val km = 2 * r * asin(sqrt(h)) * 1.3
    return max(5, (km / 25.0 * 60).roundToInt())
}

/** Centro y acercamiento para que se vean todos los puntos */
private fun framing(points: List<DeliveryPoint>): Pair<DeliveryPoint, Double> {
    if (points.isEmpty()) return Places.santoDomingo to 11.0
    val lat = points.map { it.latitude }
    val lon = points.map { it.longitude }
    val center = DeliveryPoint((lat.min() + lat.max()) / 2, (lon.min() + lon.max()) / 2)
    val span = max(lat.max() - lat.min(), lon.max() - lon.min())
    val zoom = listOf(0.004 to 16.0, 0.02 to 14.5, 0.06 to 13.0, 0.15 to 12.0, 0.4 to 10.5).firstOrNull { span < it.first }?.second ?: 9.0
    return center to zoom
}

/** "Se me olvidó algo": buscar y sumar productos a un pedido que todavía se está preparando */
@Composable
fun AddToOrderScreen(order: Order) {
    val app = LocalApp.current
    val navigator = LocalNavigator.current
    val palette = LocalPalette.current
    val search = rememberSearchState()
    val store = StoreMode.named(order.store)
    val live = app.orders.order(order.id) ?: order
    // Lo sumado aquí (SKU → cantidad), para mostrarlo y vibrar
    val added = remember { mutableStateMapOf<String, Double>() }
    val products = if (search.query.isBlank()) app.usuals(12).filter { StoreMode.owning(it.sku) == store }
    else Catalog.shared.search(search.query, store).take(40)

    Screen(
        "Sumar al pedido", background = palette.groupedBackground,
        actions = { TextAction("Listo", bold = true) { navigator?.pop() } },
        accessory = { SearchField(search, store.profile.searchPrompt) },
        bottomBar = {
            AnimatedVisibility(added.isNotEmpty(), enter = slideInVertically(Motion.smooth()) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                Box(Modifier.fillMaxWidth().padding(bottom = Space.s), contentAlignment = Alignment.Center) {
                    AnimatedContent(live.total, label = "total") { total ->
                        Text("Nuevo total: ${if (live.hasWeighed) "≈ " else ""}${Money.rd(total)}", style = Type.headline, color = palette.label,
                            modifier = Modifier.glassCapsule().padding(horizontal = Space.l, vertical = Space.m))
                    }
                }
            }
        },
    ) { padding ->
        if (!OrderProgress(live).acceptsAdditions) {
            EmptyState(Icons.Outlined.TwoWheeler, "Tu pedido ya salió", "Ya no se le pueden sumar productos. Puedes hacer un pedido nuevo.", Modifier.padding(padding))
            return@Screen
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l)) {
            item {
                GroupSection(
                    header = if (search.query.isBlank()) "Lo que más compras" else "Resultados",
                    footer = "Se suma al pedido ${order.id} con el precio de hoy, mientras se prepara.",
                ) {
                    products.forEachIndexed { i, product ->
                        if (i > 0) RowDivider(inset = 92.dp)
                        Row(Modifier.padding(horizontal = Space.l, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            ProductRow(product, Modifier.weight(1f))
                            val n = added[product.sku]
                            Box(
                                Modifier.height(34.dp).clip(CircleShape).background(accent)
                                    .clickable(role = Role.Button) {
                                        val step = product.saleUnit.step
                                        app.orders.add(product, step, order.id)
                                        added[product.sku] = (n ?: 0.0) + step
                                        app.haptics.play(HapticEvent.ADD_TO_CART)
                                    }
                                    .padding(horizontal = 12.dp)
                                    .semantics { contentDescription = "Sumar ${product.name} al pedido" },
                                contentAlignment = Alignment.Center,
                            ) {
                                AnimatedContent(n, label = "sumado") { v ->
                                    if (v == null) Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    else Text("+${product.saleUnit.format(v)}", style = Type.subheadline.copy(fontWeight = FontWeight.Bold), color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
