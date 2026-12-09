package com.aistudio.bravova.expressive.ui

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.DeviceAuth
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.Notifier
import com.aistudio.bravova.domain.BravisimaPoints
import com.aistudio.bravova.domain.CartLine
import com.aistudio.bravova.domain.FulfillmentMode
import com.aistudio.bravova.domain.Order
import com.aistudio.bravova.domain.OrderExtras
import com.aistudio.bravova.domain.PaymentOption
import com.aistudio.bravova.domain.SavedAddress
import com.aistudio.bravova.domain.SharedCart
import com.aistudio.bravova.ui.kit.Money
import kotlinx.coroutines.launch

/** Pasos de la hoja del carrito */
private sealed interface CartStep {
    data object Lines : CartStep
    data object Checkout : CartStep
    data class Placed(val order: Order) : CartStep
}

@Composable
fun CartSheet(onClose: () -> Unit) {
    var step by remember { mutableStateOf<CartStep>(CartStep.Lines) }
    AnimatedContent(step, label = "carrito") { s ->
        when (s) {
            CartStep.Lines -> CartLines(onContinue = { step = CartStep.Checkout })
            CartStep.Checkout -> Checkout(onBack = { step = CartStep.Lines }, onPlaced = { step = CartStep.Placed(it) })
            is CartStep.Placed -> Placed(s.order, onClose)
        }
    }
}

/**
 * Botón de la acción clave: alto (64 dp), ancho completo, en el contenedor secundario (naranja) y
 * abajo, donde llega el pulgar. Al presionarlo cambia de forma (shapes de Expressive).
 */
