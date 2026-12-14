package com.aistudio.bravova.ui

import androidx.compose.ui.platform.LocalDensity
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.HeartBroken
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ShoppingCart
import com.aistudio.bravova.ui.kit.GlassMenu
import com.aistudio.bravova.ui.kit.GlassMenuItem
import com.aistudio.bravova.ui.kit.GlassMenuDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.ProductPhotos
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.domain.folded
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.domain.unitText
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Money
import com.aistudio.bravova.ui.kit.Motion
import com.aistudio.bravova.ui.kit.Radius
import com.aistudio.bravova.ui.kit.SectionIcon
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.easter.Easter
import com.aistudio.bravova.ui.kit.colorFromHex
import com.aistudio.bravova.ui.kit.glassCapsule
import com.aistudio.bravova.ui.kit.logo
import com.aistudio.bravova.ui.kit.logoSize
import com.aistudio.bravova.ui.kit.pressable
import com.aistudio.bravova.ui.kit.surface
import kotlin.math.roundToInt

/** Color de la tienda activa (el tema lo pone como color principal) */
internal val accent: Color @Composable get() = MaterialTheme.colorScheme.primary

// MARK: Foto

/**
 * Foto del producto sin fondo, recortada y centrada (ProductPhotos). Si no hay foto o falla, el
 * ícono del pasillo sobre un tono suave (sin inventar fotos). Mientras carga: mancha suave y quieta.
 * Las fotos oficiales traen fondo blanco: van en una tarjeta clara redondeada (también en modo oscuro).
 */
@Composable
fun ProductThumb(product: Product, modifier: Modifier = Modifier, url: String? = Catalog.shared.photoUrl(product)) {
    val app = LocalApp.current
    val context = LocalContext.current
    val tint = colorFromHex(product.colorHex) ?: Color.Gray
    var state by remember(url, app.dataSaver) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
    val failed = url == null || state is AsyncImagePainter.State.Error
    Box(
        modifier.semantics { },
        contentAlignment = Alignment.Center,
    ) {
        when {
            failed -> {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(Radius.small)).background(tint.copy(alpha = 0.10f)))
                Icon(SectionIcon.icon(product.artType), null, tint = tint, modifier = Modifier.size(28.dp))
            }
            state !is AsyncImagePainter.State.Success ->
                Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(tint.copy(alpha = 0.14f), Color.Transparent))))
        }
        if (url != null) {
            val request = remember(url, app.dataSaver) { ProductPhotos.request(context, url, app.dataSaver) }
            AsyncImage(
                model = request, imageLoader = ProductPhotos.loader, contentDescription = null,
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(), onState = { state = it },
            )
        }
    }
}

// MARK: Cantidad y favoritos

/**
 * "+" para añadir; con cantidad, "− n +" en cápsula de vidrio. Lo que se vende por peso va de ½
 * en ½ lb. Vibración: firme al sumar, apagada al quitar.
 */
@Composable
fun QuantityControl(sku: String, compact: Boolean = false) {
    val app = LocalApp.current
    val sale = Catalog.shared.product(sku)?.saleUnit ?: SaleUnit.PIECE
    val qty = app.cart.quantity(sku)
    val weighed = sale == SaleUnit.POUND
    val change = { steps: Int ->
        app.cart.step(sku, steps)
        app.haptics.play(if (steps > 0) HapticEvent.ADD_TO_CART else HapticEvent.REMOVE_FROM_CART)
    }
    AnimatedContent(
        targetState = qty == 0.0,
        transitionSpec = { (fadeIn(Motion.snappy()) + scaleIn(Motion.snappy(), 0.8f)) togetherWith (fadeOut(Motion.fade()) + scaleOut(Motion.fade(), 0.8f)) },
        label = "cantidad",
    ) { empty ->
        if (empty) {
            val side = if (compact) 30.dp else 40.dp
            Box(
                Modifier.size(side).clip(CircleShape).background(accent)
                    .clickable(role = Role.Button) { change(1) }
                    .semantics { contentDescription = if (weighed) "Añadir media libra al carrito" else "Añadir al carrito" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(if (compact) 18.dp else 22.dp)) }
        } else {
            val last = qty <= sale.step
            Row(
                Modifier.glassCapsule().padding(horizontal = if (compact) 2.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 4.dp),
            ) {
                StepIcon(
                    if (last) Icons.Outlined.Delete else Icons.Rounded.Remove,
                    if (last) "Quitar del carrito" else if (weighed) "Media libra menos" else "Quitar uno", compact,
                ) { change(-1) }
                AnimatedContent(qty, label = "num", transitionSpec = {
                    val up = targetState > initialState
                    (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith (slideOutVertically { if (up) -it else it } + fadeOut())
                }) { q ->
                    // En las tarjetas pequeñas solo la cifra: "Por libra" ya se lee arriba
                    Text(
                        if (compact) sale.number(q) else sale.format(q), style = Type.subheadline.copy(fontWeight = FontWeight.Bold),
                        color = LocalPalette.current.label, maxLines = 1, modifier = Modifier.widthIn(min = 16.dp),
                    )
                }
                StepIcon(Icons.Rounded.Add, if (weighed) "Media libra más" else "Añadir uno", compact, enabled = qty < sale.maximum) { change(1) }
            }
        }
    }
}

@Composable
private fun StepIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, compact: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(if (compact) 30.dp else 40.dp).clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(icon, label = "icono") { i ->
            Icon(i, null, tint = if (enabled) accent else accent.copy(alpha = 0.35f), modifier = Modifier.size(if (compact) 17.dp else 20.dp))
        }
    }
}

