package com.aistudio.bravova.expressive.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.app.AppState
import com.aistudio.bravova.domain.CatalogSection
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.saleUnit

/** Pasillo abierto en Catálogo (Inicio también lo abre desde el carrusel) */
object CatalogNav {
    var section by mutableStateOf<CatalogSection?>(null)
        private set

    fun open(s: CatalogSection?) { section = s }
}

/** Filtros del pasillo: cada uno es su condición (un mapa, sin cadena de if) */
private enum class Filter(val label: String) { ALL("Todo"), BRAND("Marca propia"), POUND("Por libra"), FAVORITES("Favoritos") }

private val filters: Map<Filter, (Product, AppState) -> Boolean> = mapOf(
    Filter.ALL to { _, _ -> true },
    Filter.BRAND to { p, _ -> p.isBravo },
    Filter.POUND to { p, _ -> p.saleUnit == SaleUnit.POUND },
    Filter.FAVORITES to { p, app -> app.favorites.contains(p.sku) },
)

/** Íconos de los pasillos que trae el catálogo; los que no estén usan uno general */
private val sectionShapes = listOf(MaterialShapes.Cookie4Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Pill, MaterialShapes.Gem, MaterialShapes.Flower, MaterialShapes.Arch)

@Composable
fun CatalogScreen() {
    AnimatedContent(CatalogNav.section, label = "pasillo") { section ->
        if (section == null) SectionList() else SectionProducts(section)
    }
}

@Composable
private fun SectionList() {
    val app = LocalApp.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val sections = Catalog.shared.sections(app.store)
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { MediumFlexibleTopAppBar(title = { Text("Catálogo") }, subtitle = { Text("${sections.size} pasillos") }, scrollBehavior = scroll) },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp)) {
            item { StoreSwitch(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 8.dp)) }
            items(sections.withIndex().toList(), key = { it.value.id }) { (i, section) ->
                val count = Catalog.shared.products(section.id, app.store).size
                ListItem(
                    headlineContent = { Text(section.name, style = MaterialTheme.typography.titleMedium) },
                    supportingContent = { Text("$count productos") },
                    leadingContent = {
                        ShapedIcon(
                            Icons.Rounded.Category, sectionShapes[i % sectionShapes.size],
                            MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    },
                    trailingContent = { Icon(Icons.Rounded.ChevronRight, null) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.padding(horizontal = 4.dp).then(
                        Modifier.clickableRow { CatalogNav.open(section) },
                    ),
                )
            }
        }
    }
}

@Composable
private fun SectionProducts(section: CatalogSection) {
    val app = LocalApp.current
    var filter by rememberSaveable(section.id) { mutableStateOf(Filter.ALL) }
    BackHandler { CatalogNav.open(null) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val all = Catalog.shared.products(section.id, app.store)
    val test = filters.getValue(filter)
    val shown = all.filter { test(it, app) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(section.name) },
                subtitle = { Text("${shown.size} de ${all.size} productos") },
                navigationIcon = { IconButton(onClick = { CatalogNav.open(null) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") } },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(start = Gutter, end = Gutter, top = padding.calculateTopPadding() + 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ConnectedChoice(Filter.entries, filter, { it.label }, { filter = it }, Modifier.fillMaxWidth())
            }
            if (shown.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(Icons.Rounded.FilterAltOff, "Nada con este filtro", "Prueba con «Todo» para ver el pasillo completo.")
                }
            }
            items(shown, key = { it.sku }) { ProductCard(it, app::open, Modifier.fillMaxWidth()) }
        }
    }
}

private fun Modifier.clickableRow(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)
