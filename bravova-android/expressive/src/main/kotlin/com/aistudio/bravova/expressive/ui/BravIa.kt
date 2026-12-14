package com.aistudio.bravova.expressive.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.app.BravIaModel
import com.aistudio.bravova.domain.ChatMessage
import com.aistudio.bravova.domain.Recipe
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.ui.kit.Money

/** Ideas para empezar, según la tienda */
private val starters = mapOf(
    com.aistudio.bravova.domain.StoreMode.BRAVO to listOf(
        "Desayuno para 4 personas con 1,500 pesos", "¿Cómo hago un sancocho?", "Picaderas para ver el juego", "Algo para la gripe",
    ),
    com.aistudio.bravova.domain.StoreMode.ARCA to listOf(
        "Alimento para un cachorro grande", "¿Qué le doy a un gato mayor?", "Juguetes para perro", "Cuidado de un pez betta",
    ),
)

@Composable
fun BravIaScreen(model: BravIaModel) {
    val app = LocalApp.current
    var input by rememberSaveable { mutableStateOf("") }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val send: (String) -> Unit = { text ->
        model.send(text, app.store)
        input = ""
    }
    // Pregunta que llega por enlace (bravova://bravia?q=…) o por el argumento de captura
    LaunchedEffect(app.braviaPrompt) {
        app.braviaPrompt?.let { q -> model.newConversation(); send(q); app.braviaPrompt = null }
    }
    LaunchedEffect(model.messages.size, model.messages.lastOrNull()?.text?.length) {
        if (model.messages.isNotEmpty()) list.animateScrollToItem(model.messages.lastIndex)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(app.store.profile.braviaTitle) },
                actions = {
                    IconButton(onClick = { showHistory = true }) { Icon(Icons.Rounded.History, "Conversaciones") }
                    IconButton(onClick = { model.newConversation() }) { Icon(Icons.Rounded.EditNote, "Conversación nueva") }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).imePadding()) {
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (model.messages.isEmpty()) item { Welcome(onPick = send) }
                items(model.messages, key = { it.id }) { message ->
                    if (message.fromUser) UserBubble(message) else AssistantReply(message, model)
                }
            }
            Composer(
                input, { input = it }, busy = model.isBusy,
                onSend = { send(input) }, onStop = model::stop,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            )
        }
    }
    if (showHistory) HistoryDialog(model, onDismiss = { showHistory = false })
}

@Composable
private fun Welcome(onPick: (String) -> Unit) {
    val app = LocalApp.current
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ShapedIcon(Icons.Rounded.AutoAwesome, MaterialShapes.Flower, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, 112.dp)
        Text("Pregúntame por recetas, productos o tu presupuesto.", style = MaterialTheme.typography.titleLarge)
        Text(app.store.profile.braviaPitch, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            starters.getValue(app.store).forEach { q -> SuggestionChip(onClick = { onPick(q) }, label = { Text(q) }) }
        }
    }
}

@Composable
private fun UserBubble(message: ChatMessage) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.widthIn(max = 300.dp),
        ) { Text(message.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
    }
}