/** Corazón de favorito para poner sobre una foto; late una vez al marcarlo */
@Composable
fun FavoriteButton(sku: String, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val on = app.favorites.contains(sku)
    val beat by animateFloatAsState(if (on) 1f else 0f, Motion.bouncy(), label = "latido")
    Box(
        // Círculo sólido con sombra suave: se distingue sobre cualquier foto, clara u oscura
        modifier.size(32.dp).shadow(3.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.06f), spotColor = Color.Black.copy(alpha = 0.16f))
            .clip(CircleShape).background(LocalPalette.current.cell)
            .clickable(role = Role.Button) {
                app.favorites.toggle(sku)
                if (!on) app.haptics.play(HapticEvent.FAVORITE)
            }
            .semantics { contentDescription = if (on) "Quitar de favoritos" else "Agregar a favoritos" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null,
            tint = if (on) Color(0xFFFF3B30) else LocalPalette.current.secondaryLabel,
            modifier = Modifier.size(17.dp).graphicsLayer { val s = 1f + 0.25f * beat * (1f - beat) * 4f; scaleX = s; scaleY = s },
        )
    }
}

// MARK: Tarjetas y filas

/** Tarjeta vertical de producto (carruseles de Inicio): foto grande y texto legible, como en la app oficial */
@Composable
fun ProductCard(product: Product) {
    val app = LocalApp.current
    var quick by remember { mutableStateOf(false) }
    Column(Modifier.width(170.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(
            Modifier.pressable(onLongClick = { quick = true }) { app.open(product) },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(170.dp, 150.dp)) {
                ProductThumb(product, Modifier.fillMaxSize())
                FavoriteButton(product.sku, Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            Text(product.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = LocalPalette.current.label,
                maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
            Text(product.unitText, style = Type.subheadline, color = LocalPalette.current.secondaryLabel, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(Money.rd(product.price), style = Type.headline.copy(fontWeight = FontWeight.Bold), color = LocalPalette.current.label,
                maxLines = 1, modifier = Modifier.weight(1f))
            QuantityControl(product.sku, compact = true)
        }
    }
    if (quick) QuickView(product) { quick = false }
}

/** Fila con foto, nombre, unidad y precio */
@Composable
fun ProductRow(product: Product, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ProductThumb(product, Modifier.size(64.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(product.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = palette.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(product.unitText, style = Type.subheadline, color = palette.secondaryLabel)
            Text(Money.rd(product.price), style = Type.body.copy(fontWeight = FontWeight.Bold), color = palette.label)
        }
    }
}

/** Fila que abre la ficha, con su control de cantidad a la derecha */
@Composable
fun TappableProductRow(product: Product, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    var quick by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ProductRow(product, Modifier.weight(1f).pressable(onLongClick = { quick = true }) { app.open(product) })
        QuantityControl(product.sku, compact = true)
    }
    if (quick) QuickView(product) { quick = false }
}

/**
 * Vista rápida al mantener presionado (el menú contextual de iOS): vista previa y las acciones
 * Agregar, Favorito, Compartir y Ver ficha.
 */
@Composable
fun QuickView(product: Product, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.panel)).background(palette.background).padding(Space.l),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ProductThumb(product, Modifier.fillMaxWidth().height(200.dp))
                Text(product.name, style = Type.headline, color = palette.label, maxLines = 2)
                Row {
                    Text(product.unitText, style = Type.body, color = palette.secondaryLabel, modifier = Modifier.weight(1f))
                    Text(Money.rd(product.price), style = Type.headline, color = palette.label)
                }
                product.unitPriceText?.let { Text(it, style = Type.footnote, color = palette.secondaryLabel) }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.small)).background(palette.background)) {
                val fav = app.favorites.contains(product.sku)
                QuickAction("Agregar al carrito", Icons.Outlined.AddShoppingCart) {
                    app.cart.step(product.sku, 1); app.haptics.play(HapticEvent.ADD_TO_CART); onDismiss()
                }
                QuickAction(if (fav) "Quitar de favoritos" else "Agregar a favoritos", if (fav) Icons.Outlined.HeartBroken else Icons.Outlined.FavoriteBorder) {
                    app.favorites.toggle(product.sku); onDismiss()
                }
                QuickAction("Compartir", Icons.Outlined.IosShare) { share(context, product.shareText); onDismiss() }
                QuickAction("Ver ficha", Icons.AutoMirrored.Outlined.Article, last = true) { onDismiss(); app.open(product) }
            }
        }
    }
}

