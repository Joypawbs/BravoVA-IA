package com.aistudio.bravova.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.R
import com.aistudio.bravova.domain.Code128
import com.aistudio.bravova.ui.kit.Brand
import com.aistudio.bravova.ui.kit.FieldRow
import com.aistudio.bravova.ui.kit.FullScreenCover
import com.aistudio.bravova.ui.kit.GlassButton
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LargeTitle
import com.aistudio.bravova.ui.kit.LocalDismiss
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.ProminentButton
import com.aistudio.bravova.ui.kit.Radius
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.Sheet
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.TextAction
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.glass
import com.aistudio.bravova.ui.kit.plus
import com.aistudio.bravova.ui.kit.pressable
import com.aistudio.bravova.ui.kit.surface

private const val CARD_KEY = "bravisima.numero"

/**
 * Bravísima (Bravísimo Club de Supermercados Bravo). Solo datos reales: las reglas oficiales y el
 * número de la tarjeta física que escribe el cliente. Sin acceso al saldo real, no se inventa uno:
 * solo una estimación de lo ganado en BravoVa, marcada como tal.
 */
@Composable
fun BravisimaScreen() {
    val app = LocalApp.current
    val context = LocalContext.current
    var card by rememberStored(CARD_KEY, "")
    var editing by remember { mutableStateOf(false) }
    var bigCode by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }

    Screen(
        "Bravísima", showTitle = scrolled,
        leading = { StoreMenuButton() },
        actions = { if (card.isNotEmpty()) TextAction("Editar") { editing = true } },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(), state = list, contentPadding = padding.plus(bottom = Space.xl),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            item("titulo") { LargeTitle("Bravísima") }
            if (card.isEmpty()) item("agregar") { AddCardPanel { editing = true } }
            else {
                item("tarjeta") { MembershipCard(card) }
                item("codigo") { BarcodePanel(card) { bigCode = true } }
            }
            item("puntos") { EstimatePanel(app.estimatedBravisimaPoints) }
            item("reglas") { RulesPanel { openWeb(context, "https://superbravo.com.do/bravisimo-club/") } }
        }
    }
    if (editing) Sheet(onDismiss = { editing = false }) { CardNumberScreen(card) { card = it } }
    FullScreenCover(bigCode, onDismiss = { bigCode = false }) { BigCode(card) }
}

private val panelPadding = Modifier.padding(horizontal = Space.l)

@Composable
private fun AddCardPanel(onAdd: () -> Unit) {
    val palette = LocalPalette.current
    Column(panelPadding.fillMaxWidth().surface(Radius.panel).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Agrega tu membresía", style = Type.title3.copy(fontWeight = FontWeight.Bold), color = palette.label)
        Text("Escribe el número de tu tarjeta del Bravísimo Club para mostrar su código en la caja desde el teléfono.", style = Type.body, color = palette.secondaryLabel)
        ProminentButton("Agregar número de membresía", Modifier.fillMaxWidth(), onClick = onAdd)
    }
}

/** Tarjeta con relieve: degradado de la marca, brillo diagonal y sombra roja */
@Composable
private fun MembershipCard(number: String) {
    val shape = RoundedCornerShape(Radius.panel)
    Column(
        panelPadding.fillMaxWidth()
            .shadow(18.dp, shape, ambientColor = Brand.bravoRedDark.copy(alpha = 0.4f), spotColor = Brand.bravoRedDark.copy(alpha = 0.4f))
            .clip(shape)
            .background(Brush.linearGradient(listOf(Brand.bravoRed, Brand.bravoRedDark)))
            .drawBehind { drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.25f), Color.Transparent), end = Offset(size.width / 2, size.height / 2))) }
            .padding(Space.xl),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Bravísimo Club", style = Type.title2.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Text("Membresía de Supermercados Bravo", style = Type.subheadline, color = Color.White.copy(alpha = 0.9f))
            }
            Image(
                painterResource(R.drawable.logo_bravo), null,
                Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp).size(70.dp, 26.dp),
            )
        }
        Text(
            number, style = Type.title3.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold), color = Color.White,
            modifier = Modifier.semantics { contentDescription = "Número de membresía $number" },
        )
    }
}

@Composable
private fun BarcodePanel(number: String, onExpand: () -> Unit) {
    Column(
        panelPadding.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .border(1.dp, LocalPalette.current.separator, RoundedCornerShape(20.dp))
            .pressable(label = "Mostrar el código de barras en pantalla completa", onClick = onExpand)
            .padding(Space.l),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Code128Bars(number, Modifier.fillMaxWidth().height(64.dp))
        Text("Toca para mostrarlo en grande en la caja", style = Type.footnote, color = Color(0xFF4B5563))
    }
}

