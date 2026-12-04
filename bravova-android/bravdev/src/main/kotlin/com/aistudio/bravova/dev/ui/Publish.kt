package com.aistudio.bravova.dev.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.dev.app.Connection
import com.aistudio.bravova.dev.app.PublishState
import com.aistudio.bravova.dev.domain.Change
import com.aistudio.bravova.dev.domain.ChangeKind
import com.aistudio.bravova.dev.domain.Drafting
import com.aistudio.bravova.domain.CloudData
import com.aistudio.bravova.ui.kit.Brand
import kotlinx.coroutines.launch
import java.time.Instant

/** Estado de la nube, cambios pendientes y el botón de publicar */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublishScreen() {
    val store = LocalStore.current
    val palette = LocalDevPalette.current
    val unlocked = LocalUnlocked.current
    val scope = rememberCoroutineScope()
    val changes = store.changes
    var confirmDiscard by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                store.reload()
                refreshing = false
            }
        },
    ) {
        FormScreen(title = "Publicar") {
            item(key = "nube") { Box(Modifier.padding(top = 8.dp)) { CloudStatusCard() } }
            section(
                key = "cambios",
                header = if (changes.isEmpty()) "Cambios" else "${changes.size} cambios sin publicar",
                rows = rows(row(changes.isEmpty()) {
                    IconRow(Icons.Outlined.CheckCircle, "Todo está publicado", tint = palette.secondaryLabel, textColor = palette.secondaryLabel)
                }) + changes.map { change -> @Composable { ChangeRow(change) } },
            )
            section(
                key = "publicar", plain = true,
                footer = {
                    Footer("Los clientes ven los cambios al abrir BravoVa, unos minutos después de publicar. Las pantallas y funciones nuevas siguen necesitando una versión nueva de la app.")
                },
                rows = rows(row { PublishButton(changes.size) }),
            )
            if (changes.isNotEmpty()) {
                section(key = "descartar", rows = rows(row { ButtonRow("Descartar cambios", destructive = true) { confirmDiscard = true } }))
            }
        }
    }

    if (confirmDiscard && unlocked) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("¿Descartar los ${changes.size} cambios sin publicar?") },
            confirmButton = {
                TextButton(onClick = { store.discardChanges(); confirmDiscard = false }) {
                    Text("Descartar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ChangeRow(change: Change) {
    val palette = LocalDevPalette.current
    val icon = when (change.kind) {
        ChangeKind.NOTICE -> Icons.Outlined.Campaign
        ChangeKind.DELIVERY -> Icons.Outlined.LocalShipping
        ChangeKind.PRODUCT -> Icons.Outlined.Sell
        ChangeKind.HIDDEN -> Icons.Outlined.VisibilityOff
    }
    FormRow {
        Icon(icon, null, tint = Brand.bravoRed, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(change.title, color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(change.detail, color = palette.secondaryLabel, fontSize = 12.sp)
        }
    }
}

/** Qué hay publicado ahora y si la nube responde */
@Composable
private fun CloudStatusCard() {
    val store = LocalStore.current
    val palette = LocalDevPalette.current
    val connection = store.connection
    val (icon, color) = when (connection) {
        Connection.Loading -> Icons.Outlined.Cloud to palette.secondaryLabel
        Connection.Ready -> Icons.Outlined.CloudDone to Brand.positive
        Connection.NothingPublished -> Icons.Outlined.CloudQueue to Pending
        is Connection.Failed -> Icons.Outlined.CloudOff to MaterialTheme.colorScheme.error
    }
    val title = when (connection) {
        Connection.Loading -> "Conectando…"
        Connection.Ready -> "Revisión ${store.published.revision} publicada"
        Connection.NothingPublished -> "Nada publicado todavía"
        is Connection.Failed -> "Sin acceso a la nube"
    }
    val detail = when (connection) {
        Connection.Loading -> "${CloudData.OWNER}/${CloudData.REPO}"
        Connection.Ready -> Drafting.relative(store.published.updatedAt, Instant.now()).orEmpty()
        Connection.NothingPublished -> "BravoVa usa el catálogo que trae dentro."
        is Connection.Failed -> connection.error.message
    }
    // Late mientras conecta (symbolEffect .pulse de iOS)
    val pulse by rememberInfiniteTransition(label = "nube").animateFloat(
        initialValue = 1f, targetValue = 0.35f, animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulso",
    )
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(palette.cell).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(26.dp).alpha(if (connection == Connection.Loading) pulse else 1f))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = palette.secondaryLabel, fontSize = 15.sp)
        }
    }
}

/** Botón grande de publicar con su estado (publicando, hecho, error) */
@Composable
private fun PublishButton(count: Int) {
    val store = LocalStore.current
    val palette = LocalDevPalette.current
    val scope = rememberCoroutineScope()
    val feedback = rememberFeedback()
    val state = store.publishState
    val publishing = state == PublishState.Publishing
    val enabled = count > 0 && store.hasToken && !publishing
    val label = when {
        publishing -> "Publicando…"
        count == 0 -> "Nada que publicar"
        else -> "Publicar $count ${if (count == 1) "cambio" else "cambios"}"
    }
    val error = MaterialTheme.colorScheme.error
    val message: Triple<String, ImageVector, Color>? = when {
        !store.hasToken -> Triple("Para publicar, agrega el token de GitHub en Ajustes.", Icons.Outlined.Key, palette.secondaryLabel)
        state is PublishState.Done -> Triple("Revisión ${state.revision} publicada.", Icons.Filled.CheckCircle, Brand.positive)
        state is PublishState.Failed -> Triple(state.error.message, Icons.Filled.Warning, error)
        else -> null
    }

    LaunchedEffect(state) {
        when (state) {
            is PublishState.Done -> feedback(true)
            is PublishState.Failed -> feedback(false)
            else -> Unit
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(CircleShape)
                .background(if (enabled || publishing) Brand.bravoRed else palette.fill)
                .clickable(enabled = enabled) { scope.launch { store.publish() } },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (publishing) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                Gap(8.dp)
            }
            Text(label, color = if (enabled || publishing) Color.White else palette.tertiaryLabel, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        AnimatedVisibility(message != null, enter = fadeIn(), exit = fadeOut()) {
            message?.let { (text, icon, color) ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
                    Text(text, color = color, fontSize = 13.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
