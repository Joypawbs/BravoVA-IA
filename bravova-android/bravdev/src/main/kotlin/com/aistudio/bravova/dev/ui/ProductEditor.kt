package com.aistudio.bravova.dev.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.dev.domain.ProductForm
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.isPricedPerPound
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.domain.weighedByDefault
import com.aistudio.bravova.ui.kit.Brand
import com.aistudio.bravova.ui.kit.Money

/** Ficha para cambiar un producto. Los cambios van al borrador; se publican desde "Publicar". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductEditor(product: Product, onDismiss: () -> Unit) {
    val store = LocalStore.current
    val palette = LocalDevPalette.current
    val feedback = rememberFeedback()
    val current = store.current(product)
    var price by rememberSaveable(product.sku) { mutableStateOf(current.price.toString()) }
    var name by rememberSaveable(product.sku) { mutableStateOf(current.name) }
    var badge by rememberSaveable(product.sku) { mutableStateOf(current.badge) }
    var visible by rememberSaveable(product.sku) { mutableStateOf(!store.isHidden(product.sku)) }
    var byWeight by rememberSaveable(product.sku) { mutableStateOf(current.saleUnit == SaleUnit.POUND) }
    val priceValue = price.toIntOrNull() ?: 0
    val priceValid = priceValue in 1..1_000_000

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.background,
        dragHandle = null,
        // Como la hoja de iOS: empieza debajo de la hora, con esquinas grandes y la app atenuada detrás
        modifier = Modifier.statusBarsPadding().padding(top = 8.dp),
        shape = RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp),
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(Modifier.fillMaxSize().imePadding()) {
            // Barra de la hoja: Cancelar · nombre · Listo
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BarButton("Cancelar", onClick = onDismiss)
                Text(
                    name.ifEmpty { product.name }, color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                BarButton("Listo", bold = true, enabled = priceValid) {
                    store.update(product.sku, ProductForm(priceValue, name, badge, hidden = !visible, byWeight = byWeight))
                    feedback(true)
                    onDismiss()
                }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
                item(key = "cabecera") {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProductPhoto(product.sku, 84.dp, plain = true)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(product.sku, color = palette.secondaryLabel, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            Text(product.category, color = palette.label, fontSize = 15.sp)
                            Text(product.unit, color = palette.secondaryLabel, fontSize = 12.sp)
                        }
                    }
                }
                section(
                    key = "precio", header = "Precio",
                    footer = { if (!priceValid) Footer("El precio tiene que ser mayor que cero.", MaterialTheme.colorScheme.error) },
                    rows = rows(
                        row {
                            FieldRow(
                                value = price, onChange = { price = it.filter(Char::isDigit).take(7) }, placeholder = "Precio",
                                label = "Precio (RD$)", keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        },
                        row(priceValue != product.price) { LabeledRow("En el catálogo de la app", Money.rd(product.price)) },
                    ),
                )
                section(
                    key = "aspecto", header = "Cómo se ve",
                    rows = rows(
                        row { FieldRow(name, { name = it }, "Nombre", maxLines = 3) },
                        row { FieldRow(badge, { badge = it }, "Etiqueta (por ejemplo Oferta)") },
                        row(store.catalog.knownBadges.isNotEmpty()) { BadgeChips(store.catalog.knownBadges, badge) { badge = it } },
                    ),
                )
                // Solo lo que tiene precio por libra se puede pedir al peso
                if (product.isPricedPerPound) {
                    val usual = if (product.weighedByDefault) "por libra" else "por unidad"
                    section(
                        key = "libra",
                        footer = {
                            Footer(
                                (if (byWeight) "El cliente lo pide de ½ en ½ lb y se pesa al preparar." else "El cliente lo pide por unidades de 1 lb.") +
                                    " En su pasillo lo normal es $usual.",
                            )
                        },
                        rows = rows(row { ToggleRow("Se vende por libra", byWeight) { byWeight = it } }),
                    )
                }
                section(
                    key = "visible",
                    footer = {
                        Footer(
                            if (visible) "Los clientes lo ven y lo pueden pedir."
                            else "Oculto: no sale en el catálogo, la búsqueda ni Bravo IA. Los pedidos ya hechos lo conservan.",
                        )
                    },
                    rows = rows(row { ToggleRow("Mostrar en la tienda", visible) { visible = it } }),
                )
                if (store.hasPatch(product.sku)) {
                    section(
                        key = "volver",
                        rows = rows(row {
                            ButtonRow("Volver al catálogo de la app", destructive = true) {
                                store.reset(product.sku)
                                onDismiss()
                            }
                        }),
                    )
                }
            }
        }
    }
}

/** "Sin etiqueta" y las etiquetas que más usa el catálogo, para elegir de un toque */
@Composable
private fun BadgeChips(badges: List<String>, selected: String, onSelect: (String) -> Unit) {
    val palette = LocalDevPalette.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(listOf("") + badges) { value ->
            val on = selected == value
            val color = if (on) Brand.bravoRed else palette.secondaryLabel
            Box(
                Modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).clickable { onSelect(value) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(value.ifEmpty { "Sin etiqueta" }, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** Botón de texto de una barra (Cancelar, Listo) */
@Composable
fun BarButton(label: String, bold: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalDevPalette.current
    Box(
        Modifier.glass(CircleShape)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            label, fontSize = 17.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = if (enabled) Brand.bravoRed else palette.tertiaryLabel,
        )
    }
}
