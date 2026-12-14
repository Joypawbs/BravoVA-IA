package com.aistudio.bravova.ui

import com.aistudio.bravova.app.BravIaModel
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Fastfood
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SportsBaseball
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import com.aistudio.bravova.ui.kit.GlassMenu
import com.aistudio.bravova.ui.kit.GlassMenuItem
import com.aistudio.bravova.ui.kit.GlassMenuDivider
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.domain.CartLine
import com.aistudio.bravova.domain.ChatMessage
import com.aistudio.bravova.domain.Recipe
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.ui.easter.Easter
import com.aistudio.bravova.ui.easter.EasterEffects
import com.aistudio.bravova.domain.Dates
import com.aistudio.bravova.ui.kit.EmptyState
import com.aistudio.bravova.ui.kit.FieldRow
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LocalDismiss
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Money
import com.aistudio.bravova.ui.kit.PickerRow
import com.aistudio.bravova.ui.kit.ProminentButton
import com.aistudio.bravova.ui.kit.Radius
import com.aistudio.bravova.ui.kit.RowDivider
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.Sheet
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.TextAction
import com.aistudio.bravova.ui.kit.TintedButton
import com.aistudio.bravova.ui.kit.ToggleRow
import com.aistudio.bravova.ui.kit.ToolbarIcon
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.ValueRow
import com.aistudio.bravova.ui.kit.glass
import com.aistudio.bravova.ui.kit.glassCapsule
import com.aistudio.bravova.ui.kit.plus
import com.aistudio.bravova.ui.kit.pressable
import com.aistudio.bravova.ui.kit.surface
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** La conversación vive en RootView: cambiar de pestaña no la borra */
val LocalBravIa = compositionLocalOf<BravIaModel?> { null }

@Composable
fun rememberBravIaModel(): BravIaModel {
    val scope = rememberCoroutineScope()
    return remember { BravIaModel(scope) }
}

private data class Starter(val icon: ImageVector, val text: String)

/** Ideas para empezar, por tienda (las mismas de iOS) */
private val starters: Map<StoreMode, List<Starter>> = mapOf(
    StoreMode.BRAVO to listOf(
        Starter(Icons.Outlined.Restaurant, "¿Cómo hago un sancocho?"),
        Starter(Icons.Outlined.ShoppingCart, "Desayuno para 4 personas con 1,500 pesos"),
        Starter(Icons.Outlined.AddShoppingCart, "Arma mi compra: arroz, aceite, 2 lb de pollo, café y papel de baño"),
        Starter(Icons.Outlined.LocalFlorist, "Algo para la gripe"),
        Starter(Icons.Outlined.Fastfood, "Picaderas para ver el juego"),
        Starter(Icons.Outlined.Schedule, "¿Qué horario tienen?"),
    ),
    StoreMode.ARCA to listOf(
        Starter(Icons.Outlined.Pets, "Mi perrito tiene pulgas"),
        Starter(Icons.Outlined.Pets, "¿Qué comida le doy a un gato de 2 meses?"),
        Starter(Icons.Outlined.SportsBaseball, "Juguete para un perro que lo destruye todo"),
        Starter(Icons.Outlined.Schedule, "¿Qué horario tienen?"),
    ),
)