@Composable
fun KeyActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp),
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        icon?.let { Icon(it, null); Spacer(Modifier.size(10.dp)) }
        Text(text, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun CartLines(onContinue: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val store = app.store
    val lines = app.cart.lines(store)
    val subtotal = app.cart.subtotal(store)
    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        Row(Modifier.padding(horizontal = Gutter), verticalAlignment = Alignment.CenterVertically) {
            Text("Carrito de ${store.profile.shortName}", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (lines.isNotEmpty()) {
                IconButton(onClick = {
                    val url = SharedCart.fromLines(lines).webUrl
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Mi carrito de BravoVa: $url"), "Compartir carrito"))
                }) { Icon(Icons.Rounded.Share, "Compartir carrito") }
                IconButton(onClick = { app.cart.clear(store) }) { Icon(Icons.Rounded.DeleteSweep, "Vaciar") }
            }
        }
        app.cart.otherStoreWithItems(store)?.let { (other, n) ->
            TextButton(onClick = { app.switchStore(other) }, modifier = Modifier.padding(horizontal = Gutter)) {
                Text("También tienes $n en ${other.profile.shortName} · Ver")
            }
        }
        if (lines.isEmpty()) {
            EmptyState(Icons.Rounded.ShoppingCart, "Tu carrito está vacío", "Agrega productos desde Inicio, Catálogo o Bravo IA.")
            return@Column
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            lines.forEach { CartRow(it) }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ValueRow("Artículos", "${app.cart.itemCount(store)}")
            ValueRow("Subtotal", approx(app.cart.hasWeighed(store)) + Money.rd(subtotal), bold = true)
            ValueRow("Bravísima estimados", "${BravisimaPoints.earned(subtotal, 0)} pts")
            if (app.cart.hasWeighed(store)) {
                Text("Lo que se pesa en tienda puede variar un poco.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            KeyActionButton("Continuar", onContinue)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CartRow(line: CartLine) {
    val app = LocalApp.current
    var editing by remember { mutableStateOf(false) }
    val sku = line.product.sku
    Column(Modifier.animateContentSize()) {
        ListItem(
            headlineContent = { Text(line.product.name, maxLines = 2) },
            supportingContent = {
                Column {
                    Text(Money.rd(line.total), fontWeight = FontWeight.SemiBold)
                    if (line.note.isNotBlank()) Text("Nota: ${line.note}", style = MaterialTheme.typography.bodySmall)
                }
            },
            leadingContent = { ProductImage(line.product, Modifier.size(56.dp).clickable { app.open(line.product) }) },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { editing = !editing }) { Icon(Icons.Rounded.EditNote, "Nota para quien prepara") }
                    QuantityStepper(
                        line.amountText,
                        onMinus = { app.cart.step(sku, -1); app.haptics.play(HapticEvent.REMOVE_FROM_CART) },
                        onPlus = { app.cart.step(sku, 1); app.haptics.play(HapticEvent.ADD_TO_CART) },
                        compact = true,
                    )
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
        if (editing) Column(Modifier.padding(horizontal = Gutter)) { NoteField(sku) }
    }
}

@Composable
fun ValueRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
    }
}

private val tips = listOf(0, 50, 100, 150)

@Composable
private fun Checkout(onBack: () -> Unit, onPlaced: (Order) -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = app.store
    val branches = Catalog.shared.branches(store)
    var mode by remember { mutableStateOf(FulfillmentMode.PICKUP) }
    var branch by remember { mutableStateOf(branches.firstOrNull().orEmpty()) }
    var addressId by remember { mutableStateOf(app.addresses.preferred?.id) }
    var newAddress by remember { mutableStateOf("") }
    var slot by remember { mutableStateOf(OrderExtras.SLOTS.first()) }
    var payment by remember { mutableStateOf(PaymentOption.offered.first()) }
    var tip by remember { mutableStateOf(0) }
    var usePoints by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val delivery = mode == FulfillmentMode.DELIVERY
    val subtotal = app.cart.subtotal(store)
    val fee = Catalog.shared.content.deliveryFee(store.raw)
    val pointsAvailable = BravisimaPoints.redeemable(app.bravisimaPoints.balance, subtotal)
    val redeem = if (usePoints) pointsAvailable else 0
    val total = subtotal + (if (delivery) tip + (fee ?: 0) else 0) - redeem
    val address = app.addresses.address(addressId)
    val canPay = app.cart.itemCount(store) > 0 && !working &&
        (if (delivery) address != null || newAddress.isNotBlank() else branch.isNotBlank())

    val pay: () -> Unit = {
        scope.launch {
            working = true
            error = null
            if (!DeviceAuth.confirm(context, "Confirma tu pedido")) {
                error = "No se confirmó el pedido. Inténtalo de nuevo."
                working = false
                return@launch
            }
            val target = address ?: newAddress.takeIf { delivery && it.isNotBlank() }?.let { text ->
                SavedAddress(name = "Dirección", text = text.trim()).also(app.addresses::upsert)
            }
            target?.let { app.addresses.prefer(it.id) }
            val order = app.orders.place(
                app.cart, store, mode, branch, if (delivery) target?.text.orEmpty() else "", payment,
                extras = OrderExtras(slot = slot, reference = target?.reference.orEmpty(), tip = if (delivery) tip else 0, deliveryFee = if (delivery) fee else null),
                point = target?.point, online = !app.connectivity.isOffline, pointsUsed = redeem,
            )
            app.haptics.play(HapticEvent.ORDER_PLACED)
            Notifier.schedule(context, order, app.orderNotices)
            working = false
            onPlaced(order)
        }
    }

    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver al carrito") }
            Text("Confirmar pedido", style = MaterialTheme.typography.headlineSmall)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ConnectedChoice(
                FulfillmentMode.entries, mode, { mapOf(FulfillmentMode.PICKUP to "Recoger", FulfillmentMode.DELIVERY to "A domicilio").getValue(it) },
                { mode = it }, Modifier.fillMaxWidth().padding(horizontal = Gutter),
                icon = { mapOf(FulfillmentMode.PICKUP to Icons.Rounded.Storefront, FulfillmentMode.DELIVERY to Icons.Rounded.LocalShipping).getValue(it) },
            )
            if (delivery) {
                Label("Dirección")
                Group {
                    app.addresses.all.forEach { a -> RadioRow(a.title, a.text, addressId == a.id) { addressId = a.id } }
                    OutlinedTextField(
                        newAddress, { newAddress = it; addressId = null },
                        label = { Text("Otra dirección") }, modifier = Modifier.fillMaxWidth().padding(12.dp),
                        shape = MaterialTheme.shapes.large,
                    )
                }
                Label("Propina para quien entrega")
                ConnectedChoice(tips, tip, { if (it == 0) "Sin" else Money.rd(it) }, { tip = it }, Modifier.fillMaxWidth().padding(horizontal = Gutter))
            } else {
                Label("Sucursal")
                Group { branches.forEach { b -> RadioRow(b, null, branch == b) { branch = b } } }
            }
            Label("Horario")
            Group { OrderExtras.SLOTS.forEach { s -> RadioRow(s, null, slot == s) { slot = s } } }
            Label("Pago")
            ConnectedChoice(PaymentOption.offered, payment, { it.title }, { payment = it }, Modifier.fillMaxWidth().padding(horizontal = Gutter))
            if (pointsAvailable > 0) {
                Group {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Usar puntos Bravísima", style = MaterialTheme.typography.titleMedium)
                            Text("$pointsAvailable pts = ${Money.rd(pointsAvailable)} menos", style = MaterialTheme.typography.bodyMedium)
                        }
                        Switch(usePoints, { usePoints = it })
                    }
                }
            }
            Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ValueRow("Subtotal", Money.rd(subtotal))
                if (delivery) ValueRow("Envío", fee?.let(Money::rd) ?: "Se confirma al entregar")
                if (delivery && tip > 0) ValueRow("Propina", Money.rd(tip))
                if (redeem > 0) ValueRow("Puntos", "−" + Money.rd(redeem))
                ValueRow(if (delivery && fee == null) "Total sin envío" else "Total", approx(app.cart.hasWeighed(store)) + Money.rd(total), bold = true)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = Gutter)) }
        }
        Column(Modifier.padding(Gutter)) {
            KeyActionButton(
                if (working) "Confirmando…" else "Pagar ${approx(app.cart.hasWeighed(store))}${Money.rd(total)}",
                pay, enabled = canPay, icon = Icons.Rounded.Fingerprint,
            )
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = Gutter))
}

@Composable
fun RadioRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, onClick = onClick, role = Role.RadioButton).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Spacer(Modifier.size(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Pedido hecho: la forma cambia de "cargando" a la confirmación, y se puede seguir el pedido */
@Composable
private fun Placed(order: Order, onClose: () -> Unit) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().padding(Gutter).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ShapedIcon(Icons.Rounded.CheckCircle, MaterialShapes.SoftBurst, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, 120.dp)
        Text("¡Pedido confirmado!", style = MaterialTheme.typography.headlineMedium)
        Text("Pedido ${order.id} · ${Money.rd(order.total)}", style = MaterialTheme.typography.titleMedium)
        if (order.isWaitingForConnection) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(Modifier.size(32.dp))
                Spacer(Modifier.size(8.dp))
                Text("Se enviará al volver la conexión")
            }
        }
        Text("Ganas ${order.earnedPoints} puntos Bravísima.", style = MaterialTheme.typography.bodyLarge)
        KeyActionButton("Seguir mi pedido", { onClose(); app.trackingOrder = order }, icon = Icons.Rounded.LocalShipping)
        TextButton(onClick = onClose) { Text("Seguir comprando") }
    }
}
