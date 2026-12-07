package com.aistudio.bravova.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.DeviceAuth
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.Notifier
import com.aistudio.bravova.domain.BravisimaPoints
import com.aistudio.bravova.domain.FulfillmentMode
import com.aistudio.bravova.domain.Order
import com.aistudio.bravova.domain.OrderExtras
import com.aistudio.bravova.domain.PaymentOption
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.ui.easter.EasterEffects
import com.aistudio.bravova.ui.kit.AccentSwitch
import com.aistudio.bravova.ui.kit.Brand
import com.aistudio.bravova.ui.kit.BottomActionBar
import com.aistudio.bravova.ui.kit.ChoiceRow
import com.aistudio.bravova.ui.kit.FieldRow
import com.aistudio.bravova.ui.kit.GlassButton
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LocalDismiss
import com.aistudio.bravova.ui.kit.LocalNavigator
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Money
import com.aistudio.bravova.ui.kit.Motion
import com.aistudio.bravova.ui.kit.PickerRow
import com.aistudio.bravova.ui.kit.ProminentButton
import com.aistudio.bravova.ui.kit.Radius
import com.aistudio.bravova.ui.kit.RowDivider
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.Segmented
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.ValueRow
import com.aistudio.bravova.ui.kit.accent as storeAccent
import com.aistudio.bravova.ui.kit.surface
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Ajuste guardado en el teléfono (como @AppStorage de iOS) */
@Composable
internal fun rememberStored(key: String, default: String): MutableState<String> {
    val prefs = LocalApp.current.prefs
    val state = remember(key) { mutableStateOf(prefs.string(key) ?: default) }
    LaunchedEffect(state.value) { prefs.setString(key, state.value) }
    return state
}

private val FulfillmentMode.raw get() = if (this == FulfillmentMode.PICKUP) "pickup" else "delivery"
private val FulfillmentMode.icon: ImageVector get() = if (this == FulfillmentMode.PICKUP) Icons.Outlined.Storefront else Icons.Outlined.TwoWheeler
/** Ícono de cada forma de pago (sin logos de marca: Google y Apple los reservan para sus botones oficiales) */
private val paymentIcons: Map<PaymentOption, ImageVector> = mapOf(
    PaymentOption.GOOGLE_PAY to Icons.Outlined.AccountBalanceWallet,
    PaymentOption.CARD to Icons.Outlined.CreditCard,
)

/**
 * Confirmar pedido: forma de entrega, sucursal o dirección guardada, forma de pago y la huella o el
 * PIN del teléfono. No se guardan tarjetas ni se cobra nada en la app.
 */
@Composable
fun CheckoutScreen() {
    var placed by remember { mutableStateOf<Order?>(null) }
    AnimatedContent(placed, transitionSpec = { (fadeIn() + scaleIn(Motion.bouncy(), 0.92f)) togetherWith androidx.compose.animation.fadeOut() }, label = "pedido") { order ->
        if (order == null) CheckoutForm { placed = it } else OrderPlacedScreen(order)
    }
}