@Composable
fun BravIaScreen() {
    val app = LocalApp.current
    val context = LocalContext.current
    val model = LocalBravIa.current ?: rememberBravIaModel()
    val list = rememberLazyListState()
    var draft by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    var showBudget by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var dictationError by remember { mutableStateOf<String?>(null) }

    fun send(text: String) {
        // Mientras responde no se envía otra (y no se borra lo que el cliente está escribiendo)
        if (model.isBusy) return
        // Un huevo de pascua no se le pregunta a la IA
        if (photo == null && Easter.check(text)) { draft = ""; return }
        model.send(text, app.store, photo)
        draft = ""
        photo = null
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        photo = runCatching { context.contentResolver.openInputStream(uri)?.use { downscaledJpeg(it.readBytes(), 1280) } }.getOrNull()
    }
    // Dictado con el reconocedor de voz del sistema (no pide permiso de micrófono a BravoVa)
    val dictate = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { draft = it }
    }

    LaunchedEffect(model.messages.lastOrNull()?.text, model.messages.size) {
        if (model.messages.isNotEmpty()) list.animateScrollToItem(model.messages.size)
    }
    // Bravo IA terminó de escribir: un toque leve avisa sin mirar la pantalla
    var wasBusy by remember { mutableStateOf(false) }
    LaunchedEffect(model.isBusy) {
        if (wasBusy && !model.isBusy) app.haptics.play(HapticEvent.REPLY_DONE)
        wasBusy = model.isBusy
    }
    // Otra tienda, otro catálogo: la conversación anterior queda en el historial
    var lastStore by remember { mutableStateOf(app.store) }
    LaunchedEffect(app.store) {
        if (app.store != lastStore && app.store != model.store && model.messages.isNotEmpty()) model.newConversation()
        lastStore = app.store
    }
    // Enlace bravova://bravia?q=… y la prueba del CI
    LaunchedEffect(app.braviaPrompt) {
        app.braviaPrompt?.let { app.braviaPrompt = null; send(it) }
    }
    LaunchedEffect(Unit) {
        Captures.bravia?.takeIf { it.isNotBlank() && model.messages.isEmpty() }?.let { Captures.bravia = null; send(it) }
    }

    Screen(
        "Bravo IA",
        leading = { StoreMenuButton() },
        actions = {
            ToolbarIcon(Icons.Outlined.AddShoppingCart, "Arma mi compra") { showBudget = true }
            Box {
                ToolbarIcon(Icons.Rounded.MoreHoriz, "Más opciones") { menu = true }
                GlassMenu(menu, { menu = false }, alignEnd = true) {
                    GlassMenuItem("Nueva conversación", { model.newConversation() }, icon = Icons.AutoMirrored.Outlined.Chat, enabled = model.messages.isNotEmpty())
                    GlassMenuItem("Historial", { showHistory = true }, icon = Icons.Outlined.History)
                }
            }
        },
        bottomBar = {
            Composer(
                draft, { draft = it }, photo, { photo = null }, model.isBusy, dictationError,
                onPhoto = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onMic = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-DO")
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Te escucho…")
                    dictationError = runCatching { dictate.launch(intent) }.exceptionOrNull()?.let { "El dictado por voz no está disponible en este teléfono." }
                },
                onSend = { if (model.isBusy) model.stop() else send(draft) },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(), state = list,
            contentPadding = padding.plus(top = Space.l, bottom = Space.l),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (model.messages.isEmpty()) item("intro") { Intro(app.store) { send(it) } }
            items(model.messages, key = { it.id }) { MessageView(it, model) }
            item("fin") { Spacer(Modifier.size(1.dp)) }
        }
    }
    if (showHistory) Sheet(onDismiss = { showHistory = false }) { HistoryScreen(model) }
    if (showBudget) Sheet(onDismiss = { showBudget = false }) {
        // La foto es la del panel, no la que esté adjunta en el chat
        CartBuilderScreen(app.store) { text, image -> if (!model.isBusy) model.send(text, app.store, image) }
    }
}

