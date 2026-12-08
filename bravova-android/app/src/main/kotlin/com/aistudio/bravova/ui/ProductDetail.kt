package com.aistudio.bravova.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.OpenInFull
import com.aistudio.bravova.ui.kit.GlassMenu
import com.aistudio.bravova.ui.kit.GlassMenuItem
import com.aistudio.bravova.ui.kit.GlassMenuDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.Nutrition
import com.aistudio.bravova.adapters.NutritionFacts
import com.aistudio.bravova.app.AppTab
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.folded
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.domain.unitText
import com.aistudio.bravova.ui.kit.AccentSwitch
import com.aistudio.bravova.ui.kit.Brand
import com.aistudio.bravova.ui.kit.GlassButton
import com.aistudio.bravova.ui.kit.LocalDismiss
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Money
import com.aistudio.bravova.ui.kit.Motion
import com.aistudio.bravova.ui.kit.ProminentButton
import com.aistudio.bravova.ui.kit.Radius
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.ToolbarIcon
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.colorFromHex
import com.aistudio.bravova.ui.kit.glass
import com.aistudio.bravova.ui.kit.pressable
import com.aistudio.bravova.ui.kit.surface
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Ficha de producto en hoja: foto, precio, descripción real (descripciones.json) y cantidad. */
@Composable
fun ProductDetailScreen(product: Product) {
    val app = LocalApp.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val dismiss = LocalDismiss.current
    var zoom by remember(product.sku) { mutableStateOf(false) }
    val photos = remember(product.sku) { Catalog.shared.photoUrls(product).ifEmpty { listOf<String?>(null) } }
    val pager = rememberPagerState(pageCount = { photos.size })
    val info = Catalog.shared.description(product.sku)
    val fav = app.favorites.contains(product.sku)

    Screen(
        "",
        actions = {
            ToolbarIcon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (fav) "Quitar de favoritos" else "Agregar a favoritos") {
                app.favorites.toggle(product.sku)
                if (!fav) app.haptics.play(HapticEvent.FAVORITE)
            }
            ToolbarIcon(Icons.Outlined.IosShare, "Compartir") { share(context, product.shareText) }
        },
        bottomBar = { PurchaseBar(product) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + Space.l)
                .padding(horizontal = Space.l),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Escenario suave con el color del producto detrás de la foto (se apaga antes del borde)
            val stage = colorFromHex(product.colorHex) ?: accent
            Box(
                Modifier.fillMaxWidth().height(240.dp)
                    .background(Brush.radialGradient(listOf(stage.copy(alpha = 0.16f), Color.Transparent), radius = 330f))
                    .pressable(label = "Ampliar foto") { zoom = true },
            ) {
                // Carrusel: la principal y las demás de la ficha oficial (atrás, etiqueta…), con puntitos
                // Con varias fotos, franja libre abajo: los puntitos van debajo de la tarjeta, sin tapar la foto
                val dotsRoom = if (photos.size > 1) 18.dp else 0.dp
                HorizontalPager(pager, Modifier.fillMaxSize().padding(bottom = dotsRoom)) { page -> ProductThumb(product, Modifier.fillMaxSize(), url = photos[page]) }
                if (photos.size > 1) PagerDots(photos.size, pager.currentPage, Modifier.align(Alignment.BottomCenter))
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(10.dp).size(32.dp).background(palette.fill, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.OpenInFull, null, tint = palette.label, modifier = Modifier.size(15.dp)) }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (product.badge.isNotBlank()) {
                    Text(product.badge, style = Type.caption.copy(fontWeight = FontWeight.Bold), color = accent)
                }
                Text(product.name, style = Type.title2, color = palette.label)
                Text("${product.unitText} · ${product.category}", style = Type.subheadline, color = palette.secondaryLabel)
                Text(Money.rd(product.price), style = Type.title, color = palette.label, modifier = Modifier.padding(top = 4.dp))
                when {
                    product.saleUnit == SaleUnit.POUND -> IconLine(Icons.Outlined.Scale, "Lo pides de ½ en ½ lb. Se pesa al preparar tu pedido.")
                    product.unitPriceText != null -> Text(product.unitPriceText!!, style = Type.subheadline, color = palette.secondaryLabel)
                }
            }

            CheaperOption(product)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.NotificationsActive, null, tint = palette.label, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(Space.m))
                Text("Avísame si baja de precio", style = Type.body, color = palette.label, modifier = Modifier.weight(1f))
                AccentSwitch(app.priceAlerts.isWatching(product.sku), { app.priceAlerts.toggle(product) }, "Avísame si baja de precio")
            }

            if (info != null) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(info.summary, style = Type.body, color = palette.label)
                    info.highlights.forEach { h ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = accent.copy(alpha = 0.8f), modifier = Modifier.padding(top = 1.dp).size(18.dp))
                            Spacer(Modifier.width(Space.s))
                            Text(h, style = Type.subheadline, color = palette.label)
                        }
                    }
                    if (info.tip.isNotBlank()) {
                        Box(Modifier.fillMaxWidth().surface(Radius.small).padding(12.dp)) { IconLine(Icons.Outlined.Lightbulb, info.tip) }
                    }
                }
            }

            NutritionCard(product)
            SaveToListMenu(product.sku)
            GlassButton("Preguntar a Bravo IA", Modifier.fillMaxWidth(), icon = Icons.Rounded.AutoAwesome) {
                dismiss?.invoke()
                app.tab = AppTab.BRAVIA
            }
        }
    }
    if (zoom) PhotoZoom(product, photos[pager.currentPage]) { zoom = false }
}