@Composable
private fun CheckoutForm(onPlaced: (Order) -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val store = app.store
    val branches = Catalog.shared.branches(store)

    var modeRaw by rememberStored("entrega.modo", "pickup")
    var branch by rememberStored("entrega.sucursal", "")
    var paymentRaw by rememberStored("pago.forma", PaymentOption.offered.first().name)
    var addressId by remember { mutableStateOf(app.addresses.preferred?.id) }
    var extras by remember { mutableStateOf(OrderExtras()) }
    var usePoints by remember { mutableStateOf(false) }
    var forSomeoneElse by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    // La sucursal guardada puede ser de la otra tienda: solo vale si está en la lista de esta
    LaunchedEffect(store) { if (branch !in branches) branch = if (branches.size == 1) branches[0] else "" }

    val mode = FulfillmentMode.entries.firstOrNull { it.raw == modeRaw } ?: FulfillmentMode.PICKUP
    // Lo guardado antes (efectivo, tarjeta al recibir) ya no se ofrece: pasa a la primera opción
    val payment = PaymentOption.offered.firstOrNull { it.name == paymentRaw } ?: PaymentOption.offered.first()
    val delivery = mode == FulfillmentMode.DELIVERY
    // La dirección de la vez pasada; si se borró, deja de valer
    val address = app.addresses.address(addressId) ?: app.addresses.preferred
    val subtotal = app.cart.subtotal(store)
    // Envío publicado desde BravDev para esta tienda; sin publicar no se inventa un monto
    val fee = Catalog.shared.content.deliveryFee(store.raw)
    // Puntos Bravísima (solo Bravo): se pueden usar desde 100, hasta el subtotal
    val pointsBalance = if (store == StoreMode.BRAVO) app.bravisimaPoints.balance else 0
    val pointsAvailable = BravisimaPoints.redeemable(pointsBalance, subtotal)
    val redeem = if (usePoints) pointsAvailable else 0
    val total = subtotal + (if (delivery) extras.tip + (fee ?: 0) else 0) - redeem
    val approx = if (app.cart.hasWeighed(store)) "≈ " else ""
    val rncValid = extras.rnc.count(Char::isDigit) in setOf(9, 11)
    val canConfirm = app.cart.itemCount(store) > 0 &&
        (if (delivery) address != null else branch in branches) &&
        (extras.ncf == "B02" || rncValid) &&
        (!forSomeoneElse || (extras.recipient.isNotBlank() && extras.recipientPhone.isNotBlank()))

    val confirm: () -> Unit = {
        scope.launch {
            working = true
            authError = null
            if (!DeviceAuth.confirm(context, "Confirma tu pedido")) {
                authError = "No se confirmó el pedido. Inténtalo de nuevo."
                working = false
                return@launch
            }
            val final = extras.copy(
                substitution = SubstitutionPref.named(app.prefs.string(SubstitutionPref.KEY)).raw,
                reference = if (delivery) address?.reference.orEmpty() else "",
                tip = if (delivery) extras.tip else 0,
                deliveryFee = if (delivery) fee else null,
                recipient = if (forSomeoneElse) extras.recipient.trim() else "",
                recipientPhone = if (forSomeoneElse) extras.recipientPhone.trim() else "",
            )
            if (delivery) address?.let { app.addresses.prefer(it.id) }
            val order = app.orders.place(
                app.cart, store, mode, branch, if (delivery) address?.text.orEmpty() else "", payment,
                extras = final, point = address?.point, online = !app.connectivity.isOffline, pointsUsed = redeem,
            )
            app.haptics.play(HapticEvent.ORDER_PLACED)
            Notifier.schedule(context, order, app.orderNotices)
            working = false
            onPlaced(order)
        }
    }

    Screen(
        "Confirmar pedido", background = LocalPalette.current.groupedBackground,
        bottomBar = {
            BottomActionBar {
                ProminentButton(
                    if (working) "Confirmando…" else "Confirmar $approx${Money.rd(total)}", Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Fingerprint, enabled = canConfirm && !working, onClick = confirm,
                )
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(top = padding.calculateTopPadding() + Space.l, bottom = padding.calculateBottomPadding() + Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.xl),
        ) {
            if (app.connectivity.isOffline) {
                GroupSection {
                    GroupRow("Sin conexión", icon = Icons.Outlined.WifiOff, iconTint = Color(0xFFFF9500), titleStyle = Type.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        subtitle = "Puedes confirmar igual: el pedido queda esperando y se confirma solo en cuanto vuelva internet.")
                }
            }

            GroupSection(header = "Entrega") {
                FulfillmentMode.entries.forEach { m ->
                    ChoiceRow(m.title, m == mode, icon = m.icon) { modeRaw = m.raw }
                    RowDivider(inset = 52.dp)
                }
                if (!delivery) {
                    PickerRow("Sucursal", branch, branches.map { it to it }) { branch = it }
                } else {
                    if (app.addresses.all.isNotEmpty()) {
                        PickerRow("Entregar en", address?.id, app.addresses.all.map { it.id to it.title }) { addressId = it }
                        RowDivider()
                    }
                    address?.let { a ->
                        Column(Modifier.padding(horizontal = Space.l, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(a.text, style = Type.subheadline, color = palette.label)
                            if (a.reference.isNotBlank()) Text(a.reference, style = Type.footnote, color = palette.secondaryLabel)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val marked = a.point != null
                                Icon(if (marked) Icons.Rounded.Place else Icons.Outlined.LocationOff, null,
                                    tint = if (marked) accent else palette.secondaryLabel, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (marked) "Puerta marcada en el mapa" else "Sin punto en el mapa", style = Type.footnote,
                                    color = if (marked) accent else palette.secondaryLabel)
                            }
                        }
                        RowDivider()
                        GroupRow("Cambiar esta dirección", icon = Icons.Outlined.Edit, chevron = true,
                            onClick = { navigator?.push { AddressEditorScreen(a) } })
                        RowDivider(inset = 52.dp)
                    }
                    GroupRow(if (app.addresses.all.isEmpty()) "Añadir dirección de entrega" else "Otra dirección", icon = Icons.Rounded.Add, chevron = true,
                        onClick = { navigator?.push { AddressEditorScreen(null) { saved -> addressId = saved.id } } })
                }
                RowDivider()
                PickerRow(if (delivery) "Horario de entrega" else "Horario para recoger", extras.slot, OrderExtras.SLOTS.map { it to it }) {
                    extras = extras.copy(slot = it)
                }
            }

            if (delivery) {
                GroupSection(header = "Propina", footer = "Va completa al repartidor.") {
                    Box(Modifier.padding(Space.m)) {
                        Segmented(OrderExtras.TIPS.map { it to if (it == 0) "Sin propina" else Money.rd(it) }, extras.tip) { extras = extras.copy(tip = it) }
                    }
                }
            }

            GroupSection(
                header = "Comprobante fiscal (NCF)",
                footer = if (extras.ncf == "B01" && !rncValid) "El RNC tiene 9 dígitos y la cédula 11." else null,
            ) {
                PickerRow("Comprobante", extras.ncf, listOf("B02" to "Consumidor final (B02)", "B01" to "Crédito fiscal (B01)")) { extras = extras.copy(ncf = it) }
                if (extras.ncf == "B01") {
                    RowDivider()
                    FieldRow(extras.rnc, { extras = extras.copy(rnc = it.filter(Char::isDigit).take(11)) }, "RNC o cédula", keyboard = KeyboardType.Number)
                }
            }

            GroupSection(footer = "Para la diáspora: compras desde fuera y alguien en RD recibe o recoge el pedido.") {
                GroupRow("Pago desde el exterior", onClick = { forSomeoneElse = !forSomeoneElse }) { AccentSwitch(forSomeoneElse, { forSomeoneElse = it }) }
                AnimatedVisibility(forSomeoneElse) {
                    Column {
                        RowDivider()
                        FieldRow(extras.recipient, { extras = extras.copy(recipient = it) }, "Nombre de quien recibe")
                        RowDivider()
                        FieldRow(extras.recipientPhone, { extras = extras.copy(recipientPhone = it) }, "Teléfono de quien recibe", keyboard = KeyboardType.Phone)
                    }
                }
            }

            GroupSection(header = "Pago") {
                PaymentOption.offered.forEachIndexed { i, p ->
                    if (i > 0) RowDivider(inset = 52.dp)
                    ChoiceRow(p.title, p == payment, icon = paymentIcons[p]) { paymentRaw = p.name }
                }
            }

            if (store == StoreMode.BRAVO) {
                GroupSection(
                    header = "Bravísima",
                    footer = "1 punto = RD$1. Se canjean desde ${BravisimaPoints.MINIMUM_TO_REDEEM} puntos; el descuento se aplica al pagar, presentando tu membresía. Es un saldo estimado con tus pedidos de BravoVa: el oficial lo da Bravo.",
                ) {
                    if (pointsAvailable > 0) {
                        GroupRow(
                            "Usar mis puntos", icon = Icons.Outlined.CreditCard,
                            subtitle = "Tienes $pointsBalance · descuentas ${Money.rd(pointsAvailable)}",
                            onClick = { usePoints = !usePoints },
                        ) { AccentSwitch(usePoints, { usePoints = it }) }
                    } else {
                        ValueRow("Tus puntos", "$pointsBalance de ${BravisimaPoints.MINIMUM_TO_REDEEM} para canjear", icon = Icons.Outlined.CreditCard)
                    }
                }
            }

            GroupSection(footer = buildString {
                append("El cobro con ${payment.title} lo hace Bravo al confirmar tu pedido: BravoVa no cobra ni guarda tarjetas ni datos de pago.")
                if (delivery && fee == null) append(" El envío se confirma al entregar.")
                if (app.cart.hasWeighed(store)) append(" Lo que se vende por libra se pesa al preparar: el total puede variar un poco.")
            }) {
                ValueRow("Artículos", "${app.cart.itemCount(store)}")
                RowDivider()
                ValueRow("Subtotal", approx + Money.rd(subtotal))
                if (delivery) {
                    RowDivider()
                    ValueRow("Envío", fee?.let { if (it == 0) "Gratis" else Money.rd(it) } ?: "Se confirma al entregar")
                    if (extras.tip > 0) {
                        RowDivider()
                        ValueRow("Propina", Money.rd(extras.tip))
                    }
                }
                if (redeem > 0) {
                    RowDivider()
                    ValueRow("Puntos Bravísima", "−" + Money.rd(redeem))
                }
                RowDivider()
                ValueRow(if (delivery && fee == null) "Total sin envío" else "Total", approx + Money.rd(total), bold = true)
                if (store == StoreMode.BRAVO) {
                    RowDivider()
                    ValueRow("Puntos que ganas (estimado)", "${BravisimaPoints.earned(subtotal, redeem)}")
                }
            }

            authError?.let {
                GroupSection { GroupRow(it, icon = Icons.Outlined.WarningAmber, iconTint = Color(0xFFFF3B30), titleColor = Color(0xFFFF3B30)) }
            }
        }
    }
}

/** Pedido hecho: número, total, código de entrega y una ráfaga de papelitos */
@Composable
private fun OrderPlacedScreen(order: Order) {
    val navigator = LocalNavigator.current
    val dismiss = LocalDismiss.current
    val palette = LocalPalette.current
    val waiting = order.isWaitingForConnection
    val total = (if (order.hasWeighed) "≈ " else "") + Money.rd(order.total)
    Screen("", leading = {}) { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()).padding(Space.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.xl),
        ) {
            Spacer(Modifier.weight(1f))
            val pop = remember { Animatable(0.4f) }
            LaunchedEffect(Unit) { pop.animateTo(1f, Motion.bouncy()) }
            Icon(
                if (waiting) Icons.Outlined.WifiOff else Icons.Rounded.CheckCircle, null,
                tint = if (waiting) Color(0xFFFF9500) else Brand.positive,
                modifier = Modifier.size(72.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value },
            )
            Text(if (waiting) "Pedido ${order.id} guardado" else "Pedido ${order.id} listo", style = Type.title2, color = palette.label, textAlign = TextAlign.Center)
            Text(
                if (waiting) "Total $total · ${order.itemCount} artículos.\nNo hay conexión: se confirma solo en cuanto vuelva internet."
                else "Total $total · ${order.itemCount} artículos.\nLo encuentras en Cuenta › Mis pedidos.",
                style = Type.body, color = palette.secondaryLabel, textAlign = TextAlign.Center,
            )
            order.pin?.let { pin ->
                Column(
                    Modifier.surface(Radius.card).padding(horizontal = Space.xl, vertical = Space.m).semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Código de entrega", style = Type.footnote, color = palette.secondaryLabel)
                    Text(pin, style = Type.title.copy(letterSpacing = 6.sp), color = StoreMode.named(order.store).storeAccent)
                }
            }
            Spacer(Modifier.weight(1f))
            GlassButton("Seguir mi pedido", Modifier.fillMaxWidth(), icon = Icons.Outlined.Map) { navigator?.push { TrackingScreen(order) } }
            ProminentButton("Listo", Modifier.fillMaxWidth()) { dismiss?.invoke() }
        }
        ConfettiBurst(Modifier.matchParentSize())
    }
}

