package com.aistudio.bravova.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.ui.kit.EmptyState
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LargeTitle
import com.aistudio.bravova.ui.kit.LocalNavigator
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.RowDivider
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.SectionIcon
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.plus

/** Catálogo: los pasillos de la tienda activa con cuántos productos tiene cada uno, y la búsqueda. */
@Composable
fun CatalogScreen() {
    val app = LocalApp.current
    val search = rememberSearchState()
    val list = rememberLazyListState()
    // El título pequeño de la barra aparece cuando el grande sale de la pantalla (como en iOS)
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val catalog = Catalog.shared

    Screen(
        "Catálogo", showTitle = scrolled || search.active, background = LocalPalette.current.groupedBackground,
        leading = { StoreMenuButton() },
        actions = { CartToolbarButton() },
        accessory = { SearchField(search, app.store.profile.searchPrompt) },
        bottomBar = { if (!search.active) CartSummaryBar() },
    ) { padding ->
        if (catalog.products(app.store).isEmpty()) {
            EmptyState(Icons.Outlined.ReportProblem, "Catálogo no disponible", "No se pudieron cargar los productos.", Modifier.padding(padding))
            return@Screen
        }
        SearchHost(search, padding) {
            val navigator = LocalNavigator.current
            val sections = catalog.sections(app.store)
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = padding.plus(bottom = Space.l)) {
                item("titulo") { LargeTitle("Catálogo") }
                item("pasillos") {
                    GroupSection {
                        sections.forEachIndexed { i, section ->
                            if (i > 0) RowDivider(inset = 52.dp)
                            GroupRow(
                                section.name, icon = SectionIcon.icon(section.iconType),
                                value = "${catalog.products(section.id, app.store).size}", chevron = true,
                                onClick = { navigator?.push { SectionProductsScreen(section.id, section.name) } },
                            )
                        }
                    }
                }
            }
        }
    }
}
