package com.aistudio.bravova.expressive.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.domain.Dates
import com.aistudio.bravova.domain.OrderProgress
import com.aistudio.bravova.domain.SavedAddress
import com.aistudio.bravova.domain.ShoppingList
import com.aistudio.bravova.ui.kit.Money

/** Diálogos que abre el menú flotante de Cuenta */
private enum class AccountDialog { NEW_LIST, NEW_ADDRESS }

private val appearances = listOf("system", "light", "dark")
private val appearanceLabels = mapOf("system" to "Sistema", "light" to "Claro", "dark" to "Oscuro")
private val appearanceIcons = mapOf("system" to Icons.Rounded.PhoneAndroid, "light" to Icons.Rounded.LightMode, "dark" to Icons.Rounded.DarkMode)

@Composable
fun AccountScreen() {
    val app = LocalApp.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var menu by rememberSaveable { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf<AccountDialog?>(null) }
    var openList by remember { mutableStateOf<ShoppingList?>(null) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Cuenta") },
                subtitle = { Text(app.auth.user?.name ?: "Modo invitado") },
                scrollBehavior = scroll,
            )
        },
        // Menú flotante (Expressive): el botón se transforma en una X y despliega las acciones
        floatingActionButton = {
            FloatingActionButtonMenu(
                expanded = menu,
                button = {
                    ToggleFloatingActionButton(checked = menu, onCheckedChange = { menu = it }) {
                        Icon(if (menu) Icons.Rounded.Close else Icons.Rounded.Add, "Acciones")
                    }
                },
            ) {
                FloatingActionButtonMenuItem(onClick = { menu = false; dialog = AccountDialog.NEW_LIST }, text = { Text("Nueva lista") }, icon = { Icon(Icons.AutoMirrored.Rounded.ListAlt, null) })
                FloatingActionButtonMenuItem(onClick = { menu = false; dialog = AccountDialog.NEW_ADDRESS }, text = { Text("Nueva dirección") }, icon = { Icon(Icons.Rounded.AddLocationAlt, null) })
                app.lastOrder?.let { order ->
                    FloatingActionButtonMenuItem(
                        onClick = { menu = false; app.reorder(order); app.showCart = true },
                        text = { Text("Repetir último pedido") }, icon = { Icon(Icons.Rounded.Replay, null) },
                    )
                }
            }
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { SignInCard() }
            item { OrdersGroup() }
            item { FavoritesRow() }
            item { ListsGroup(onOpen = { openList = it }) }
            item { AddressesGroup() }
            item { SettingsGroup() }
        }
    }
    when (dialog) {
        AccountDialog.NEW_LIST -> TextDialog("Nueva lista", "Nombre", onDismiss = { dialog = null }) { app.lists.create(it); dialog = null }
        AccountDialog.NEW_ADDRESS -> AddressDialog(onDismiss = { dialog = null })
        null -> Unit
    }
    openList?.let { list -> ListDialog(list.id, onDismiss = { openList = null }) }
}