@Composable
private fun EstimatePanel(points: Int) {
    val palette = LocalPalette.current
    Column(panelPadding.fillMaxWidth().surface(Radius.panel).padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Puntos ganados en BravoVa", style = Type.headline, color = palette.label)
        AnimatedContent(points, label = "puntos") { p ->
            Text("$p", style = Type.largeTitle.copy(fontSize = 40.sp, fontWeight = FontWeight.Bold), color = palette.label)
        }
        Text(
            "Estimación de tus compras en esta app (1 punto por cada RD$100). Tu saldo oficial lo da Bravo en caja o en sus canales.",
            style = Type.footnote, color = palette.secondaryLabel,
        )
    }
}

@Composable
private fun RulesPanel(onMore: () -> Unit) {
    val palette = LocalPalette.current
    val rules: List<Pair<ImageVector, String>> = listOf(
        Icons.Outlined.ShoppingCart to "Ganas 1 punto por cada RD$100 de compra, en tienda y en BravoVa.",
        Icons.Outlined.AttachMoney to "Cada punto vale RD$1. Puedes canjear desde 100 puntos.",
        Icons.Outlined.Badge to "Presenta tu membresía antes de pagar para acumular y canjear.",
        Icons.Outlined.CalendarMonth to "Los puntos de cada año vencen el 31 de marzo del año siguiente.",
    )
    Column(panelPadding.fillMaxWidth().surface(Radius.panel).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Cómo funciona", style = Type.title3.copy(fontWeight = FontWeight.Bold), color = palette.label)
        rules.forEach { (icon, text) ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, null, tint = Brand.bravoRed, modifier = Modifier.size(22.dp))
                Text(text, style = Type.body, color = palette.label)
            }
        }
        Text(
            "Más información en superbravo.com.do", style = Type.subheadline.copy(fontWeight = FontWeight.SemiBold), color = Brand.bravoRed,
            modifier = Modifier.pressable(label = "Abrir superbravo.com.do", onClick = onMore),
        )
    }
}

/** Hoja para escribir el número de la tarjeta física */
@Composable
private fun CardNumberScreen(current: String, onSave: (String) -> Unit) {
    val dismiss = LocalDismiss.current
    var draft by remember { mutableStateOf(current) }
    val cleaned = draft.uppercase().filter { it.isLetterOrDigit() || it == '-' }
    val valid = cleaned.length >= 4 && Code128.canEncode(cleaned)

    Screen(
        "Tu membresía", background = LocalPalette.current.groupedBackground,
        leading = { TextAction("Cancelar") { dismiss?.invoke() } },
        actions = { TextAction("Guardar", enabled = valid, bold = true) { onSave(cleaned); dismiss?.invoke() } },
    ) { padding ->
        Column(Modifier.padding(padding.plus(top = Space.l)), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
            GroupSection(footer = "Está en el frente o el dorso de tu tarjeta Bravísima. Se guarda solo en este teléfono.") {
                FieldRow(
                    draft, { draft = it }, "Número de membresía",
                    keyboard = KeyboardType.Ascii, capitalize = false,
                )
            }
            if (current.isNotEmpty()) GroupSection {
                GroupRow("Quitar membresía", titleColor = Color(0xFFFF3B30), onClick = { onSave(""); dismiss?.invoke() })
            }
        }
    }
}

/** Código grande sobre blanco y con el brillo al máximo, para el lector de la caja */
@Composable
private fun BigCode(number: String) {
    val dismiss = LocalDismiss.current
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        val window = activity?.window
        val previous = window?.attributes?.screenBrightness
        window?.attributes = window?.attributes?.apply { screenBrightness = 1f }
        onDispose { window?.attributes = window?.attributes?.apply { screenBrightness = previous ?: -1f } }
    }
    Box(Modifier.fillMaxSize().background(Color.White)) {
        Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Code128Bars(number, Modifier.fillMaxWidth().height(140.dp))
            Text(number, style = Type.title2.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold), color = Color.Black)
        }
        Box(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(Space.l).size(48.dp).glass()
                .pressable(label = "Cerrar") { dismiss?.invoke() },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Close, null, tint = Color.Black) }
    }
}

/** Code 128 dibujado barra por barra, nítido a cualquier tamaño */
@Composable
fun Code128Bars(text: String, modifier: Modifier = Modifier) {
    if (!Code128.canEncode(text)) {
        Text(text, style = Type.body.copy(fontFamily = FontFamily.Monospace), color = Color.Black, modifier = modifier)
        return
    }
    val widths = remember(text) { Code128.widths(text) }
    val total = remember(text) { Code128.totalModules(text) }
    Canvas(modifier.semantics { contentDescription = "Código de barras de $text" }) {
        // Módulo entero en píxeles para que ninguna barra quede borrosa
        val module = (size.width / total).toInt().coerceAtLeast(1).toFloat()
        var x = (size.width - module * total) / 2 + Code128.QUIET * module
        widths.forEachIndexed { i, w ->
            if (i % 2 == 0) drawRect(Color.Black, Offset(x, 0f), Size(w * module, size.height))
            x += w * module
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
