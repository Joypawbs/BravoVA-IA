package com.aistudio.bravova.ui.kit

import com.aistudio.bravova.adapters.HapticEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/*
 * Menú flotante como los de iOS 26: sale del botón que lo abre (crece desde esa esquina), es de
 * vidrio desenfocado con esquinas grandes, cada opción lleva su ícono a la derecha y, si se elige
 * una entre varias, la marca a la izquierda. Tocar fuera lo cierra; elegir una opción también.
 */

private val MenuShape = RoundedCornerShape(26.dp)

/** Lo cierra al elegir una opción (lo usan las filas del menú) */
private val LocalMenuDismiss = staticCompositionLocalOf<() -> Unit> { {} }
/** Si alguna fila lleva marca, todas dejan su lugar para que los textos queden alineados */
private val LocalMenuChecks = staticCompositionLocalOf { false }

/**
 * Menú de vidrio anclado al elemento que lo contiene (ponlo dentro del mismo Box que el botón).
 * [alignEnd]: sale alineado a la derecha del botón (botones de la barra a la derecha).
 * [checks]: alguna opción lleva marca de elegida.
 */
@Composable
fun GlassMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    alignEnd: Boolean = false,
    checks: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = expanded
    if (!visible.currentState && !visible.targetState) return
    val density = LocalDensity.current
    val position = remember(alignEnd, density) { MenuPosition(alignEnd, density) }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val origin = TransformOrigin(if (alignEnd) 1f else 0f, if (position.above) 1f else 0f)
        AnimatedVisibility(
            visible,
            enter = fadeIn(tween(140)) + scaleIn(spring(dampingRatio = 0.78f, stiffness = 520f), initialScale = 0.4f, transformOrigin = origin),
            exit = fadeOut(tween(140)) + scaleOut(tween(160), targetScale = 0.6f, transformOrigin = origin),
        ) {
            CompositionLocalProvider(LocalMenuDismiss provides onDismiss, LocalMenuChecks provides checks) {
                Column(
                    Modifier.padding(8.dp)
                        .shadow(28.dp, MenuShape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.22f))
                        .glass(MenuShape)
                        .width(IntrinsicSize.Max)
                        .widthIn(min = 230.dp, max = 300.dp)
                        .padding(vertical = 8.dp),
                    content = content,
                )
            }
        }
    }
}

/** Opción del menú: texto (y subtítulo) a la izquierda, ícono a la derecha, marca si está elegida */
@Composable
fun GlassMenuItem(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    subtitle: String? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    destructive: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val dismiss = LocalMenuDismiss.current
    val haptic = LocalHaptic.current
    val color = if (destructive) Color(0xFFFF3B30) else palette.label
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp)
            .pressable(enabled, label = text) { haptic(HapticEvent.SELECTION); dismiss(); onClick() }
            .alpha(if (enabled) 1f else 0.35f)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (LocalMenuChecks.current) {
            Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                if (checked) Icon(Icons.Rounded.Check, "Elegido", tint = color, modifier = Modifier.size(18.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(text, style = Type.body, color = color)
            if (subtitle != null) Text(subtitle, style = Type.footnote, color = palette.secondaryLabel)
        }
        when {
            trailing != null -> trailing()
            icon != null -> Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        }
    }
}

/** Separación entre grupos de opciones (la franja gruesa de los menús de iOS) */
@Composable
fun GlassMenuDivider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(6.dp).background(LocalPalette.current.fill.copy(alpha = 0.5f)))
}

/** Debajo del botón si cabe; si no, encima. Nunca se sale de la pantalla. */
private class MenuPosition(private val alignEnd: Boolean, density: Density) : PopupPositionProvider {
    private val gap = with(density) { 2.dp.roundToPx() }
    var above = false
        private set

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = if (alignEnd) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val below = anchorBounds.bottom + gap
        above = below + popupContentSize.height > windowSize.height
        val y = if (above) (anchorBounds.top - gap - popupContentSize.height).coerceAtLeast(0) else below
        return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)), y)
    }
}