@Composable
private fun IconLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = palette.secondaryLabel, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Spacer(Modifier.width(Space.s))
        Text(text, style = Type.subheadline, color = palette.secondaryLabel)
    }
}

/** Barra de compra desenfocada: "Añadir al carrito" o, con cantidad, "− n +" y lo que va costando */
@Composable
private fun PurchaseBar(product: Product) {
    val app = LocalApp.current
    val qty = app.cart.quantity(product.sku)
    val weighed = product.saleUnit == SaleUnit.POUND
    Box(Modifier.fillMaxWidth().glass(RectangleShape).padding(horizontal = Space.l, vertical = 10.dp)) {
        AnimatedContent(qty > 0, transitionSpec = { fadeIn(Motion.snappy()) togetherWith fadeOut(Motion.fade()) }, label = "compra") { inCart ->
            if (inCart) {
                Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
                    QuantityControl(product.sku)
                    Spacer(Modifier.weight(1f))
                    AnimatedContent(SaleUnit.total(product.price, app.cart.quantity(product.sku)), label = "total") { total ->
                        Text((if (weighed) "≈ " else "") + Money.rd(total), style = Type.headline, color = LocalPalette.current.label)
                    }
                }
            } else {
                ProminentButton(
                    if (weighed) "Añadir ½ lb al carrito" else "Añadir al carrito", Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.AddShoppingCart,
                ) {
                    app.cart.step(product.sku, 1)
                    app.haptics.play(HapticEvent.ADD_TO_CART)
                }
            }
        }
    }
}

/** Puntitos del carrusel: el de la foto actual, alargado y del color de la tienda */
@Composable
private fun PagerDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            val width by animateDpAsState(if (i == current) 18.dp else 6.dp, Motion.snappy(), label = "punto")
            Box(Modifier.height(6.dp).width(width).background(if (i == current) accent else palette.fill, CircleShape))
        }
    }
}