/** Una sola ráfaga de papelitos (2.6 s) con los colores de las tiendas. Con animaciones apagadas no sale. */
@Composable
private fun ConfettiBurst(modifier: Modifier = Modifier) {
    if (EasterEffects.reduceMotion) return
    val pieces = remember {
        List(70) {
            val r = Random(it * 7919 + 13)
            Piece(
                angle = r.nextDouble(-Math.PI * 0.95, -Math.PI * 0.05), speed = r.nextDouble(380.0, 820.0),
                spin = r.nextDouble(-6.0, 6.0), color = r.nextInt(4), width = r.nextDouble(6.0, 11.0),
            )
        }
    }
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (t < 2.6f) withFrameNanos { t = (it - start) / 1e9f }
    }
    if (t >= 2.6f) return
    val colors = listOf(Brand.bravoRed, Brand.arcaTeal, Color(0xFFFFCC00), Color(0xFFFF9500))
    Canvas(modifier) {
        val ox = size.width / 2
        val oy = size.height * 0.38f
        val d = density
        pieces.forEach { p ->
            val x = ox + (cos(p.angle) * p.speed * t).toFloat() * d
            val y = oy + (sin(p.angle) * p.speed * t + 900 * t * t / 2).toFloat() * d
            val w = p.width.toFloat() * d
            rotate(Math.toDegrees(p.spin * t).toFloat(), Offset(x, y)) {
                drawRect(colors[p.color], Offset(x - w / 2, y - w / 4), Size(w, w / 2), alpha = (1 - t / 2.6f).coerceIn(0f, 1f))
            }
        }
    }
}

private class Piece(val angle: Double, val speed: Double, val spin: Double, val color: Int, val width: Double)
