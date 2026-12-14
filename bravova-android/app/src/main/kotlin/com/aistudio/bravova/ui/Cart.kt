package com.aistudio.bravova.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.outlined.RemoveShoppingCart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.app.AppTab
import com.aistudio.bravova.domain.Cart
import com.aistudio.bravova.domain.CartLine
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.SharedCart
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.ui.kit.BottomActionBar
import com.aistudio.bravova.ui.kit.ChoiceRow
import com.aistudio.bravova.ui.kit.EmptyState
import com.aistudio.bravova.ui.kit.FieldRow
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LocalDismiss
import com.aistudio.bravova.ui.kit.LocalNavigator
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Money
import com.aistudio.bravova.ui.kit.Motion
import com.aistudio.bravova.ui.kit.ProminentButton
import com.aistudio.bravova.ui.kit.RowDivider
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.TextAction
import com.aistudio.bravova.ui.kit.TintedButton
import com.aistudio.bravova.ui.kit.ToolbarIcon
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.ValueRow
import com.aistudio.bravova.ui.kit.accent as storeAccent
import com.aistudio.bravova.ui.kit.glass
import com.aistudio.bravova.ui.kit.glassCapsule
import com.aistudio.bravova.ui.kit.plus
import com.aistudio.bravova.ui.kit.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Qué hacer si un producto se agota mientras se prepara el pedido */
enum class SubstitutionPref(val raw: String, val title: String, val detail: String) {
    SIMILAR("similar", "Cambiar por similar", "Mismo tipo, igual o menor precio"),
    CALL("call", "Llamarme", "El preparador te consulta antes"),
    NONE("none", "No cambiar", "Se quita y se descuenta del total");

    companion object {
        const val KEY = "sustitucion"
        fun named(raw: String?) = entries.firstOrNull { it.raw == raw } ?: SIMILAR
    }
}

/** Lo que se quitó del carrito, para "Deshacer" durante 5 s */
private class Removed(val label: String, val amounts: Map<String, Double>, val notes: Map<String, String>)

/**
 * Carrito en hoja (solo la tienda activa: cada tienda se paga aparte). Tocar un producto abre su
 * ficha; cada uno puede llevar una nota para quien prepara. "Continuar" lleva a confirmar.
 */
