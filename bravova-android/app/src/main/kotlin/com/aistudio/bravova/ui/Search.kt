package com.aistudio.bravova.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.ui.easter.Easter
import com.aistudio.bravova.ui.kit.EmptyState
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.RowDivider
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.TextAction
import com.aistudio.bravova.ui.kit.TintedButton
import com.aistudio.bravova.ui.kit.Type

/** Lo escrito en el buscador y si el teclado está abierto */
@Stable
class SearchState {
    var query by mutableStateOf("")
    var focused by mutableStateOf(false)
    val focus = FocusRequester()
    val active: Boolean get() = focused || query.isNotEmpty()
}

@Composable
fun rememberSearchState(): SearchState = remember { SearchState() }

/** Campo de búsqueda redondeado con "Cancelar" a la derecha mientras se escribe (como en iOS) */
@Composable
fun SearchField(state: SearchState, prompt: String) {
    val palette = LocalPalette.current
    val focusManager = LocalFocusManager.current
    val app = LocalApp.current
    // Los huevos de pascua se activan escribiendo la palabra
    LaunchedEffect(state.query) { Easter.check(state.query) }
    Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.s, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(12.dp)).background(palette.fill).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = palette.secondaryLabel, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (state.query.isEmpty()) Text(prompt, style = Type.body, color = palette.secondaryLabel, maxLines = 1)
                BasicTextField(
                    state.query, { state.query = it },
                    singleLine = true,
                    textStyle = Type.body.copy(color = palette.label),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { app.searches.add(state.query); focusManager.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(state.focus).onFocusChanged { state.focused = it.isFocused }
                        .semantics { contentDescription = prompt },
                )
            }
            if (state.query.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Cancel, "Borrar búsqueda", tint = palette.tertiaryLabel,
                    modifier = Modifier.size(28.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button) { state.query = "" }.padding(5.dp),
                )
            }
        }
        AnimatedVisibility(state.active, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            TextAction("Cancelar", Modifier.padding(start = 4.dp)) {
                state.query = ""
                focusManager.clearFocus()
            }
        }
    }
}

/** Con texto: resultados. Con el teclado abierto: recientes y sugerencias. Si no: la pantalla. */
@Composable
fun SearchHost(state: SearchState, padding: PaddingValues, content: @Composable () -> Unit) {
    val mode = when {
        state.query.isNotBlank() -> 2
        state.focused -> 1
        else -> 0
    }
    Crossfade(mode, label = "buscar") { m ->
        when (m) {
            2 -> SearchResults(state.query, padding)
            1 -> SearchStart(state, padding)
            else -> content()
        }
    }
}

private val suggestions = mapOf(
    StoreMode.BRAVO to listOf("Arroz", "Pollo", "Leche", "Plátano", "Café", "Detergente", "Pan", "Huevos"),
    StoreMode.ARCA to listOf("Alimento para perro", "Arena", "Snacks", "Collar", "Gato", "Juguete"),
)

@Composable
private fun SearchStart(state: SearchState, padding: PaddingValues) {
    val app = LocalApp.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding() + Space.l, bottom = padding.calculateBottomPadding() + Space.l)) {
        if (app.searches.terms.isNotEmpty()) item {
            GroupSection(header = "Recientes", headerTrailing = { TextAction("Borrar") { app.searches.clear() } }) {
                app.searches.terms.forEachIndexed { i, term ->
                    if (i > 0) RowDivider()
                    GroupRow(term, icon = Icons.Outlined.History, onClick = { state.query = term })
                }
            }
            Spacer(Modifier.height(Space.xl))
        }
        item {
            GroupSection(header = "Sugerencias") {
                suggestions[app.store].orEmpty().forEachIndexed { i, s ->
                    if (i > 0) RowDivider()
                    GroupRow(s, icon = Icons.Outlined.Search, onClick = { state.query = s })
                }
            }
        }
    }
}

/** Orden de los resultados: la relevancia ya viene del catálogo; el precio se ordena aquí */
enum class SearchSort(val title: String, val apply: (List<Product>) -> List<Product>) {
    RELEVANCE("Relevancia", { it }),
    PRICE_UP("Menor precio", { list -> list.sortedBy { it.price } }),
    PRICE_DOWN("Mayor precio", { list -> list.sortedByDescending { it.price } }),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchResults(query: String, padding: PaddingValues) {
    val app = LocalApp.current
    val palette = LocalPalette.current
    var sort by rememberSaveable { mutableStateOf(SearchSort.RELEVANCE) }
    var section by rememberSaveable(query) { mutableStateOf<String?>(null) }
    var ownBrand by rememberSaveable { mutableStateOf(false) }
    val all = remember(query, app.store) { Catalog.shared.search(query, app.store) }
    // Lo buscado se guarda en recientes al salir de los resultados
    androidx.compose.runtime.DisposableEffect(query) { onDispose { app.searches.add(query) } }

    if (all.isEmpty()) {
        EmptyState(Icons.Outlined.SearchOff, "Sin resultados para “${query.trim()}”", "Revisa la ortografía o prueba otra búsqueda.",
            Modifier.padding(padding))
        return
    }
    val sections = all.map { it.category }.distinct().sorted()
    // El filtro de marca solo sale si cambia algo: hay de las dos en los resultados
    val brandFilter = app.store == StoreMode.BRAVO && all.any { it.isBravo } && !all.all { it.isBravo }
    val shown = sort.apply(all.filter { (section == null || it.category == section) && (!ownBrand || !brandFilter || it.isBravo) })

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + Space.l)) {
        stickyHeader {
            LazyRow(
                Modifier.fillMaxWidth().background(palette.background).padding(vertical = 6.dp),
                contentPadding = PaddingValues(horizontal = Space.l),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item {
                    var open by remember { mutableStateOf(false) }
                    Box {
                        TintedButton(sort.title, icon = Icons.Rounded.SwapVert, selected = false) { open = true }
                        DropdownMenu(open, { open = false }) {
                            SearchSort.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.title) },
                                    leadingIcon = { Box(Modifier.size(20.dp)) { if (s == sort) Icon(Icons.Rounded.Check, null, tint = accent) } },
                                    onClick = { sort = s; open = false },
                                )
                            }
                        }
                    }
                }
                if (brandFilter) item {
                    TintedButton("Marca Bravo", icon = if (ownBrand) Icons.Rounded.Check else Icons.Rounded.Star, selected = ownBrand) { ownBrand = !ownBrand }
                }
                if (sections.size > 1) items(sections) { s ->
                    TintedButton(s, selected = section == s) { section = if (section == s) null else s }
                }
                item { Text("${shown.size} resultados", style = Type.footnote, color = palette.secondaryLabel) }
            }
        }
        items(shown, key = { it.sku }) { TappableProductRow(it, Modifier.animateItem()) }
    }
}