/** Foto a pantalla completa (la que se veía en el carrusel): pellizcar para acercar y doble toque */
@Composable
private fun PhotoZoom(product: Product, url: String?, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    var scale by remember { mutableFloatStateOf(1f) }
    val shown by animateFloatAsState(scale, Motion.smooth(), label = "zoom")
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(palette.background)) {
            ProductThumb(
                product,
                url = url,
                modifier = Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(1f).padding(Space.l)
                    .graphicsLayer { scaleX = shown; scaleY = shown }
                    .pointerInput(Unit) { detectTransformGestures { _, _, zoom, _ -> scale = (scale * zoom).coerceIn(1f, 4f) } }
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f }) },
            )
            Row(Modifier.fillMaxWidth().padding(top = 40.dp, start = 4.dp, end = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                ToolbarIcon(Icons.Rounded.Close, "Cerrar", onClick = onDismiss)
                Text(product.name, style = Type.headline, color = palette.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Otro producto del mismo pasillo que sale más barato por libra o litro (y se le parece por el nombre) */
@Composable
private fun CheaperOption(product: Product) {
    val app = LocalApp.current
    val palette = LocalPalette.current
    val (alt, saving) = remember(product.sku, app.store) { cheaperThan(product, Catalog.shared.products(app.store)) } ?: return
    Row(
        Modifier.fillMaxWidth().surface(Radius.small, tint = Brand.positive).pressable { app.open(alt) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProductThumb(alt, Modifier.size(48.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Opción más barata", style = Type.caption.copy(fontWeight = FontWeight.Bold), color = Brand.positive)
            Text(alt.name, style = Type.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${alt.unitPriceText.orEmpty()} · $saving% menos por unidad", style = Type.caption, color = palette.secondaryLabel)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = palette.tertiaryLabel)
    }
}

/** El más barato por libra o litro que comparte una palabra del nombre y ahorra al menos 5 % */
internal fun cheaperThan(product: Product, candidates: List<Product>): Pair<Product, Int>? {
    val (amount, kind) = product.comparable ?: return null
    val myPer = product.price / amount
    // Sin la marca (primera palabra en los nombres oficiales): «Bravo Aceite» no se parece a «Bravo Vinagre»
    val words = product.name.folded.split(" ").drop(1).filter { it.length > 3 }.toSet()
    val best = candidates.asSequence()
        .filter { it.sku != product.sku && it.category == product.category }
        .mapNotNull { p ->
            val (a, k) = p.comparable ?: return@mapNotNull null
            if (k != kind || words.none { it in p.name.folded.split(" ").drop(1) }) return@mapNotNull null
            p to p.price / a
        }
        .filter { it.second < myPer * 0.95 }
        .minByOrNull { it.second } ?: return null
    return best.first to ((1 - best.second / myPer) * 100).roundToInt()
}

/** Nutrición por 100 g de Open Food Facts, si la foto original del catálogo trae código de barras */
@Composable
private fun NutritionCard(product: Product) {
    val palette = LocalPalette.current
    var facts by remember(product.sku) { mutableStateOf<NutritionFacts?>(null) }
    LaunchedEffect(product.sku) { facts = Nutrition.facts(product) }
    val f = facts ?: return
    Column(Modifier.fillMaxWidth().surface(Radius.small).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Nutrición por 100 g", style = Type.headline, color = palette.label, modifier = Modifier.weight(1f))
            f.grade?.let { Text("Nutri-Score ${it.uppercase()}", style = Type.caption.copy(fontWeight = FontWeight.Bold), color = palette.secondaryLabel) }
        }
        f.rows.forEach { (name, value) ->
            Row {
                Text(name, style = Type.subheadline, color = palette.label, modifier = Modifier.weight(1f))
                Text(value, style = Type.subheadline, color = palette.secondaryLabel)
            }
        }
        Text("Referencia de Open Food Facts; puede variar según la marca.", style = Type.caption, color = palette.secondaryLabel)
    }
}

/** "Guardar en lista": menú con las listas del cliente y "Nueva lista" */
@Composable
fun SaveToListMenu(sku: String) {
    val app = LocalApp.current
    var open by remember { mutableStateOf(false) }
    var saved by remember(sku) { mutableStateOf<String?>(null) }
    val save = { id: String, name: String ->
        app.lists.add(sku, listId = id)
        saved = name
        open = false
        app.haptics.play(HapticEvent.SUCCESS)
    }
    Box {
        GlassButton(
            saved?.let { "Guardado en $it" } ?: "Guardar en lista", Modifier.fillMaxWidth(),
            icon = if (saved == null) Icons.AutoMirrored.Rounded.List else Icons.Rounded.Check,
        ) { open = true }
        GlassMenu(open, { open = false }) {
            app.lists.lists.forEach { list ->
                GlassMenuItem(list.name, { save(list.id, list.name) }, icon = Icons.AutoMirrored.Rounded.List)
            }
            if (app.lists.lists.isNotEmpty()) GlassMenuDivider()
            GlassMenuItem("Nueva lista", { val list = app.lists.create("Mi lista"); save(list.id, list.name) }, icon = Icons.Rounded.Add)
        }
    }
}