@Composable
private fun Intro(store: StoreMode, send: (String) -> Unit) {
    val palette = LocalPalette.current
    Column(Modifier.padding(horizontal = Space.l), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(Icons.Rounded.AutoAwesome, null, tint = accent, modifier = Modifier.size(38.dp))
        Text("Pregúntame por recetas, productos o tu presupuesto, o dame tu lista y te armo la compra.", style = Type.title3.copy(fontWeight = FontWeight.Bold), color = palette.label)
        Text(
            "Entiendo cómo hablas y sigo la conversación. Los precios y totales salen siempre del catálogo de ${store.title}.",
            style = Type.subheadline, color = palette.secondaryLabel,
        )
        starters[store].orEmpty().forEach { s ->
            // Sugerencia como pieza tonal de Android: ícono en su círculo del color de la tienda y el texto
            // en el color normal (menos rojo junto, más fácil de leer)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.card)).background(palette.secondaryBackground)
                    .pressable(label = "Enviar: ${s.text}") { send(s.text) }
                    .padding(horizontal = Space.m, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(accent.copy(alpha = if (palette.dark) 0.2f else 0.11f)), contentAlignment = Alignment.Center) {
                    Icon(s.icon, null, tint = accent, modifier = Modifier.size(20.dp))
                }
                Text(s.text, style = Type.body, color = palette.label, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = palette.tertiaryLabel, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun Composer(
    draft: String, onDraft: (String) -> Unit, photo: ByteArray?, clearPhoto: () -> Unit, busy: Boolean, error: String?,
    onPhoto: () -> Unit, onMic: () -> Unit, onSend: () -> Unit,
) {
    val palette = LocalPalette.current
    val canSend = busy || draft.isNotBlank() || photo != null
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = Space.l).padding(bottom = Space.s), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        photo?.let { bytes ->
            val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.glassCapsule().padding(6.dp)) {
                bitmap?.let { Image(it, null, Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop) }
                Text("Foto adjunta", style = Type.footnote, color = palette.secondaryLabel)
                Icon(Icons.Rounded.Cancel, "Quitar foto", tint = palette.secondaryLabel, modifier = Modifier.size(22.dp).pressable(label = "Quitar foto", onClick = clearPhoto))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(46.dp).glass(floating = true).pressable(label = "Adjuntar foto (por ejemplo una factura)", onClick = onPhoto), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Image, null, tint = accent)
            }
            Row(Modifier.weight(1f).glass(RoundedCornerShape(24.dp), floating = true).padding(start = Space.l, end = 10.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (draft.isEmpty()) Text("Escribe a Bravo IA", style = Type.body, color = palette.tertiaryLabel)
                    BasicTextField(
                        draft, onDraft, textStyle = Type.body.copy(color = palette.label), maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(accent),
                        modifier = Modifier.fillMaxWidth().semantics { testTag = "bravia_input" },
                    )
                }
                Icon(Icons.Outlined.Mic, "Dictar por voz", tint = palette.secondaryLabel, modifier = Modifier.padding(start = 6.dp).size(22.dp).pressable(label = "Dictar por voz", onClick = onMic))
            }
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(if (canSend) accent else palette.secondaryLabel.copy(alpha = 0.45f))
                    .pressable(enabled = canSend, label = if (busy) "Detener" else "Enviar", onClick = onSend)
                    .semantics { testTag = "bravia_send" },
                contentAlignment = Alignment.Center,
            ) { Icon(if (busy) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward, null, tint = if (canSend) Color.White else palette.label.copy(alpha = 0.5f)) }
        }
        error?.let { Text(it, style = Type.caption, color = Color(0xFFFF9500)) }
    }
}

/** "Escribiendo": tres estrellas que crecen y se encogen una tras otra (quietas con menos movimiento) */
@Composable
private fun TypingStars() {
    val t by rememberInfiniteTransition(label = "escribiendo").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1_600, easing = LinearEasing), RepeatMode.Restart), label = "fase",
    )
    Row(Modifier.padding(vertical = 6.dp).semantics { contentDescription = "Bravo IA está escribiendo" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            val phase = sin(t - i * 0.9f)
            val s = if (EasterEffects.reduceMotion) 1f else 0.65f + 0.35f * (phase + 1) / 2
            Icon(Icons.Rounded.AutoAwesome, null, tint = LocalPalette.current.secondaryLabel, modifier = Modifier.size(14.dp).scale(s))
        }
    }
}

/** **negritas** del texto de la respuesta */
private fun bold(text: String): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { i, part -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) } else append(part) }
}

@Composable
private fun MessageView(message: ChatMessage, model: BravIaModel) {
    val palette = LocalPalette.current
    if (message.fromUser) {
        Column(Modifier.fillMaxWidth().padding(start = 64.dp, end = Space.l), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (message.hadImage) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Outlined.Image, null, tint = palette.secondaryLabel, modifier = Modifier.size(14.dp))
                Text("Foto adjunta", style = Type.caption, color = palette.secondaryLabel)
            }
            Text(message.text, style = Type.body, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(accent).padding(horizontal = 14.dp, vertical = 10.dp))
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.l)
            .semantics { testTag = message.source?.let { "bravia_source_${it.name.lowercase()}" } ?: "bravia_pending" },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (message.text.isEmpty() && message.isStreaming) TypingStars()
        else SelectionContainer { Text(bold(message.text), style = Type.body, color = palette.label) }
        message.notice?.let { notice ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.WarningAmber, null, tint = Color(0xFFFF9500), modifier = Modifier.size(16.dp))
                Text(notice, style = Type.footnote, color = Color(0xFFFF9500))
            }
        }
        message.recipe?.let { RecipeCard(it) }
        if (message.items.isNotEmpty()) ItemsCard(message)
        if (!message.isStreaming && message.text.isNotEmpty()) MessageActions(message, model)
    }
}