@Composable
private fun AssistantReply(message: ChatMessage, model: BravIaModel) {
    val app = LocalApp.current
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Pensando: el indicador de Expressive cambia de forma mientras espera la primera palabra
        if (message.isStreaming && message.text.isBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(Modifier.size(40.dp))
                Spacer(Modifier.size(8.dp))
                Text("Pensando…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (message.text.isNotBlank()) Text(message.text, style = MaterialTheme.typography.bodyLarge)
        if (message.items.isNotEmpty()) ItemsCard(message)
        message.recipe?.let { RecipeCard(it) }
        message.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (!message.isStreaming) {
            Row {
                IconToggleButton(message.rating == 1, { model.rate(message.id, 1) }) { Icon(Icons.Rounded.ThumbUp, "Útil") }
                IconToggleButton(message.rating == -1, { model.rate(message.id, -1) }) { Icon(Icons.Rounded.ThumbDown, "No útil") }
                IconButton(onClick = { model.retry(message.id, app.store) }) { Icon(Icons.Rounded.Refresh, "Otra respuesta") }
            }
        }
    }
}

/** La compra que propone Bravo IA: cada producto con su foto, cantidad y precio, y "Agregar todo" */
@Composable
private fun ItemsCard(message: ChatMessage) {
    val app = LocalApp.current
    val rows = message.items.mapNotNull { item ->
        Catalog.shared.product(item.sku)?.let { product ->
            Triple(product, item, product.saleUnit.normalized(item.qty))
        }
    }
    val liveTotal = if (rows.isEmpty()) message.total else rows.sumOf { (p, _, amount) -> com.aistudio.bravova.domain.SaleUnit.total(p.price, amount) }
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        rows.forEach { (product, item, amount) ->
            ListItem(
                headlineContent = { Text(product.name, maxLines = 2) },
                supportingContent = { Text("${product.saleUnit.format(amount)} × ${Money.rd(product.price)}" + item.reason.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(), maxLines = 2) },
                leadingContent = { ProductImage(product, Modifier.size(52.dp).clickable { app.open(product) }) },
                trailingContent = { Text(Money.rd(com.aistudio.bravova.domain.SaleUnit.total(product.price, amount)), fontWeight = FontWeight.SemiBold) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ValueRow("Total", Money.rd(liveTotal), bold = true)
            message.budgetExceededBy?.let { Text("Pasa tu presupuesto por ${Money.rd(it)}.", color = MaterialTheme.colorScheme.error) }
            KeyActionButton(
                "Agregar todo",
                {
                    rows.forEach { (product, _, amount) -> app.cart.add(product.sku, amount) }
                    app.haptics.play(HapticEvent.BULK_ADD)
                },
                icon = Icons.Rounded.AddShoppingCart,
            )
        }
    }
}

@Composable
private fun RecipeCard(recipe: Recipe) {
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Restaurant, null)
                Spacer(Modifier.size(8.dp))
                Text(recipe.name, style = MaterialTheme.typography.titleLarge)
            }
            Text("${recipe.servings} porciones · ${recipe.totalMinutes} min", style = MaterialTheme.typography.bodyMedium)
            recipe.originalServings?.let {
                Text("Ajustada de $it a ${recipe.servings} porciones.", style = MaterialTheme.typography.bodySmall)
            }
            recipe.ingredients.forEach { ing ->
                val tag = when {
                    ing.pantry -> " (despensa)"
                    ing.optional -> " (opcional)"
                    else -> ""
                }
                Text("•  ${ing.amount} ${ing.name}$tag", style = MaterialTheme.typography.bodyMedium)
            }
            recipe.serveWith?.takeIf { it.isNotBlank() }?.let { side ->
                Text("Acompaña con: $side", style = MaterialTheme.typography.bodySmall)
            }
            recipe.steps.forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/**
 * Barra flotante (Expressive) con el campo de texto y la acción clave grande a la derecha: Enviar,
 * o Detener mientras responde. Queda abajo, al alcance del pulgar.
 */
@Composable
private fun Composer(text: String, onText: (String) -> Unit, busy: Boolean, onSend: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier.padding(horizontal = Gutter),
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = if (busy) onStop else onSend) {
                Icon(if (busy) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send, if (busy) "Detener" else "Enviar")
            }
        },
    ) {
        TextField(
            value = text, onValueChange = onText,
            placeholder = { Text("Escribe tu pregunta") },
            modifier = Modifier.widthIn(min = 200.dp, max = 260.dp),
            maxLines = 4,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun HistoryDialog(model: BravIaModel, onDismiss: () -> Unit) {
    val app = LocalApp.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Conversaciones") },
        text = {
            if (model.history.isEmpty()) {
                Text("Todavía no hay conversaciones guardadas.")
            } else {
                LazyColumn {
                    items(model.history, key = { it.id }) { c ->
                        ListItem(
                            headlineContent = { Text(c.title, maxLines = 2) },
                            trailingContent = { IconButton(onClick = { model.deleteConversation(c.id) }) { Icon(Icons.Rounded.Delete, "Borrar") } },
                            modifier = Modifier.clickable {
                                val target = com.aistudio.bravova.domain.StoreMode.named(c.store)
                                model.open(c)
                                app.switchStore(target)
                                onDismiss()
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
