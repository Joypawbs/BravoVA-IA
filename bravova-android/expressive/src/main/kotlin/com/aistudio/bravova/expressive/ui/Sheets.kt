package com.aistudio.bravova.expressive.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.domain.Dates
import com.aistudio.bravova.domain.FulfillmentMode
import com.aistudio.bravova.domain.Order
import com.aistudio.bravova.domain.OrderProgress
import com.aistudio.bravova.domain.SharedCart
import com.aistudio.bravova.ui.kit.Money
import kotlinx.coroutines.delay

/** Seguimiento del pedido: etapas, progreso ondulado y hora estimada (se actualiza solo) */
@Composable
fun TrackingSheet(order: Order) {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(order.id) {
        while (true) { delay(15_000); now.longValue = System.currentTimeMillis() }
    }
    val track = OrderProgress(order)
    val stage = track.stage(now.longValue)
    val reached = track.stages.indexOf(stage)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Gutter).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(track.title(stage), style = MaterialTheme.typography.headlineMedium)
        Text(
            "Pedido ${order.id} · llega cerca de las ${Dates.time(track.arrival)}" +
                if (order.mode == FulfillmentMode.PICKUP) " · ${order.branch}" else "",
            style = MaterialTheme.typography.bodyLarge,
        )
        LinearWavyProgressIndicator(progress = { track.progress(now.longValue).toFloat() }, modifier = Modifier.fillMaxWidth())
        Group {
            track.stages.forEachIndexed { i, s ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (i <= reached) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                        tint = if (i <= reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    )
                    Spacer(Modifier.size(12.dp))
                    Text(track.title(s), style = if (i == reached) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
                }
            }
        }
        order.pin?.let { ValueRow("Código de entrega", it, bold = true) }
        Text("Lo que pediste", style = MaterialTheme.typography.titleMedium)
        order.lines.forEach { ValueRow(it.title, Money.rd(it.total)) }
        ValueRow("Total", Money.rd(order.total), bold = true)
        Spacer(Modifier.size(16.dp))
    }
}

/** Carrito que alguien compartió por enlace: se ve qué trae antes de sumarlo */
@Composable
fun IncomingCartDialog(shared: SharedCart) {
    val app = LocalApp.current
    val lines = remember(shared) { shared.lines() }
    AlertDialog(
        onDismissRequest = { app.incomingCart = null },
        icon = { Icon(Icons.Rounded.ShoppingCart, null) },
        title = { Text("Te compartieron un carrito") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (lines.isEmpty()) Text("Ninguno de sus productos sigue a la venta.")
                lines.take(8).forEach { Text("•  ${it.title}") }
                if (lines.size > 8) Text("y ${lines.size - 8} más")
            }
        },
        confirmButton = {
            TextButton(onClick = { app.receive(shared); app.incomingCart = null; app.showCart = true }, enabled = lines.isNotEmpty()) {
                Text("Agregar ${lines.size} al carrito")
            }
        },
        dismissButton = { TextButton(onClick = { app.incomingCart = null }) { Text("Ahora no") } },
    )
}

/** Bienvenida de la primera vez */
@Composable
fun WelcomeDialog() {
    val app = LocalApp.current
    AlertDialog(
        onDismissRequest = app::finishWelcome,
        icon = { ShapedIcon(Icons.Rounded.AutoAwesome, MaterialShapes.Burst, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, 72.dp) },
        title = { Text("Bienvenido a BravoVa Expressive") },
        text = {
            Text(
                "La misma compra de Bravo y El Arca, con un diseño nuevo de Material 3 Expressive: botones grandes " +
                    "donde llega el pulgar, formas con personalidad y animaciones con resortes. Si prefieres menos " +
                    "movimiento, actívalo en Cuenta → Ajustes.",
            )
        },
        confirmButton = { TextButton(onClick = app::finishWelcome) { Text("Empezar") } },
    )
}
