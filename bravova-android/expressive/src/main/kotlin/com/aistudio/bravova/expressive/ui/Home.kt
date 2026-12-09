package com.aistudio.bravova.expressive.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.app.AppTab
import com.aistudio.bravova.domain.CatalogSection
import com.aistudio.bravova.domain.OrderProgress
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.ui.kit.Money

/** Secciones que salen en Inicio: las elegidas para Bravo; en El Arca, las primeras */
private fun homeSections(store: StoreMode): List<CatalogSection> {
    val all = Catalog.shared.sections(store)
    val picked = mapOf(StoreMode.BRAVO to Catalog.shared.homeBravoSections)[store]
    return picked?.mapNotNull { id -> all.firstOrNull { it.id == id } } ?: all.take(4)
}

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(app.focusSearch) {
        if (app.focusSearch) { focus.requestFocus(); app.focusSearch = false }
    }
    val store = app.store
    val count = app.cart.itemCount(store)

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(store.title) },
                subtitle = { Text(store.subtitle) },
                actions = {
                    IconButton(onClick = { app.showCart = true }) {
                        BadgedBox(badge = { if (count > 0) Badge { Text("$count") } }) { Icon(Icons.Rounded.ShoppingCart, "Carrito") }
                    }
                },
                scrollBehavior = scroll,
            )
        },
        // Acción clave grande, contenida y al alcance del pulgar (guía de Google): ver el carrito
        floatingActionButton = {
            AnimatedVisibility(count > 0, enter = scaleIn(), exit = scaleOut()) {
                ExtendedFloatingActionButton(
                    onClick = { app.showCart = true },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    icon = { Icon(Icons.Rounded.ShoppingCart, null) },
                    text = { Text("Ver carrito · ${approx(app.cart.hasWeighed(store))}${Money.rd(app.cart.subtotal(store))}", style = MaterialTheme.typography.titleMedium) },
                )
            }
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 104.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item {
                Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StoreSwitch(Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        placeholder = { Text(store.profile.searchPrompt) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Borrar") } },
                        singleLine = true,
                        shape = RoundedCornerShape(50),
                    )
                }
            }
            if (query.isNotBlank()) {
                val results = Catalog.shared.search(query, store).take(40)
                if (results.isEmpty()) item { EmptyState(Icons.Rounded.Search, "Sin resultados", "Prueba con otra palabra o pregúntale a Bravo IA.") }
                items(results, key = { "r" + it.sku }) { SearchRow(it) }
            } else {
                homeContent(app.notice?.takeIf { it.active && "${it.title}|${it.message}" != app.dismissedNotice })
            }
        }
    }
}

@Composable
private fun SearchRow(product: Product) {
    val app = LocalApp.current
    ListItem(
        headlineContent = { Text(product.name, maxLines = 2) },
        supportingContent = { Text(Money.rd(product.price), fontWeight = FontWeight.SemiBold) },
        leadingContent = { ProductImage(product, Modifier.size(56.dp)) },
        trailingContent = { CartControl(product, compact = true) },
        // Toque en la fila: abre la ficha
        modifier = Modifier.clickable { app.open(product) }.padding(horizontal = 4.dp),
        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

private fun androidx.compose.foundation.lazy.LazyListScope.homeContent(notice: com.aistudio.bravova.domain.RemoteContent.Notice?) {
    notice?.let { n -> item { NoticeCard(n) } }
    item { ActiveOrderCard() }
    item { SectionsCarousel() }
    item { ProductRow("Lo de siempre", "Lo que más pides") { it.usuals() } }
    item { ProductRow("Vistos hace poco", null) { it.recentProducts } }
    item { SectionRows() }
}

@Composable
private fun NoticeCard(notice: com.aistudio.bravova.domain.RemoteContent.Notice) {
    val app = LocalApp.current
    Card(
        Modifier.fillMaxWidth().padding(horizontal = Gutter),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(notice.title, style = MaterialTheme.typography.titleMedium)
                Text(notice.message, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = { app.dismissNotice("${notice.title}|${notice.message}") }) { Icon(Icons.Rounded.Close, "Cerrar aviso") }
        }
    }
}

/** "Tu pedido va en camino": progreso ondulado (Expressive) que avanza con el pedido */
@Composable
private fun ActiveOrderCard() {
    val app = LocalApp.current
    val order = app.activeOrder ?: return
    val track = OrderProgress(order)
    val stage = track.stage()
    Card(
        onClick = { app.trackingOrder = order },
        modifier = Modifier.fillMaxWidth().padding(horizontal = Gutter),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapedIcon(Icons.Rounded.LocalShipping, MaterialShapes.Sunny, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title(stage), style = MaterialTheme.typography.titleMedium)
                    Text("Pedido ${order.id} · ${Money.rd(order.total)}", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(12.dp))
            LinearWavyProgressIndicator(progress = { track.progress().toFloat() }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Carrusel de pasillos (Expressive): el del centro se ve grande y los de los lados se asoman */
@Composable
private fun SectionsCarousel() {
    val app = LocalApp.current
    val sections = homeSections(app.store)
    if (sections.isEmpty()) return
    Column {
        SectionHeader("Pasillos", subtitle = "Desliza para ver más")
        Spacer(Modifier.height(8.dp))
        val state = rememberCarouselState { sections.size }
        HorizontalMultiBrowseCarousel(
            state = state,
            preferredItemWidth = 220.dp,
            itemSpacing = 8.dp,
            contentPadding = PaddingValues(horizontal = Gutter),
            modifier = Modifier.fillMaxWidth().height(200.dp),
        ) { i: Int ->
            val section = sections[i]
            val cover = Catalog.shared.products(section.id, app.store).firstOrNull()
            Box(
                Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.extraLarge).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                cover?.let { ProductImage(it, Modifier.fillMaxSize()) }
                Box(
                    Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))),
                )
                androidx.compose.material3.TextButton(
                    onClick = { CatalogNav.open(section); app.tab = AppTab.CATALOG },
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                ) {
                    Text(
                        section.name, color = Color.White, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductRow(title: String, subtitle: String?, products: (com.aistudio.bravova.app.AppState) -> List<Product>) {
    val app = LocalApp.current
    val list = products(app)
    if (list.isEmpty()) return
    Column {
        SectionHeader(title, subtitle = subtitle)
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.sku }) { ProductCard(it, app::open) }
        }
    }
}

@Composable
private fun SectionRows() {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        homeSections(app.store).forEach { section ->
            val products = Catalog.shared.products(section.id, app.store).take(12)
            if (products.isEmpty()) return@forEach
            Column {
                SectionHeader(section.name, action = {
                    androidx.compose.material3.TextButton(onClick = { CatalogNav.open(section); app.tab = AppTab.CATALOG }) { Text("Ver todo") }
                })
                LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(products, key = { it.sku }) { ProductCard(it, app::open) }
                }
            }
        }
    }
}
