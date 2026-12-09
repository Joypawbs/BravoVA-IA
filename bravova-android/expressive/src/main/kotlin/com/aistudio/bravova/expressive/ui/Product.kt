package com.aistudio.bravova.expressive.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.domain.Cart
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.domain.unitText
import com.aistudio.bravova.ui.kit.Money

@Composable
fun ProductSheet(product: Product) {
    val app = LocalApp.current
    val sku = product.sku
    val photos = Catalog.shared.photoUrls(product)
    val description = Catalog.shared.description(sku)
    val inCart = app.cart.quantity(sku)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Gutter).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PhotoPager(product, photos.size.coerceAtLeast(1))
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(product.name, style = MaterialTheme.typography.headlineSmall)
                Text(listOf(product.category, product.unitText).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconToggleButton(checked = app.favorites.contains(sku), onCheckedChange = { app.favorites.toggle(sku) }) {
                Icon(if (app.favorites.contains(sku)) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorito")
            }
            IconToggleButton(checked = app.priceAlerts.isWatching(sku), onCheckedChange = { app.priceAlerts.toggle(product) }) {
                Icon(if (app.priceAlerts.isWatching(sku)) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone, "Avisarme si baja de precio")
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Money.rd(product.price), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            if (product.saleUnit == SaleUnit.POUND) {
                Text(" por libra", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
            }
        }

        AddSplitButton(product)

        if (inCart > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("En tu carrito", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                CartControl(product)
            }
            NoteField(sku)
        }

        description?.let { d ->
            Text(d.summary, style = MaterialTheme.typography.bodyLarge)
            d.highlights.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
            if (d.tip.isNotBlank()) {
                Group(Modifier.padding(horizontal = 0.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.TipsAndUpdates, null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.size(12.dp))
                        Text(d.tip, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Fotos del producto: deslizar entre ellas; la que entra crece un poco (resorte del tema) */
@Composable
private fun PhotoPager(product: Product, count: Int) {
    val pager = rememberPagerState { count }
    HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(1.2f)) { page ->
        val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
        val scale = 1f - 0.12f * kotlin.math.abs(offset).coerceIn(0f, 1f)
        val url = Catalog.shared.photoUrls(product).getOrNull(page)
        val shown = url?.let { product.copy(imageUrl = it) } ?: product
        ProductImage(shown, Modifier.fillMaxWidth().aspectRatio(1.2f).graphicsLayer { scaleX = scale; scaleY = scale })
    }
}

/**
 * Botón dividido (Expressive): la acción principal grande a la izquierda ("Agregar al carrito") y
 * las otras en el menú de la derecha ("Agregar a una lista"). La flecha gira al abrir el menú.
 */
@Composable
private fun AddSplitButton(product: Product) {
    val app = LocalApp.current
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth()) {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.LeadingButton(
                    onClick = { app.cart.step(product.sku, 1); app.haptics.play(HapticEvent.ADD_TO_CART) },
                    modifier = Modifier.height(56.dp),
                ) {
                    Icon(Icons.Rounded.AddShoppingCart, null)
                    Spacer(Modifier.size(8.dp))
                    Text(if (product.saleUnit == SaleUnit.POUND) "Agregar ½ lb" else "Agregar al carrito", style = MaterialTheme.typography.titleMedium)
                }
            },
            trailingButton = {
                SplitButtonDefaults.TrailingButton(
                    checked = menu,
                    onCheckedChange = { menu = it },
                    modifier = Modifier.height(56.dp),
                ) {
                    val rotation = if (menu) 180f else 0f
                    Icon(Icons.Rounded.KeyboardArrowDown, "Más opciones", Modifier.graphicsLayer { rotationZ = rotation })
                }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    app.lists.lists.forEach { list ->
                        DropdownMenuItem(
                            text = { Text("Agregar a «${list.name}»") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                            onClick = { app.lists.add(product.sku, 1.0, list.id); menu = false },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Nueva lista con este producto") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                        onClick = { app.lists.create("Mi lista", mapOf(product.sku to 1.0)); menu = false },
                    )
                }
            },
        )
    }
}

/** Nota para quien prepara ("maduros", "sin grasa"), como en BravoVa */
@Composable
fun NoteField(sku: String) {
    val app = LocalApp.current
    var text by remember(sku) { mutableStateOf(app.cart.note(sku)) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(Cart.NOTE_LIMIT); app.cart.setNote(sku, text) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Nota para quien prepara") },
        placeholder = { Text("Ej.: maduros, sin grasa") },
        shape = MaterialTheme.shapes.large,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Normal),
    )
}