/** Copiar, Reintentar y valorar */
@Composable
private fun MessageActions(message: ChatMessage, model: BravIaModel) {
    val app = LocalApp.current
    val clipboard = LocalClipboard.current
    val tint = LocalPalette.current.secondaryLabel
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1_500); copied = false } }
    val actions: List<Triple<ImageVector, String, () -> Unit>> = listOf(
        Triple(if (copied) Icons.Rounded.Check else Icons.Outlined.ContentCopy, if (copied) "Copiado" else "Copiar") {
            clipboard.nativeClipboard.setPrimaryClip(ClipData.newPlainText("Bravo IA", message.text.replace("**", "")))
            copied = true
        },
        Triple(Icons.Outlined.Refresh, "Reintentar") { if (!model.isBusy) model.retry(message.id, app.store) },
        Triple(if (message.rating == 1) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, "Respuesta útil") { model.rate(message.id, 1); app.haptics.play(HapticEvent.SELECTION) },
        Triple(if (message.rating == -1) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown, "Respuesta no útil") { model.rate(message.id, -1); app.haptics.play(HapticEvent.SELECTION) },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        actions.forEach { (icon, label, action) -> Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp).pressable(label = label, onClick = action)) }
    }
}

@Composable
private fun RecipeCard(recipe: Recipe) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth().surface(Radius.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(recipe.name, style = Type.headline, color = palette.label)
        Text("${recipe.servings} porciones · ${recipe.totalMinutes} min", style = Type.subheadline, color = palette.secondaryLabel)
        recipe.originalServings?.let {
            Text("Cantidades ajustadas de $it a ${recipe.servings} porciones. En los pasos, ajusta el agua en la misma proporción.", style = Type.footnote, color = palette.secondaryLabel)
        }
        recipe.ingredients.forEach { ing ->
            val tag = when {
                ing.pantry -> " (despensa)"
                ing.optional -> " (opcional)"
                else -> ""
            }
            Text("• ${ing.amount} ${ing.name}$tag", style = Type.subheadline, color = palette.label)
        }
        recipe.serveWith?.takeIf { it.isNotBlank() }?.let { side ->
            Text("Acompaña con: $side", style = Type.footnote, color = palette.secondaryLabel)
        }
        HorizontalDivider(color = palette.separator)
        recipe.steps.forEachIndexed { i, step -> Text("${i + 1}. $step", style = Type.subheadline, color = palette.label) }
    }
}

