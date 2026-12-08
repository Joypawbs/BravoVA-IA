package com.aistudio.bravova.dev.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.aistudio.bravova.dev.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import coil3.compose.SubcomposeAsyncImage
import com.aistudio.bravova.dev.adapters.PhotoReader
import com.aistudio.bravova.ui.kit.Brand

/*
 * Lo poco que BravDev necesita para verse como la de iOS: un formulario agrupado (Form de
 * SwiftUI) con secciones, filas, interruptores y etiquetas, en claro y en oscuro.
 */

/** Neutros de iOS para formularios agrupados */
@Immutable
data class DevPalette(
    val background: Color,
    val cell: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val fill: Color,
    /** Interruptor apagado (gris de iOS) */
    val switchOff: Color,
    /** Botón grande desactivado (gris del vidrio de iOS) */
    val disabledFill: Color,
)

private val Light = DevPalette(
    background = Color(0xFFF2F2F7), cell = Color.White, label = Color.Black, secondaryLabel = Color(0x993C3C43),
    tertiaryLabel = Color(0x4D3C3C43), separator = Color(0x4A3C3C43), fill = Color(0x14747480), switchOff = Color(0xFFE9E9EA), disabledFill = Color(0xFFB8B8BC),
)
private val Dark = DevPalette(
    background = Color.Black, cell = Color(0xFF1C1C1E), label = Color.White, secondaryLabel = Color(0x99EBEBF5),
    tertiaryLabel = Color(0x4DEBEBF5), separator = Color(0x99545458), fill = Color(0x2E767680), switchOff = Color(0xFF39393D), disabledFill = Color(0xFF3A3A3C),
)

val LocalDevPalette = staticCompositionLocalOf { Light }

/** Naranja de iOS para lo que falta por publicar */
val Pending = Color(0xFFFF9500)

@Composable
fun DevTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val palette = if (dark) Dark else Light
    val scheme = if (dark) {
        darkColorScheme(primary = Brand.bravoRed, onPrimary = Color.White, background = palette.background, surface = palette.cell,
            onSurface = palette.label, onSurfaceVariant = palette.secondaryLabel, surfaceContainerLow = palette.cell,
            surfaceContainer = palette.cell, surfaceContainerHigh = palette.cell, error = Color(0xFFFF453A))
    } else {
        lightColorScheme(primary = Brand.bravoRed, onPrimary = Color.White, background = palette.background, surface = palette.cell,
            onSurface = palette.label, onSurfaceVariant = palette.secondaryLabel, surfaceContainerLow = palette.cell,
            surfaceContainer = palette.cell, surfaceContainerHigh = palette.cell, error = Color(0xFFFF3B30))
    }
    CompositionLocalProvider(LocalDevPalette provides palette) {
        MaterialTheme(colorScheme = scheme) {
            // Todo el texto en Inter, como BravoVa
            CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = Inter)) { content() }
        }
    }
}

/** Vibración de éxito o de error (publicar, guardar un producto) */
@Composable
fun rememberFeedback(): (Boolean) -> Unit {
    val view = LocalView.current
    // CONFIRM y REJECT llegan en Android 11; antes, el toque largo del sistema
    val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    return { ok ->
        val effect = when {
            !modern -> HapticFeedbackConstants.LONG_PRESS
            ok -> HapticFeedbackConstants.CONFIRM
            else -> HapticFeedbackConstants.REJECT
        }
        view.performHapticFeedback(effect)
    }
}

/**
 * Pantalla de formulario como en iOS: la barra de navegación (con sus botones de vidrio a la
 * derecha) y debajo el título grande, que se desplaza con el contenido. Abajo deja lugar para la
 * barra de pestañas flotante.
 */
@Composable
fun FormScreen(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val palette = LocalDevPalette.current
    LazyColumn(
        modifier.fillMaxSize().background(palette.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_SPACE),
    ) {
        item(key = "titulo") {
            Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = trailing)
                Text(title, fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, color = palette.label, modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 4.dp))
            }
        }
        content()
    }
}

/** Lo que ocupa la barra de pestañas flotante (más su margen) */
val TAB_BAR_SPACE = 110.dp

/** Sección agrupada: encabezado gris, tarjeta con las filas separadas por líneas finas y pie */
fun LazyListScope.section(
    key: String,
    header: String? = null,
    footer: (@Composable () -> Unit)? = null,
    plain: Boolean = false,
    rows: List<@Composable () -> Unit>,
) {
    item(key = key) {
        val palette = LocalDevPalette.current
        Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
            header?.let { SectionCaption(it, Modifier.padding(start = 16.dp, bottom = 10.dp)) }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(CELL_RADIUS))
                    .background(if (plain) Color.Transparent else palette.cell),
            ) {
                rows.forEachIndexed { index, row ->
                    if (index > 0 && !plain) HorizontalDivider(Modifier.padding(start = 16.dp), 0.5.dp, palette.separator)
                    row()
                }
            }
            footer?.let { Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)) { it() } }
        }
    }
}

/** Una fila (o etiqueta) que solo aparece si `show` */
fun row(show: Boolean = true, content: @Composable () -> Unit): (@Composable () -> Unit)? = content.takeIf { show }

/** Las filas de una sección, sin las que no aparecen */
fun rows(vararg items: (@Composable () -> Unit)?): List<@Composable () -> Unit> = items.filterNotNull()

/** Pie de sección en gris (o del color que se pida) */
@Composable
fun Footer(text: String, color: Color = LocalDevPalette.current.secondaryLabel) {
    Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = color)
}