@Composable
private fun QuickAction(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, last: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = Space.l, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = Type.body, color = palette.label, modifier = Modifier.weight(1f))
        Icon(icon, null, tint = palette.label, modifier = Modifier.size(20.dp))
    }
    if (!last) Box(Modifier.fillMaxWidth().height(with(LocalDensity.current) { 1.toDp() }).background(palette.separator))
}

/** Abre el menú de compartir del sistema (WhatsApp y demás) */
fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

// MARK: Carrusel y encabezados

/** Carrusel horizontal que se detiene alineado a una tarjeta */
@Composable
fun <T> Carousel(items: List<T>, key: (T) -> Any, spacing: Dp = Space.m, cell: @Composable (T) -> Unit) {
    val state = rememberLazyListState()
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = Space.l),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        flingBehavior = rememberSnapFlingBehavior(state),
    ) {
        items(items, key = key) { cell(it) }
    }
}

/** Encabezado de sección: barra del color de la tienda, título y subtítulo opcional */
@Composable
fun SectionHeader(title: String, subtitle: String? = null, count: Int? = null, trailing: @Composable () -> Unit = {}) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.l), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Box(Modifier.size(4.dp, 18.dp).clip(RoundedCornerShape(50))
                    .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.85f), accent))))
                Text(title, style = Type.title3.copy(fontWeight = FontWeight.Bold), color = palette.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).semantics { heading() })
                if (count != null) Text("$count", style = Type.subheadline, color = palette.secondaryLabel)
            }
            if (subtitle != null) Text(subtitle, style = Type.subheadline, color = palette.secondaryLabel, modifier = Modifier.padding(start = 12.dp))
        }
        trailing()
    }
}

/** Carrusel con título ("Lo de siempre", "Vistos hace poco") */
@Composable
fun ProductRail(title: String, subtitle: String, items: List<Product>) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SectionHeader(title, subtitle)
        Carousel(items, key = { it.sku }) { ProductCard(it) }
    }
}

// MARK: Carrito y tienda en las barras

/** Botón del carrito de la barra superior, con el número de artículos */
@Composable
fun CartToolbarButton() {
    val app = LocalApp.current
    val count = app.cart.itemCount(app.store)
    Row(
        Modifier.height(44.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button) { app.showCart = true }
            .padding(horizontal = 10.dp).semantics(mergeDescendants = true) { contentDescription = "Carrito, $count artículos" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(if (count > 0) Icons.Rounded.ShoppingCart else Icons.Outlined.ShoppingCart, null, tint = accent, modifier = Modifier.size(22.dp))
        AnimatedVisibility(count > 0) {
            AnimatedContent(count, label = "carrito") { n -> Text("$n", style = Type.subheadline.copy(fontWeight = FontWeight.Bold), color = accent) }
        }
    }
}

/**
 * Barra flotante "Ver carrito" sobre Inicio y Catálogo: aparece en cuanto el carrito de la tienda
 * tiene algo, con cuántos artículos y cuánto va, a un toque de pagar.
 */
@Composable
fun CartSummaryBar() {
    val app = LocalApp.current
    val count = app.cart.itemCount(app.store)
    val total = app.cart.subtotal(app.store)
    AnimatedVisibility(
        count > 0,
        enter = slideInVertically(Motion.smooth()) { it } + fadeIn(),
        exit = slideOutVertically(Motion.smooth()) { it } + fadeOut(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(bottom = Space.s).height(52.dp)
                .shadow(14.dp, RoundedCornerShape(50), ambientColor = accent, spotColor = accent)
                .clip(RoundedCornerShape(50)).background(accent)
                .pressable(label = "Ver carrito") { app.showCart = true }
                .padding(horizontal = Space.xl)
                .semantics(mergeDescendants = true) { contentDescription = "Ver carrito, $count artículos, ${Money.rd(total)}" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            val white = Type.headline.copy(color = Color.White)
            Icon(Icons.Rounded.ShoppingCart, null, tint = Color.White)
            Text("$count", style = white, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f)).padding(horizontal = 8.dp, vertical = 2.dp))
            Text("Ver carrito", style = white, modifier = Modifier.weight(1f))
            Text(Money.rd(total), style = white)
        }
    }
}