@Composable
fun CartScreen() {
    val app = LocalApp.current
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val dismiss = LocalDismiss.current
    val scope = rememberCoroutineScope()
    val lines = app.cart.lines(app.store)
    var undo by remember { mutableStateOf<Removed?>(null) }

    val remove = { removed: List<CartLine>, label: String ->
        val item = Removed(label, removed.associate { it.product.sku to it.amount }, removed.filter { it.note.isNotEmpty() }.associate { it.product.sku to it.note })
        removed.forEach { app.cart.set(it.product.sku, 0.0) }
        app.haptics.play(HapticEvent.REMOVE_FROM_CART)
        undo = item
        scope.launch {
            delay(5_000)
            if (undo === item) undo = null
        }
    }

    Screen(
        "Carrito de ${app.store.profile.shortName}", background = LocalPalette.current.groupedBackground,
        actions = {
            if (lines.isNotEmpty()) {
                ToolbarIcon(Icons.Outlined.IosShare, "Compartir carrito") { share(context, shareText(app.store, lines)) }
                TextAction("Vaciar", color = Color(0xFFFF3B30)) { remove(lines, "Todo el carrito") }
            }
        },
        bottomBar = {
            if (lines.isNotEmpty()) {
                BottomActionBar {
                    ProminentButton("Continuar", Modifier.fillMaxWidth()) { navigator?.push { CheckoutScreen() } }
                }
            }
        },
    ) { padding ->
        if (lines.isEmpty()) {
            EmptyState(
                Icons.Outlined.ShoppingCart, "Tu carrito está vacío", "Añade productos desde Inicio, el Catálogo o Bravo IA.",
                Modifier.padding(padding),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    ProminentButton("Ver catálogo") { dismiss?.invoke(); app.tab = AppTab.CATALOG }
                    OtherStoreNotice()
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.m, bottom = Space.l)) {
                item("otra") { Box(Modifier.padding(horizontal = Space.l)) { OtherStoreNotice() } }
                item("lineas") {
                    GroupSection(
                        Modifier.padding(top = Space.s),
                        footer = if (app.cart.hasWeighed(app.store)) "Lo que se vende por libra se pesa al preparar: el total puede variar un poco." else null,
                    ) {
                        lines.forEachIndexed { i, line ->
                            if (i > 0) RowDivider(inset = 84.dp)
                            SwipeToRemove(line.product.sku, onRemove = { remove(listOf(line), line.product.name) }) {
                                CartRow(line, open = { navigator?.push { ProductDetailScreen(line.product) } },
                                    editNote = { navigator?.push { NoteEditorScreen(line.product) } })
                            }
                        }
                    }
                }
                item("sustitucion") {
                    val pref = SubstitutionPref.named(app.prefs.string(SubstitutionPref.KEY))
                    GroupSection(Modifier.padding(top = Space.xl)) {
                        GroupRow("Si algo se agota", icon = Icons.Outlined.SwapVert, value = pref.title, chevron = true,
                            onClick = { navigator?.push { SubstitutionScreen() } })
                    }
                }
                item("totales") {
                    val subtotal = app.cart.subtotal(app.store)
                    val bravo = app.store == StoreMode.BRAVO
                    GroupSection(
                        Modifier.padding(top = Space.xl),
                        footer = "Los precios son los del catálogo de la app y pueden variar en tienda." +
                            if (bravo) " Bravísimo Club da 1 punto por cada RD$100; los acredita la caja." else "",
                    ) {
                        ValueRow("Artículos", "${app.cart.itemCount(app.store)}")
                        RowDivider()
                        ValueRow("Subtotal", (if (app.cart.hasWeighed(app.store)) "≈ " else "") + Money.rd(subtotal), bold = true)
                        if (bravo) {
                            RowDivider()
                            ValueRow("Bravísima estimados", "${subtotal / 100} pts", icon = Icons.Outlined.CreditCard)
                        }
                    }
                }
            }
        }
        UndoBanner(undo, Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding() + Space.s)) { item ->
            item.amounts.forEach { (sku, amount) -> app.cart.set(sku, amount) }
            item.notes.forEach { (sku, note) -> app.cart.setNote(sku, note) }
            app.haptics.play(HapticEvent.LIGHT)
            undo = null
        }
    }
}

/** "Tienes 3 artículos en El Arca": cambia de tienda sin cerrar el carrito */
@Composable
private fun OtherStoreNotice() {
    val app = LocalApp.current
    val (other, count) = app.cart.otherStoreWithItems(app.store) ?: return
    TintedButton(
        "Tienes $count ${if (count == 1) "artículo" else "artículos"} en ${other.profile.shortName}. Ver ese carrito",
        icon = Icons.Outlined.SwapHoriz, color = other.storeAccent,
    ) { app.switchStore(other) }
}

/** Deslizar a la izquierda quita el producto (con "Deshacer") */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeToRemove(key: String, onRemove: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        if (state.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onRemove()
            state.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }
    SwipeToDismissBox(
        state, enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(Color(0xFFFF3B30)).padding(horizontal = Space.xl), contentAlignment = Alignment.CenterEnd) {
                Icon(Icons.Outlined.Delete, "Quitar", tint = Color.White)
            }
        },
    ) { Box(Modifier.background(LocalPalette.current.cell)) { content() } }
}