@Composable
fun SectionCaption(text: String, modifier: Modifier = Modifier) {
    // Los encabezados de Form en iOS 26: grandes y en negrita gris
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = LocalDevPalette.current.secondaryLabel, modifier = modifier)
}

/** Fila base de una sección: 16 de margen y al menos 48 de alto */
@Composable
fun FormRow(onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .then(onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Etiqueta y valor (LabeledContent de iOS) */
@Composable
fun LabeledRow(label: String, value: String, valueColor: Color = LocalDevPalette.current.secondaryLabel) {
    FormRow {
        Text(label, color = LocalDevPalette.current.label, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Text(value, color = valueColor, fontSize = 17.sp, textAlign = TextAlign.End)
    }
}

/** Fila con interruptor (Toggle de iOS) */
@Composable
fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    FormRow(onClick = { onChange(!checked) }) {
        Text(label, color = LocalDevPalette.current.label, fontSize = 17.sp, modifier = Modifier.weight(1f))
        IosSwitch(checked, onChange)
    }
}

/** Botón de texto en una fila (rojo si borra algo) */
@Composable
fun ButtonRow(label: String, destructive: Boolean = false, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalDevPalette.current
    val color = when {
        !enabled -> palette.tertiaryLabel
        destructive -> MaterialTheme.colorScheme.error
        else -> Brand.bravoRed
    }
    FormRow(onClick = onClick.takeIf { enabled }) {
        icon?.let { Icon(it, null, tint = color, modifier = Modifier.size(20.dp)) }
        Text(label, color = color, fontSize = 17.sp)
    }
}

/** Ícono con texto (Label de iOS) */
@Composable
fun IconRow(icon: ImageVector, text: String, tint: Color = Brand.bravoRed, textColor: Color = LocalDevPalette.current.label) {
    FormRow {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Text(text, color = textColor, fontSize = 17.sp, modifier = Modifier.weight(1f))
    }
}

/**
 * Campo de texto dentro de una fila, sin caja (TextField de un Form de iOS). Con `label`, la
 * etiqueta va a la izquierda y lo escrito a la derecha (precios y envío).
 */
@Composable
fun FieldRow(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    label: String? = null,
    keyboard: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    maxLines: Int = 1,
    visual: VisualTransformation = VisualTransformation.None,
) {
    val palette = LocalDevPalette.current
    val align = if (label != null) TextAlign.End else TextAlign.Start
    FormRow {
        label?.let { Text(it, color = palette.label, fontSize = 17.sp) }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.weight(1f),
            textStyle = TextStyle(color = palette.label, fontSize = 17.sp, textAlign = align, fontFamily = Inter),
            keyboardOptions = keyboard,
            singleLine = maxLines == 1,
            maxLines = maxLines,
            visualTransformation = visual,
            cursorBrush = SolidColor(Brand.bravoRed),
            decorationBox = { inner ->
                Box(contentAlignment = if (label != null) Alignment.CenterEnd else Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, color = palette.tertiaryLabel, fontSize = 17.sp, textAlign = align)
                    inner()
                }
            },
        )
    }
}

/** Selector segmentado de iOS (Picker .segmented) */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val palette = LocalDevPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.fill).padding(2.dp)) {
        options.forEach { option ->
            val on = option == selected
            Box(
                Modifier.weight(1f).heightIn(min = 32.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (on) palette.cell else Color.Transparent)
                    .clickable { onSelect(option) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(option), color = palette.label, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

/** Etiqueta pequeña tipo cápsula */
@Composable
fun Tag(text: String, color: Color, icon: ImageVector? = null) {
    Row(
        Modifier.clip(CircleShape).background(color.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        icon?.let { Icon(it, null, tint = color, modifier = Modifier.size(9.dp)) }
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Foto del producto: la misma que muestra BravoVa (fotos.json) */
@Composable
fun ProductPhoto(sku: String, size: Dp, modifier: Modifier = Modifier, plain: Boolean = false) {
    val palette = LocalDevPalette.current
    Box(
        modifier.size(size + 8.dp).clip(RoundedCornerShape(12.dp)).background(if (plain) Color.Transparent else palette.background).padding(4.dp),
        contentAlignment = Alignment.Center,
    ) {
        SubcomposeAsyncImage(
            model = PhotoReader.url(LocalContext.current, sku),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(size),
            loading = { Icon(Icons.Outlined.ShoppingBag, null, tint = palette.tertiaryLabel, modifier = Modifier.size(size * 0.35f)) },
            error = { Icon(Icons.Outlined.ShoppingBag, null, tint = palette.tertiaryLabel, modifier = Modifier.size(size * 0.35f)) },
        )
    }
}

/** Número dentro de un círculo rojo (pasos para crear el token) */
@Composable
fun StepRow(n: Int, text: String) {
    FormRow {
        Box(Modifier.size(20.dp).clip(CircleShape).background(Brand.bravoRed), contentAlignment = Alignment.Center) {
            Text("$n", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(text, color = LocalDevPalette.current.label, fontSize = 15.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
fun Gap(width: Dp) = Spacer(Modifier.width(width))

val CELL_RADIUS = 26.dp

/** Interruptor de iOS con el rojo de la marca: bola blanca y grande, apagado gris sin borde */
@Composable
fun IosSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalDevPalette.current
    Switch(
        checked = checked, onCheckedChange = onChange, thumbContent = {},
        colors = SwitchDefaults.colors(
            checkedTrackColor = Brand.bravoRed, checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent,
            uncheckedTrackColor = palette.switchOff, uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent,
        ),
    )
}

/** Inter (la letra de BravoVa) con sus pesos */
val Inter: FontFamily = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { w ->
        Font(R.font.inter, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
    },
)