/** Logo de la tienda (sin burbuja de vidrio) que abre el selector de tienda */
@Composable
fun StoreMenuButton() {
    val app = LocalApp.current
    var open by remember { mutableStateOf(false) }
    Box {
        AnimatedContent(app.store, label = "logo", transitionSpec = { fadeIn(Motion.fade()) togetherWith fadeOut(Motion.fade()) }) { store ->
            Image(
                painterResource(store.logo), null,
                modifier = Modifier.padding(start = 10.dp).size(store.logoSize)
                    .clickable(role = Role.Button, onClickLabel = "Cambiar de tienda") { open = true; Easter.logoTapped() }
                    .semantics { contentDescription = "Tienda actual: ${store.title}. Cambiar de tienda" },
            )
        }
        GlassMenu(open, { open = false }, checks = true) {
            StoreMode.entries.forEach { mode ->
                GlassMenuItem(
                    mode.title, { app.switchStore(mode) }, subtitle = mode.subtitle, checked = mode == app.store,
                    trailing = { Image(painterResource(mode.logo), null, modifier = Modifier.size(mode.logoSize.width * 0.5f, mode.logoSize.height * 0.5f)) },
                )
            }
        }
    }
}

// MARK: Precios comparables

/** Texto para compartir por WhatsApp u otra app (solo datos del catálogo) */
val Product.shareText: String
    get() = "$name (${if (saleUnit == SaleUnit.POUND) "por libra" else unit}) – ${Money.rd(price)} en BravoVa"

private val unitPattern = Regex("""^(?:(\d+)\s*[x×]\s*)?(\d+(?:\.\d+)?)\s*([a-z][a-z\s.]*)$""")
private val fluidOzCategories = setOf(
    "Aceites y vinagres", "Agua y refrescos", "Bodega (Vinos 3X2)",
    "Jugos", "Salsa y aderezos", "Higiene caninos", "Higiene felinos",
)
private val liquidHints = listOf(
    "aceite", "agua", "jugo", "nectar", "refresco", "malt", "vino", "vinagre",
    "shampoo", "champu", "acondicionador", "colonia", "locion", "salsa", "aderezo",
    "ketchup", "sirop", "caldo", "leche", "bebida", "cerveza", "sidra", "miel",
)

/** Cantidad comparable (en libras o litros) a partir de la unidad del catálogo ("2.2 Lb", "2kg", "500 Ml") */
val Product.comparable: Pair<Double, String>?
    get() {
        val m = unitPattern.matchEntire(unit.lowercase().replace(",", ".").trim()) ?: return null
        val count = m.groupValues[1].takeIf { it.isNotEmpty() }?.toDoubleOrNull() ?: 1.0
        val qty = m.groupValues[2].toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        if (count <= 0) return null
        val a = count * qty
        val u = m.groupValues[3].replace(".", " ").trim().replace(Regex("\\s+"), " ")
        return when (u) {
            "lb", "lbs", "libra", "libras" -> a to "lb"
            "kg", "kilo", "kilos" -> a * 2.2046 to "lb"
            "gr", "g", "grs", "gramo", "gramos" -> a / 453.6 to "lb"
            "l", "lt", "lts", "litro", "litros" -> a to "l"
            "ml", "cc" -> a / 1000 to "l"
            "fl oz", "oz fl", "floz" -> a / 33.814 to "l"
            "oz", "onza", "onzas" -> {
                val foldedName = name.folded
                val isFluid = category in fluidOzCategories || liquidHints.any { it in foldedName }
                if (isFluid) a / 33.814 to "l" else a / 16 to "lb"
            }
            else -> null
        }
    }

/** "RD$45 por libra" o "por litro". Nil si la unidad no trae cantidad. */
val Product.unitPriceText: String?
    get() {
        val (per, kind) = comparable ?: return null
        val label = if (kind == "lb") "libra" else "litro"
        return "${Money.rd((price / per).roundToInt())} por $label"
    }