/** Fila del carrito: foto y nombre abren la ficha; debajo, la nota para quien prepara */
@Composable
private fun CartRow(line: CartLine, open: () -> Unit, editNote: () -> Unit) {
    val palette = LocalPalette.current
    val price = if (line.sale == SaleUnit.POUND) "≈ ${Money.rd(line.total)} · ${line.amountText}" else Money.rd(line.total)
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.pressable(label = "Abrir la ficha del producto", onClick = open),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProductThumb(line.product, Modifier.size(56.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(line.product.name, style = Type.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(price, style = Type.subheadline.copy(fontWeight = FontWeight.Bold), color = palette.label)
                }
            }
            Row(
                Modifier.padding(start = 68.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = editNote)
                    .semantics { contentDescription = if (line.note.isEmpty()) "Añadir nota para quien prepara" else "Nota: ${line.note}" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (line.note.isEmpty()) Icons.Outlined.AddComment else Icons.AutoMirrored.Outlined.Comment, null,
                    tint = if (line.note.isEmpty()) accent else palette.secondaryLabel, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(line.note.ifEmpty { "Añadir nota" }, style = Type.caption, color = if (line.note.isEmpty()) accent else palette.secondaryLabel, maxLines = 2)
            }
        }
        Spacer(Modifier.width(4.dp))
        QuantityControl(line.product.sku, compact = true)
    }
}

/** "Quitaste: Arroz · Deshacer", en cápsula de vidrio sobre la barra de abajo */
@Composable
private fun UndoBanner(item: Removed?, modifier: Modifier, onUndo: (Removed) -> Unit) {
    var shown by remember { mutableStateOf(item) }
    if (item != null) shown = item
    AnimatedVisibility(
        item != null, modifier,
        enter = slideInVertically(Motion.smooth()) { it } + fadeIn(),
        exit = slideOutVertically(Motion.smooth()) { it } + fadeOut(),
    ) {
        val current = shown ?: return@AnimatedVisibility
        Row(
            Modifier.padding(horizontal = Space.l).fillMaxWidth().glassCapsule().padding(start = Space.l, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Quitaste: ${current.label}", style = Type.subheadline, color = LocalPalette.current.label, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextAction("Deshacer", bold = true) { onUndo(current) }
        }
    }
}

/** Texto para WhatsApp: la lista y un enlace que abre el carrito en BravoVa (sin datos personales) */
private fun shareText(store: StoreMode, lines: List<CartLine>): String {
    val shared = SharedCart.fromLines(lines)
    val items = lines.map { "• ${it.title} – ${Money.rd(it.total)}" }
    val link = listOf("", "Ábrelo en BravoVa: ${shared.webUrl}")
    return (listOf("🛒 Carrito de ${store.profile.shortName}") + items + "Total: ${Money.rd(lines.sumOf { it.total })}" + link).joinToString("\n")
}

/** "Si algo se agota": elige qué hace quien prepara */
@Composable
private fun SubstitutionScreen() {
    val app = LocalApp.current
    var pref by remember { mutableStateOf(SubstitutionPref.named(app.prefs.string(SubstitutionPref.KEY))) }
    Screen("Si algo se agota", background = LocalPalette.current.groupedBackground) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = padding.calculateTopPadding() + Space.l)) {
            GroupSection {
                SubstitutionPref.entries.forEachIndexed { i, p ->
                    if (i > 0) RowDivider()
                    ChoiceRow(p.title, p == pref, subtitle = p.detail) {
                        pref = p
                        app.prefs.setString(SubstitutionPref.KEY, p.raw)
                    }
                }
            }
        }
    }
}

private val noteIdeas = mapOf(
    "Frutas y vegetales" to listOf("Maduros", "Verdes", "Para hoy", "Para la semana", "Pequeños", "Grandes"),
    "Víveres" to listOf("Maduros", "Verdes", "Pequeños", "Grandes", "Para hervir"),
    "Pollo y aves" to listOf("Sin piel", "En trozos", "En filete", "Con hueso", "Para guisar"),
    "Pescados y mariscos" to listOf("Limpio", "En filete", "Sin espinas", "Entero"),
    "Embutidos" to listOf("En lonjas finas", "En lonjas gruesas", "En un pedazo"),
    "Lácteos" to listOf("En lonjas finas", "En un pedazo", "Fecha de vencimiento lejana"),
)
private val generalIdeas = listOf("Fecha de vencimiento lejana", "Empaque en buen estado")

