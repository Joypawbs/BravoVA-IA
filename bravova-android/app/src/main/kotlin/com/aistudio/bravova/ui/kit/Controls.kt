package com.aistudio.bravova.ui.kit

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import com.aistudio.bravova.adapters.HapticEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpOffset

/*
 * Controles de la app con la forma de los de iOS: botón principal (rojo de la tienda, sólido, como
 * .glassProminent), botón de vidrio (cápsula desenfocada, como .glass), botón con tono (.bordered),
 * filas de lista agrupada, interruptores y estados vacíos.
 */

private val accent: Color @Composable get() = MaterialTheme.colorScheme.primary

/** Botón principal: color de la tienda, sólido, en cápsula */
@Composable
fun ProminentButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    large: Boolean = true,
    color: Color = accent,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(if (enabled) color else color.copy(alpha = 0.35f), Motion.fade(), label = "prominent")
    Row(
        modifier
            .defaultMinSize(minHeight = if (large) 50.dp else 34.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .pressable(enabled, onClick = onClick)
            .padding(horizontal = if (large) Space.xl else Space.m),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(if (large) 20.dp else 16.dp))
            Spacer(Modifier.width(Space.s))
        }
        Text(text, style = if (large) Type.body else Type.subheadline.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
    }
}

/** Barra de abajo desenfocada con la acción principal ("Continuar", "Confirmar"), como safeAreaInset de iOS */
@Composable
fun BottomActionBar(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().glass(androidx.compose.ui.graphics.RectangleShape).padding(horizontal = Space.l, vertical = 10.dp)) { content() }
}

/** Botón secundario de vidrio: cápsula desenfocada con texto del color de la tienda */
@Composable
fun GlassButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    large: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .defaultMinSize(minHeight = if (large) 50.dp else 34.dp)
            .glassCapsule()
            .pressable(enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = if (large) Space.xl else Space.m),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(if (large) 20.dp else 16.dp))
            Spacer(Modifier.width(Space.s))
        }
        Text(text, style = if (large) Type.headline else Type.subheadline.copy(fontWeight = FontWeight.SemiBold), color = accent)
    }
}

/** Botón con tono suave (como .bordered de iOS): fondo del color al 12 % */
@Composable
fun TintedButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = true,
    enabled: Boolean = true,
    color: Color = accent,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val fg = if (selected) color else palette.label
    val bg = if (selected) color.copy(alpha = 0.14f) else palette.fill
    Row(
        modifier
            .height(32.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .pressable(enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Type.subheadline.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), color = fg)
    }
}

/** Ícono tocable de las barras (44 dp de zona táctil) */
@Composable
fun ToolbarIcon(icon: ImageVector, label: String, tint: Color = accent, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(TOUCH).clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (enabled) tint else tint.copy(alpha = 0.35f), modifier = Modifier.size(22.dp))
    }
}

/** Botón de solo texto (como los de la barra de iOS: "Listo", "Cancelar", "Borrar") */
@Composable
fun TextAction(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, bold: Boolean = false, color: Color = accent, onClick: () -> Unit) {
    Text(
        text,
        style = Type.body.copy(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal),
        color = if (enabled) color else color.copy(alpha = 0.35f),
        modifier = modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s, vertical = 6.dp),
    )
}

// MARK: Lista agrupada (como .insetGrouped de iOS)

/** Sección con encabezado, filas en una tarjeta redondeada y nota al pie */
@Composable
fun GroupSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    headerTrailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier.fillMaxWidth().padding(horizontal = Space.l)) {
        if (header != null || headerTrailing != null) {
            Row(Modifier.fillMaxWidth().padding(start = Space.l, end = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                // Como los encabezados de lista de Android: en el color de la tienda, más chicos y firmes
                Text(header.orEmpty(), style = Type.subheadline.copy(fontWeight = FontWeight.SemiBold), color = accent, modifier = Modifier.weight(1f))
                headerTrailing?.invoke()
            }
        }
        CompositionLocalProvider(LocalInGroup provides true) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.card)).background(palette.cell), content = content)
        }
        if (footer != null) {
            Text(footer, style = Type.footnote, color = palette.secondaryLabel, modifier = Modifier.padding(start = Space.l, end = Space.l, top = 6.dp))
        }
    }
}

/** Dentro de un GroupSection: las filas se separan con un hueco, no con una línea */
private val LocalInGroup = staticCompositionLocalOf { false }

