package com.aistudio.bravova.expressive.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.ProductPhotos
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.domain.unitText
import com.aistudio.bravova.ui.kit.Money

/** Margen lateral de todas las pantallas */
val Gutter = 16.dp

/** Foto de estudio del producto; sin foto, su color con la inicial (nunca un hueco vacío) */
@Composable
fun ProductImage(product: Product, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val context = LocalContext.current
    val url = Catalog.shared.photoUrl(product)
    val fallback: @Composable () -> Unit = { ProductPlaceholder(product) }
    Box(modifier.clip(MaterialTheme.shapes.large).background(Color.White), contentAlignment = Alignment.Center) {
        if (url == null) {
            fallback()
        } else {
            SubcomposeAsyncImage(
                model = ProductPhotos.request(context, url, app.dataSaver),
                imageLoader = ProductPhotos.loader,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(8.dp),
                error = { fallback() },
            )
        }
    }
}

@Composable
private fun ProductPlaceholder(product: Product) {
    val tint = runCatching { Color(android.graphics.Color.parseColor(product.colorHex)) }.getOrDefault(MaterialTheme.colorScheme.primary)
    Box(Modifier.fillMaxSize().background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Text(product.name.take(1), style = MaterialTheme.typography.displaySmall, color = tint)
    }
}

/**
 * Tarjeta del catálogo: patrón familiar (foto, nombre, precio) con contraste alto. El botón de
 * agregar es grande y contenido; si ya está en el carrito, se vuelve el control de cantidad.
 */
@Composable
fun ProductCard(product: Product, onOpen: (Product) -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = { onOpen(product) },
        modifier = modifier.width(168.dp),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(10.dp)) {
            ProductImage(product, Modifier.fillMaxWidth().aspectRatio(1f))
            Spacer(Modifier.height(8.dp))
            Text(
                product.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(product.unitText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Money.rd(product.price), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                CartControl(product, compact = true)
            }
        }
    }
}

/** Agregar o, si ya está en el carrito, − cantidad + (en su unidad: piezas o libras) */
@Composable
fun CartControl(product: Product, compact: Boolean = false) {
    val app = LocalApp.current
    val qty = app.cart.quantity(product.sku)
    AnimatedContent(qty > 0, label = "control") { inCart ->
        if (inCart) {
            QuantityStepper(
                text = product.saleUnit.format(qty),
                onMinus = { app.cart.step(product.sku, -1); app.haptics.play(HapticEvent.REMOVE_FROM_CART) },
                onPlus = { app.cart.step(product.sku, 1); app.haptics.play(HapticEvent.ADD_TO_CART) },
                compact = compact,
            )
        } else {
            FilledIconButton(
                onClick = { app.cart.step(product.sku, 1); app.haptics.play(HapticEvent.ADD_TO_CART) },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(if (compact) 40.dp else 48.dp).semantics { contentDescription = "Agregar ${product.name}" },
            ) { Icon(Icons.Rounded.Add, null) }
        }
    }
}

@Composable
fun QuantityStepper(text: String, onMinus: () -> Unit, onPlus: () -> Unit, compact: Boolean = false) {
    val side = if (compact) 36.dp else 48.dp
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.animateContentSize()) {
            FilledTonalIconButton(onClick = onMinus, modifier = Modifier.size(side), shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Remove, "Quitar uno")
            }
            Text(
                text, style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(horizontal = 6.dp),
            )
            FilledTonalIconButton(onClick = onPlus, modifier = Modifier.size(side), shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Add, "Agregar uno")
            }
        }
    }
}

/**
 * Grupo de botones conectados (Expressive): las opciones se tocan entre sí y la elegida cambia de
 * forma. Reemplaza a los chips sueltos y a los segmentos clásicos.
 */
@Composable
fun <T> ConnectedChoice(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector)? = null,
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, option ->
            val shapes = when (i) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { onSelect(option) },
                shapes = shapes,
                modifier = Modifier.weight(1f),
            ) {
                icon?.let { Icon(it(option), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
                Text(label(option), maxLines = 1)
            }
        }
    }
}

/** Bravo / El Arca, como grupo conectado */
@Composable
fun StoreSwitch(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    ConnectedChoice(StoreMode.entries, app.store, { it.profile.shortName }, app::switchStore, modifier)
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = Gutter), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        action?.invoke()
    }
}

/** Ícono dentro de una forma expresiva (galleta, flor, trébol…) para dar personalidad a una sección */
@Composable
fun ShapedIcon(icon: ImageVector, shape: androidx.graphics.shapes.RoundedPolygon, container: Color, content: Color, size: androidx.compose.ui.unit.Dp = 48.dp) {
    Box(Modifier.size(size).clip(shape.toShape()).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = content, modifier = Modifier.size(size * 0.5f))
    }
}

/** Pantalla vacía: forma expresiva, título y qué hacer (nunca solo "No hay nada") */
@Composable
fun EmptyState(icon: ImageVector, title: String, message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ShapedIcon(icon, MaterialShapes.Cookie9Sided, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, 96.dp)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        action?.let { Spacer(Modifier.height(16.dp)); it() }
    }
}

/** Filas agrupadas con contención clara (fondo propio, esquinas grandes): Cuenta, pago, ajustes */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier.fillMaxWidth().padding(horizontal = Gutter),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) { Column(Modifier.padding(vertical = 4.dp)) { content() } }
}

/** "≈ " cuando hay algo que se pesa en tienda y el total puede variar un poco */
fun approx(weighed: Boolean): String = if (weighed) "≈ " else ""

/** Texto de la unidad para un control de cantidad grande */
fun Product.amountLabel(amount: Double): String = if (saleUnit == SaleUnit.POUND) saleUnit.format(amount) else "${saleUnit.format(amount)} ud."

val ContentPadding = PaddingValues(horizontal = Gutter)