/** Nota para quien prepara ("maduros", "sin grasa"), con ideas según el pasillo */
@Composable
fun NoteEditorScreen(product: Product) {
    val app = LocalApp.current
    val navigator = LocalNavigator.current
    val palette = LocalPalette.current
    var text by remember { mutableStateOf(app.cart.note(product.sku)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (text.isEmpty()) runCatching { focus.requestFocus() } }
    val ideas = noteIdeas[product.category] ?: generalIdeas
    // Añade la idea al final, separada por coma, sin repetirla
    val append = { idea: String ->
        if (!text.contains(idea, ignoreCase = true)) {
            val base = text.trim()
            text = (if (base.isEmpty()) idea else "$base, ${idea.lowercase()}").take(Cart.NOTE_LIMIT)
        }
    }
    Screen(
        "Nota", background = LocalPalette.current.groupedBackground,
        actions = {
            TextAction("Listo", bold = true) {
                app.cart.setNote(product.sku, text)
                app.haptics.play(HapticEvent.ADD_TO_CART)
                navigator?.pop()
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = padding.calculateTopPadding() + Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.xl),
        ) {
            GroupSection {
                Row(Modifier.padding(Space.m), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    ProductThumb(product, Modifier.size(48.dp))
                    Text(product.name, style = Type.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.label, maxLines = 2)
                }
            }
            GroupSection(header = "Para quien prepara tu pedido", footer = "${text.length}/${Cart.NOTE_LIMIT} · Va junto a este producto en tu pedido.") {
                FieldRow(text, { text = it.take(Cart.NOTE_LIMIT) }, "Ej.: maduros, para hoy", Modifier.focusRequester(focus), minLines = 2, maxLines = 4)
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Space.l, end = Space.l, bottom = Space.m),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    items(ideas) { idea -> TintedButton(idea) { append(idea) } }
                }
            }
            if (app.cart.note(product.sku).isNotEmpty()) {
                GroupSection {
                    GroupRow("Quitar la nota", titleColor = Color(0xFFFF3B30), onClick = {
                        app.cart.setNote(product.sku, "")
                        navigator?.pop()
                    })
                }
            }
        }
    }
}

/** Carrito que alguien te compartió: se ve antes de sumarlo al tuyo */
@Composable
fun IncomingCartScreen(shared: SharedCart) {
    val app = LocalApp.current
    val dismiss = LocalDismiss.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val lines = remember(shared) { shared.lines() }
    val total = lines.sumOf { it.total }
    Screen(
        "Carrito compartido", background = LocalPalette.current.groupedBackground,
        bottomBar = {
            if (lines.isNotEmpty()) {
                BottomActionBar {
                    ProminentButton("Añadir al carrito · ${Money.rd(total)}", Modifier.fillMaxWidth(), icon = Icons.Rounded.AddShoppingCart) {
                        app.receive(shared)
                        app.haptics.play(HapticEvent.BULK_ADD)
                        dismiss?.invoke()
                        // Una hoja a la vez: el carrito sube cuando esta termina de bajar
                        scope.launch {
                            delay(450)
                            app.showCart = true
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (lines.isEmpty()) {
            EmptyState(Icons.Outlined.RemoveShoppingCart, "Nada para añadir", "Los productos de este carrito ya no están en el catálogo.", Modifier.padding(padding))
            return@Screen
        }
        val shop = StoreMode.owning(lines.first().product.sku)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l)) {
            item {
                GroupSection(
                    header = "${lines.size} ${if (lines.size == 1) "producto" else "productos"} de ${shop.profile.shortName}",
                    footer = "Se suman a lo que ya tengas en el carrito, con los precios de hoy.",
                ) {
                    lines.forEachIndexed { i, line ->
                        if (i > 0) RowDivider(inset = 76.dp)
                        Row(Modifier.padding(horizontal = Space.l, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                            ProductThumb(line.product, Modifier.size(48.dp))
                            Text(line.title, style = Type.subheadline, color = palette.label, maxLines = 2, modifier = Modifier.weight(1f))
                            Text(Money.rd(line.total), style = Type.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.label)
                        }
                    }
                }
            }
        }
    }
}
