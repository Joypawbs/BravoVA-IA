package com.aistudio.bravova.expressive.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Redeem
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.domain.BravisimaPoints
import com.aistudio.bravova.domain.Code128
import com.aistudio.bravova.domain.Dates

private const val CARD_KEY = "bravisima.numero"

/** Cada movimiento con su ícono, texto y signo (un mapa, sin cadena de if) */
private data class KindStyle(val icon: ImageVector, val title: String, val sign: String)

private val kinds: Map<BravisimaPoints.Kind, KindStyle> = mapOf(
    BravisimaPoints.Kind.EARNED to KindStyle(Icons.Rounded.ShoppingBag, "Ganados en un pedido", "+"),
    BravisimaPoints.Kind.USED to KindStyle(Icons.Rounded.Redeem, "Canjeados", "−"),
    BravisimaPoints.Kind.EXPIRED to KindStyle(Icons.Rounded.EventBusy, "Vencidos", "−"),
)

@Composable
fun BravisimaScreen() {
    val app = LocalApp.current
    val ledger = app.bravisimaPoints
    var card by remember { mutableStateOf(app.prefs.string(CARD_KEY).orEmpty()) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { LargeFlexibleTopAppBar(title = { Text("Bravísima") }, subtitle = { Text("Tus puntos de Bravo") }, scrollBehavior = scroll) },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { PointsHero(ledger) }
            item { MembershipCard(card, onEdit = { editing = true }) }
            item { SectionHeader("Movimientos") }
            if (ledger.movements.isEmpty()) {
                item { EmptyState(Icons.Rounded.Stars, "Aún no tienes movimientos", "Ganas 1 punto por cada RD$100 de tus pedidos de Bravo en esta app.") }
            }
            items(ledger.movements.reversed(), key = { "${it.kind}-${it.date}-${it.orderId}" }) { m ->
                val style = kinds.getValue(m.kind)
                ListItem(
                    headlineContent = { Text(style.title) },
                    supportingContent = { Text(Dates.full(m.date) + (m.orderId?.let { " · $it" } ?: "")) },
                    leadingContent = { Icon(style.icon, null) },
                    trailingContent = { Text("${style.sign}${m.points}", style = MaterialTheme.typography.titleMedium) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            item { HowItWorks() }
        }
    }
    if (editing) MembershipDialog(card, onDismiss = { editing = false }) { number ->
        card = number
        app.prefs.setString(CARD_KEY, number.ifBlank { null })
        editing = false
    }
}

/** El saldo dentro de una galleta de 12 lados (forma expresiva de Material), en el naranja de acento */
@Composable
private fun PointsHero(ledger: BravisimaPoints.Ledger) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = Gutter),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(120.dp).clip(MaterialShapes.Cookie12Sided.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text("${ledger.balance}", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Spacer(Modifier.size(20.dp))
            Column {
                Text("puntos disponibles", style = MaterialTheme.typography.titleMedium)
                Text("= RD$${ledger.balance} para tu próxima compra", style = MaterialTheme.typography.bodyMedium)
                ledger.nextExpiry?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("${it.points} vencen el ${Dates.full(it.date)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun MembershipCard(number: String, onEdit: () -> Unit) {
    Group {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (number.isBlank()) "Agrega tu membresía" else "Tu membresía", style = MaterialTheme.typography.titleMedium)
            if (number.isBlank()) {
                Text("Escribe el número de tu tarjeta del Bravo's Club para mostrar su código en la caja desde el teléfono.", style = MaterialTheme.typography.bodyMedium)
                KeyActionButton("Agregar número", onEdit, icon = Icons.Rounded.Add)
            } else {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
                    Code128Bars(number, Modifier.fillMaxWidth().height(80.dp))
                }
                Text(number, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace))
                TextButton(onClick = onEdit) { Text("Cambiar número") }
            }
        }
    }
}

@Composable
private fun MembershipDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(current) }
    val cleaned = text.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Número de membresía") },
        text = { OutlinedTextField(text, { text = it.take(24) }, singleLine = true, label = { Text("Número de la tarjeta") }) },
        confirmButton = { TextButton(onClick = { onSave(cleaned) }, enabled = cleaned.isEmpty() || (cleaned.length >= 4 && Code128.canEncode(cleaned))) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun HowItWorks() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Cómo funciona")
        Group {
            listOf(
                "Ganas 1 punto por cada RD$100 de compra, en tienda y en BravoVa.",
                "Cada punto vale RD$1 y se canjea desde 100 puntos.",
                "Los puntos de un año vencen el 31 de marzo del año siguiente.",
                "Presenta tu membresía antes de pagar para acumular y canjear.",
            ).forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
        }
    }
}

/** Código de barras Code 128 de la membresía, con módulos enteros para que no salga borroso */
@Composable
fun Code128Bars(text: String, modifier: Modifier = Modifier) {
    if (!Code128.canEncode(text)) {
        Text(text, color = Color.Black, modifier = modifier)
        return
    }
    val widths = remember(text) { Code128.widths(text) }
    val total = remember(text) { Code128.totalModules(text) }
    Canvas(modifier.semantics { contentDescription = "Código de barras de $text" }) {
        val module = (size.width / total).toInt().coerceAtLeast(1).toFloat()
        var x = (size.width - module * total) / 2 + Code128.QUIET * module
        widths.forEachIndexed { i, w ->
            if (i % 2 == 0) drawRect(Color.Black, Offset(x, 0f), Size(w * module, size.height))
            x += w * module
        }
    }
}