/** Hueco entre filas de un grupo, como las listas de ajustes de Android 16 */
private val GROUP_GAP = 3.dp

/** Círculo detrás del ícono de una fila */
private val ROW_ICON_CIRCLE = 36.dp
/** Alto de cada fila de lista: holgado, como los ajustes de Android 16 */
private val ROW_VERTICAL_PADDING = 15.dp

/**
 * Separador entre filas. En un grupo es un hueco del color del fondo (cada fila queda como su propia
 * pieza); fuera de un grupo, una línea fina que empieza donde empieza el texto.
 */
@Composable
fun RowDivider(inset: Dp = Space.l) {
    if (LocalInGroup.current) {
        Spacer(Modifier.fillMaxWidth().height(GROUP_GAP).background(LocalScreenBackground.current ?: LocalPalette.current.groupedBackground))
        return
    }
    // Un píxel exacto del teléfono: nítido en cualquier pantalla
    HorizontalDivider(Modifier.padding(start = inset), thickness = with(LocalDensity.current) { 1.toDp() }, color = LocalPalette.current.separator)
}

/** Fila de lista: ícono, título, detalle y lo de la derecha (valor, flecha o control) */
@Composable
fun GroupRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    subtitle: String? = null,
    value: String? = null,
    valueColor: Color? = null,
    titleColor: Color = LocalPalette.current.label,
    titleStyle: TextStyle = Type.body,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = Space.l, vertical = ROW_VERTICAL_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            // Ícono dentro de un círculo tonal de su mismo color, como en los ajustes de Android 16
            val tint = iconTint ?: accent
            Box(Modifier.size(ROW_ICON_CIRCLE).clip(CircleShape).background(tint.copy(alpha = if (palette.dark) 0.2f else 0.11f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(Space.m + 2.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = titleStyle, color = titleColor)
            if (subtitle != null) Text(subtitle, style = Type.subheadline, color = palette.secondaryLabel)
        }
        if (value != null) {
            Text(value, style = Type.body, color = valueColor ?: palette.secondaryLabel, textAlign = TextAlign.End, modifier = Modifier.padding(start = Space.s))
        }
        trailing?.invoke(this)
        if (chevron) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = palette.tertiaryLabel, modifier = Modifier.padding(start = 4.dp).size(22.dp))
        }
    }
}

/** Interruptor con el color de la tienda */
@Composable
fun AccentSwitch(checked: Boolean, onChange: (Boolean) -> Unit, label: String? = null) {
    val haptic = LocalHaptic.current
    val palette = LocalPalette.current
    Switch(
        checked = checked, onCheckedChange = { haptic(HapticEvent.TOGGLE); onChange(it) },
        // Interruptor de Material 3 en el color de la tienda: encendido lleva la marca dentro de la bola
        thumbContent = if (checked) {
            { Icon(Icons.Rounded.Check, null, tint = accent, modifier = Modifier.size(SwitchDefaults.IconSize)) }
        } else null,
        colors = SwitchDefaults.colors(
            checkedTrackColor = accent, checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent,
            uncheckedTrackColor = palette.fill, uncheckedThumbColor = palette.secondaryLabel, uncheckedBorderColor = palette.tertiaryLabel,
        ),
        modifier = if (label != null) Modifier.semantics { contentDescription = label } else Modifier,
    )
}

/** Fila con interruptor */
@Composable
fun ToggleRow(title: String, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    GroupRow(title, icon = icon, onClick = { onChange(!checked) }) { AccentSwitch(checked, onChange) }
}

/** Fila que elige una opción de un menú (como Picker de iOS): el valor a la derecha */
@Composable
fun <T> PickerRow(
    title: String,
    selected: T,
    options: List<Pair<T, String>>,
    icon: ImageVector? = null,
    placeholder: String = "Elige una",
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        // Como el Picker de iOS: el valor elegido y las flechas van en el color de la tienda
        GroupRow(title, icon = icon, onClick = { open = true }) {
            Text(options.firstOrNull { it.first == selected }?.second ?: placeholder, style = Type.body, color = accent, textAlign = TextAlign.End, modifier = Modifier.padding(start = Space.s))
            Icon(Icons.Rounded.UnfoldMore, null, tint = accent, modifier = Modifier.padding(start = 4.dp).size(18.dp))
        }
        // Como el Picker .menu de iOS: sale a la derecha, donde está el valor, con la marca en el elegido
        GlassMenu(open, { open = false }, alignEnd = true, checks = true) {
            options.forEach { (value, label) ->
                GlassMenuItem(label, { onSelect(value) }, checked = value == selected)
            }
        }
    }
}

