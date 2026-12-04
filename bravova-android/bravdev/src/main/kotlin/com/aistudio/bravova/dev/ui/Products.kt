package com.aistudio.bravova.dev.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.dev.domain.Shop
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.folded
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.ui.kit.Brand
import com.aistudio.bravova.ui.kit.Money

/** Los productos del catálogo, por tienda, con búsqueda y filtro de los que tienen cambios */
@Composable
fun ProductsScreen(openSku: String?) {
    val store = LocalStore.current
    val palette = LocalDevPalette.current
    val unlocked = LocalUnlocked.current
    var shop by rememberSaveable { mutableStateOf(Shop.BRAVO) }
    var query by rememberSaveable { mutableStateOf("") }
    var onlyEdited by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Product?>(null) }

    // Capturas del CI: --es sku BRV-001 abre la ficha de ese producto
    LaunchedEffect(openSku) {
        openSku?.let(store.catalog::base)?.let { product ->
            shop = if (product.isBravo) Shop.BRAVO else Shop.ARCA
            editing = product
        }
    }

    val draft = store.draft
    val rows = remember(shop, query, onlyEdited, draft) {
        val words = query.folded.split(' ').filter { it.isNotEmpty() }
        store.catalog.products(shop).filter { p ->
            val text = "${store.current(p).name} ${p.sku} ${p.category}".folded
            words.all { it in text } && (!onlyEdited || store.hasPatch(p.sku))
        }
    }

    FormScreen(
        title = "Productos",
        trailing = { FilterToggle(onlyEdited) { onlyEdited = it } },
    ) {
        item(key = "buscar") { SearchField(query) { query = it } }
        item(key = "tienda") {
            Box(Modifier.padding(top = 14.dp)) { Segmented(Shop.entries, shop, { it.shortName }) { shop = it } }
        }
        item(key = "conteo") {
            SectionCaption("${rows.size} productos", Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp))
        }
        itemsIndexed(rows, key = { _, p -> p.sku }) { index, product ->
            val first = index == 0
            val last = index == rows.lastIndex
            val shape = RoundedCornerShape(
                topStart = if (first) CELL_RADIUS else 0.dp, topEnd = if (first) CELL_RADIUS else 0.dp,
                bottomStart = if (last) CELL_RADIUS else 0.dp, bottomEnd = if (last) CELL_RADIUS else 0.dp,
            )
            Column(Modifier.fillMaxWidth().clip(shape).background(palette.cell)) {
                if (!first) HorizontalDivider(Modifier.padding(start = 84.dp), 0.5.dp, palette.separator)
                ProductRow(product) { editing = product }
            }
        }
        if (rows.isEmpty()) {
            item(key = "vacio") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    Footer(if (onlyEdited) "No hay productos con cambios en ${shop.shortName}." else "Nada coincide con «$query».")
                }
            }
        }
    }

    // El candado tapa la app, pero la hoja va en su propia ventana: mientras está bloqueada no se muestra
    editing?.takeIf { unlocked }?.let { ProductEditor(it) { editing = null } }
}

/** Fila: foto, nombre, SKU y pasillo, precio (con el anterior tachado si cambió) y estado */
@Composable
private fun ProductRow(product: Product, onClick: () -> Unit) {
    val store = LocalStore.current
    val palette = LocalDevPalette.current
    val current = store.current(product)
    val hidden = store.isHidden(product.sku)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProductPhoto(product.sku, 52.dp, Modifier.alpha(if (hidden) 0.4f else 1f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(current.name, color = palette.label.copy(alpha = if (hidden) 0.5f else 1f), fontSize = 15.sp,
                fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${product.sku} · ${product.category}", color = palette.secondaryLabel, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val tags = rows(
                row(hidden) { Tag("Oculto", palette.secondaryLabel, Icons.Outlined.VisibilityOff) },
                row(current.badge.isNotEmpty()) { Tag(current.badge, Brand.bravoRed) },
                row(current.saleUnit == SaleUnit.POUND) { Tag("Por libra", palette.secondaryLabel, Icons.Outlined.Scale) },
                row(store.isEdited(product.sku)) { Tag("Sin publicar", Pending, Icons.Filled.Circle) },
            )
            if (tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { tags.forEach { it() } }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(Money.rd(current.price), color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Default)
            if (current.price != product.price) {
                Text(Money.rd(product.price), color = palette.secondaryLabel, fontSize = 12.sp, textDecoration = TextDecoration.LineThrough)
            }
        }
    }
}

/** Buscador en cápsula gris: nombre, SKU o pasillo, sin importar tildes */
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val palette = LocalDevPalette.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).background(palette.fill).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.Search, null, tint = palette.secondaryLabel, modifier = Modifier.size(20.dp))
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            modifier = Modifier.weight(1f).semantics { contentDescription = "Buscar productos" },
            textStyle = TextStyle(color = palette.label, fontSize = 17.sp, fontFamily = Inter),
            cursorBrush = SolidColor(Brand.bravoRed),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) Text("Nombre, SKU o pasillo", color = palette.secondaryLabel, fontSize = 17.sp)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            Icon(
                Icons.Filled.Cancel, "Borrar la búsqueda", tint = palette.tertiaryLabel,
                modifier = Modifier.size(18.dp).clip(CircleShape).clickable { onChange("") },
            )
        }
    }
}

/** "Solo con cambios": botón redondo que se pinta de rojo cuando está activo */
@Composable
private fun FilterToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalDevPalette.current
    Box(
        Modifier.size(48.dp).then(if (on) Modifier.clip(CircleShape).background(Brand.bravoRed) else Modifier.glass(CircleShape))
            .clickable { onChange(!on) }
            .semantics {
                contentDescription = "Solo con cambios"
                stateDescription = if (on) "Activado" else "Desactivado"
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.FilterList, null, tint = if (on) Color.White else Brand.bravoRed, modifier = Modifier.size(24.dp))
    }
}