@Composable
private fun ItemsCard(message: ChatMessage) {
    val app = LocalApp.current
    val palette = LocalPalette.current
    var added by remember(message.id) { mutableStateOf(false) }
    var saved by remember(message.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val rows = message.items.mapNotNull { item ->
        Catalog.shared.product(item.sku)?.let { product ->
            item to CartLine(product, product.saleUnit.normalized(item.qty), "")
        }
    }
    val lines = rows.map { it.second }
    val liveTotal = if (lines.isEmpty()) message.total else lines.sumOf { it.total }

    // Una sola vez por respuesta: "Agregar todo" y luego "Pedir por mí" no duplican el carrito
    fun addAll() {
        if (added) return
        lines.forEach { app.cart.add(it.product.sku, it.amount) }
        app.haptics.play(HapticEvent.BULK_ADD)
        added = true
    }

    Column(Modifier.fillMaxWidth().surface(Radius.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Cada producto con su foto, el nombre en negrita y la cantidad debajo; tocarlo abre su ficha
        rows.forEach { (item, line) ->
            Row(
                Modifier.fillMaxWidth().pressable(label = "Ver ${line.product.name}") { app.open(line.product) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                ProductThumb(line.product, Modifier.size(ITEM_PHOTO))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(line.product.name, style = Type.subheadline.copy(fontWeight = FontWeight.Bold), color = palette.label, maxLines = 2)
                    val subtitle = "${line.amountText} × ${Money.rd(line.product.price)}" +
                        item.reason.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                    Text(subtitle, style = Type.footnote, color = palette.secondaryLabel, maxLines = 2)
                }
                Text(Money.rd(line.total), style = Type.subheadline.copy(fontWeight = FontWeight.Bold), color = palette.label)
            }
        }
        HorizontalDivider(color = palette.separator)
        Row {
            Text("Total", style = Type.headline, color = palette.label, modifier = Modifier.weight(1f))
            Text(Money.rd(liveTotal), style = Type.headline, color = palette.label)
        }
        message.budgetExceededBy?.let { Text("Pasa tu presupuesto por ${Money.rd(it)}.", style = Type.footnote, color = Color(0xFFFF9500)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ProminentButton(if (added) "Agregado" else "Agregar todo", large = false, enabled = !added) { addAll() }
            TintedButton("Pedir por mí") { addAll(); app.showCart = true }
            Box {
                Icon(
                    if (saved) Icons.Rounded.Check else Icons.Rounded.MoreHoriz, "Más acciones", tint = accent,
                    modifier = Modifier.size(30.dp).pressable(label = "Más acciones") { menu = true },
                )
                GlassMenu(menu, { menu = false }) {
                    GlassMenuItem("Guardar como lista", icon = Icons.AutoMirrored.Outlined.ListAlt, enabled = !saved, onClick = {
                        val name = message.recipe?.name ?: "Bravo IA · ${Dates.dayMonth(System.currentTimeMillis())}"
                        val list = app.lists.create(name)
                        lines.forEach { app.lists.add(it.product.sku, it.amount, list.id) }
                        app.haptics.play(HapticEvent.SUCCESS)
                        saved = true
                    })
                }
            }
        }
    }
}

/** «Arma mi compra»: una lista escrita, la foto de una lista o solo para qué es, con presupuesto opcional.
 *  Arma la frase y Bravo IA la resuelve en el chat (ver domain/ArmaMiCompra.kt). Reemplaza el panel de presupuesto. */
@Composable
private fun CartBuilderScreen(store: StoreMode, send: (String, ByteArray?) -> Unit) {
    val dismiss = LocalDismiss.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    // Para qué es la compra cuando no hay lista: (cómo se dice en la frase, texto del menú)
    val options = when (store) {
        StoreMode.BRAVO -> listOf("la semana" to "La compra de la semana", "un desayuno" to "Un desayuno", "una comida" to "Una comida", "una fiesta" to "Una fiesta")
        StoreMode.ARCA -> listOf("el mes de mi perro" to "El mes de mi perro", "el mes de mi gato" to "El mes de mi gato")
    }
    // En El Arca la compra es por mascota, no por personas
    val asksPeople = store == StoreMode.BRAVO
    var list by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var useBudget by remember { mutableStateOf(true) }
    var budget by remember { mutableFloatStateOf(2000f) }
    var people by remember { mutableIntStateOf(4) }
    var kind by remember { mutableStateOf(options.first().first) }
    val hasList = list.isNotBlank() || photo != null
    // Más grande que en el chat: la letra a mano necesita detalle
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        photo = runCatching { context.contentResolver.openInputStream(uri)?.use { downscaledJpeg(it.readBytes(), 1600) } }.getOrNull()
    }

    /** "Arma mi compra para 4 personas con 2000 pesos: arroz, aceite". Personas y presupuesto van antes
     *  de los dos puntos para que la lista quede sola y el motor la lea línea por línea. */
    fun query(): String = buildString {
        append("Arma mi compra")
        if (!hasList) append(" para $kind")
        if (asksPeople) append(" para $people personas")
        if (useBudget) append(" con ${budget.roundToInt()} pesos")
        if (photo != null) append(" con la lista de la foto")
        else if (list.isNotBlank()) append(": ").append(list.trim())
    }

    Screen(
        "Arma mi compra", background = palette.groupedBackground,
        leading = { TextAction("Cerrar") { dismiss?.invoke() } },
        actions = {
            TextAction("Armar", bold = true) {
                send(query(), photo)
                dismiss?.invoke()
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding.plus(top = Space.l)), verticalArrangement = Arrangement.spacedBy(Space.l)) {
            GroupSection {
                FieldRow(list, { list = it }, "Arroz, aceite, 2 lb de pollo, café…", minLines = 3, maxLines = 6, imeAction = ImeAction.Default)
                RowDivider()
                val shot = photo
                if (shot != null) {
                    val bmp = remember(shot) { BitmapFactory.decodeByteArray(shot, 0, shot.size)?.asImageBitmap() }
                    GroupRow("Foto de tu lista", onClick = { photo = null }) {
                        bmp?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))) }
                        Icon(Icons.Rounded.Cancel, "Quitar foto", tint = palette.tertiaryLabel, modifier = Modifier.padding(start = Space.s).size(20.dp))
                    }
                } else {
                    GroupRow("Usar la foto de una lista", icon = Icons.Outlined.Image, onClick = {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    })
                }
            }
            Text(
                "Escríbela, usa la foto de una lista a mano o déjala vacía y elige para qué es la compra.",
                style = Type.footnote, color = palette.secondaryLabel, modifier = Modifier.padding(horizontal = Space.xl),
            )
            if (!hasList) GroupSection { PickerRow("Para", kind, options) { kind = it } }
            GroupSection {
                ToggleRow("Con presupuesto", useBudget) { useBudget = it }
                if (useBudget) {
                    RowDivider()
                    ValueRow("Presupuesto", Money.rd(budget.roundToInt()))
                    Slider(
                        budget, { budget = (it / 250).roundToInt() * 250f }, valueRange = 500f..15_000f, steps = (15_000 - 500) / 250 - 1,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.padding(horizontal = Space.l),
                    )
                }
                if (asksPeople) {
                    RowDivider()
                    GroupRow("Personas", value = "$people") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TintedButton("−", enabled = people > 1) { people-- }
                            TintedButton("+", enabled = people < 12) { people++ }
                        }
                    }
                }
            }
            Text(
                "Los precios y el total salen del catálogo de ${store.title}. Si algo no cabe, Bravo IA te dice qué ajustó.",
                style = Type.footnote, color = palette.secondaryLabel, modifier = Modifier.padding(horizontal = Space.xl),
            )
        }
    }
}