/** Opción de una lista de selección única (Picker .inline de iOS): marca a la derecha */
@Composable
fun ChoiceRow(title: String, selected: Boolean, icon: ImageVector? = null, subtitle: String? = null, onClick: () -> Unit) {
    GroupRow(title, icon = icon, subtitle = subtitle, onClick = onClick) {
        if (selected) Icon(Icons.Rounded.Check, "Elegido", tint = accent, modifier = Modifier.size(20.dp))
    }
}

/** Campo de texto dentro de una lista agrupada (como TextField en un Form de iOS) */
@Composable
fun FieldRow(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalize: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    imeAction: ImeAction = ImeAction.Next,
) {
    val palette = LocalPalette.current
    Box(modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).padding(horizontal = Space.l, vertical = 11.dp), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) Text(placeholder, style = Type.body, color = palette.tertiaryLabel, maxLines = maxLines)
        BasicTextField(
            value, onChange,
            textStyle = Type.body.copy(color = palette.label),
            cursorBrush = SolidColor(accent),
            singleLine = maxLines == 1, minLines = minLines, maxLines = maxLines,
            keyboardOptions = KeyboardOptions(
                capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                keyboardType = keyboard, imeAction = imeAction,
            ),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        )
    }
}

/** Fila de dato: etiqueta y valor (LabeledContent de iOS) */
@Composable
fun ValueRow(title: String, value: String, bold: Boolean = false, icon: ImageVector? = null) {
    val palette = LocalPalette.current
    val style = if (bold) Type.headline else Type.body
    GroupRow(title, icon = icon, titleStyle = style) {
        Text(value, style = style, color = if (bold) palette.label else palette.secondaryLabel, textAlign = TextAlign.End)
    }
}

/** Selector segmentado de Material 3: la opción elegida se tiñe del color de la tienda y lleva su marca */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val palette = LocalPalette.current
    val haptic = LocalHaptic.current
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { if (value != selected) haptic(HapticEvent.SELECTION); onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = accent.copy(alpha = if (palette.dark) 0.26f else 0.13f), activeContentColor = palette.label,
                    activeBorderColor = palette.separator, inactiveContainerColor = Color.Transparent,
                    inactiveContentColor = palette.label, inactiveBorderColor = palette.separator,
                ),
                // Con más de 3 opciones no cabe la marca: el tinte basta
                icon = { if (options.size <= 3) SegmentedButtonDefaults.Icon(value == selected, activeContent = { Icon(Icons.Rounded.Check, null, tint = accent, modifier = Modifier.size(SegmentedButtonDefaults.IconSize)) }) },
            ) {
                Text(label, style = Type.footnote.copy(fontWeight = if (value == selected) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
            }
        }
    }
}

/** Estado vacío: ícono grande, título y explicación (como ContentUnavailableView) */
@Composable
fun EmptyState(icon: ImageVector, title: String, message: String? = null, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val palette = LocalPalette.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        // El ícono en un círculo tonal grande del color de la tienda: el vacío se ve cuidado, no roto
        Box(Modifier.size(96.dp).clip(CircleShape).background(accent.copy(alpha = if (palette.dark) 0.2f else 0.1f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(Space.s))
        Text(title, style = Type.title2, color = palette.label, textAlign = TextAlign.Center)
        if (message != null) Text(message, style = Type.subheadline, color = palette.secondaryLabel, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(Space.s))
            action()
        }
    }
}

/** Bloque de esqueleto: gris quieto (sin brillo), se adapta solo al modo oscuro */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, radius: Dp = 10.dp) {
    Box(modifier.clip(RoundedCornerShape(radius)).background(LocalPalette.current.fill))
}

/** Espacio de la barra superior y la inferior en listas desplazables */
fun PaddingValues.plus(top: Dp = 0.dp, bottom: Dp = 0.dp): PaddingValues =
    PaddingValues(top = calculateTopPadding() + top, bottom = calculateBottomPadding() + bottom)

/** Ancho máximo del contenido en tabletas (la app es para teléfono, pero no se estira) */
fun Modifier.readable(): Modifier = widthIn(max = 640.dp)