@Composable
private fun SignInCard() {
    val app = LocalApp.current
    Group {
        ListItem(
            headlineContent = { Text(app.auth.user?.email ?: "Compras como invitado") },
            supportingContent = {
                Text(
                    if (app.auth.isConfigured) "Inicia sesión para tener tus pedidos y puntos en todos tus teléfonos."
                    else "El inicio de sesión llega cuando esta versión se registre en Firebase. Tus pedidos se guardan en este teléfono.",
                )
            },
            leadingContent = { ShapedIcon(Icons.Rounded.Person, MaterialShapes.Ghostish, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@Composable
private fun OrdersGroup() {
    val app = LocalApp.current
    val orders = app.orders.orders
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Mis pedidos", subtitle = if (orders.isEmpty()) "Todavía no hay pedidos" else "${orders.size} en este teléfono")
        if (orders.isEmpty()) return@Column
        Group {
            orders.take(10).forEach { order ->
                val track = OrderProgress(order)
                ListItem(
                    headlineContent = { Text("${order.id} · ${Money.rd(order.total)}") },
                    supportingContent = { Text("${Dates.full(order.date)} · ${track.title(track.stage())} · ${order.itemCount} artículos") },
                    trailingContent = {
                        IconButton(onClick = { app.reorder(order); app.showCart = true }) { Icon(Icons.Rounded.Replay, "Repetir pedido") }
                    },
                    modifier = Modifier.clickable { app.trackingOrder = order },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun FavoritesRow() {
    val app = LocalApp.current
    val products = app.favorites.skus.mapNotNull { Catalog.shared.product(it) }
    if (products.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Favoritos")
        LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(products, key = { it.sku }) { ProductCard(it, app::open) }
        }
    }
}

@Composable
private fun ListsGroup(onOpen: (ShoppingList) -> Unit) {
    val app = LocalApp.current
    val lists = app.lists.lists
    if (lists.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Listas de compra")
        Group {
            lists.forEach { list ->
                ListItem(
                    headlineContent = { Text(list.name) },
                    supportingContent = { Text("${list.items.size} productos · ${Money.rd(list.total)}") },
                    leadingContent = { Icon(Icons.AutoMirrored.Rounded.ListAlt, null) },
                    modifier = Modifier.clickable { onOpen(list) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun AddressesGroup() {
    val app = LocalApp.current
    val all = app.addresses.all
    if (all.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Direcciones")
        Group {
            all.forEach { a ->
                ListItem(
                    headlineContent = { Text(a.title) },
                    supportingContent = { Text(a.text) },
                    leadingContent = { Icon(Icons.Rounded.Place, null) },
                    trailingContent = { IconButton(onClick = { app.addresses.remove(a.id) }) { Icon(Icons.Rounded.Delete, "Borrar dirección") } },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun SettingsGroup() {
    val app = LocalApp.current
    val settings = LocalExpressiveSettings.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Ajustes")
        ConnectedChoice(
            appearances, app.appearance, { appearanceLabels.getValue(it) }, app::changeAppearance,
            Modifier.fillMaxWidth().padding(horizontal = Gutter), icon = { appearanceIcons.getValue(it) },
        )
        Group {
            SwitchRow(Icons.Rounded.Animation, "Reducir movimiento", "Animaciones suaves en vez de los resortes expresivos", settings.reducedMotion, settings::changeReducedMotion)
            SwitchRow(Icons.Rounded.Vibration, "Vibraciones", null, app.hapticsOn) { app.changeHaptics(it); if (it) app.haptics.play(HapticEvent.ADD_TO_CART) }
            SwitchRow(Icons.Rounded.DataSaverOn, "Ahorro de datos", "No descarga fotos nuevas", app.dataSaver, app::changeDataSaver)
            SwitchRow(Icons.Rounded.Notifications, "Avisos del pedido", null, app.orderNotices, app::changeOrderNotices)
        }
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, null) },
        trailingContent = { Switch(checked, onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun TextDialog(title: String, label: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it.take(40) }, singleLine = true, label = { Text(label) }) },
        confirmButton = { TextButton(onClick = { onSave(text.trim()) }, enabled = text.isNotBlank()) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun AddressDialog(onDismiss: () -> Unit) {
    val app = LocalApp.current
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva dirección") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(30) }, singleLine = true, label = { Text("Nombre (Casa, Trabajo)") })
                OutlinedTextField(text, { text = it.take(160) }, label = { Text("Dirección") })
                OutlinedTextField(reference, { reference = it.take(120) }, label = { Text("Referencia") })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                app.addresses.upsert(SavedAddress(name = name.trim(), text = text.trim(), reference = reference.trim()))
                onDismiss()
            }, enabled = text.isNotBlank()) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun ListDialog(listId: String, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val list = app.lists.list(listId) ?: return onDismiss()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(list.name) },
        text = {
            LazyColumn {
                items(list.products, key = { it.product.sku }) { line ->
                    ListItem(
                        headlineContent = { Text(line.title, maxLines = 2) },
                        supportingContent = { Text(Money.rd(line.total)) },
                        trailingContent = { IconButton(onClick = { app.lists.remove(line.product.sku, list.id) }) { Icon(Icons.Rounded.Delete, "Quitar") } },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                list.products.forEach { app.cart.add(it.product.sku, it.amount) }
                app.haptics.play(HapticEvent.BULK_ADD)
                onDismiss()
                app.showCart = true
            }, enabled = list.products.isNotEmpty()) { Text("Agregar todo al carrito") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { app.lists.delete(list.id); onDismiss() }) { Text("Borrar lista") }
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
        },
    )
}