/** Historial de conversaciones guardadas en el teléfono */
@Composable
private fun HistoryScreen(model: BravIaModel) {
    val app = LocalApp.current
    val dismiss = LocalDismiss.current
    val palette = LocalPalette.current
    Screen("Historial", background = palette.groupedBackground, leading = { TextAction("Cerrar") { dismiss?.invoke() } }) { padding ->
        if (model.history.isEmpty()) {
            EmptyState(Icons.Outlined.History, "Sin conversaciones", "Tus conversaciones con Bravo IA se guardan aquí.", Modifier.padding(padding))
            return@Screen
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l)) {
            item {
                GroupSection {
                    model.history.toList().forEachIndexed { i, c ->
                        if (i > 0) RowDivider()
                        SwipeToRemove(c.id, onRemove = { model.deleteConversation(c.id) }) {
                            GroupRow(
                                c.title, subtitle = "${StoreMode.named(c.store).profile.shortName} · ${Dates.relative(c.date)}",
                                onClick = {
                                    val target = StoreMode.named(c.store)
                                    model.open(c)
                                    app.switchStore(target)
                                    dismiss?.invoke()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** JPEG reducido para enviar a la IA (menos datos y más rápido) */
private fun downscaledJpeg(bytes: ByteArray, maxSide: Int): ByteArray? {
    val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val scale = minOf(1f, maxSide.toFloat() / max(src.width, src.height))
    val img = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).roundToInt(), (src.height * scale).roundToInt(), true) else src
    return ByteArrayOutputStream().use { img.compress(Bitmap.CompressFormat.JPEG, 80, it); it.toByteArray() }
}

/** Foto de cada producto en las listas que arma Bravo IA */
private val ITEM_PHOTO = 52.dp
