package com.aistudio.bravova.ui

import com.aistudio.bravova.adapters.HapticEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.app.AppTab
import com.aistudio.bravova.ui.kit.LocalHaptic
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Motion
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.glass
import dev.chrisbanes.haze.HazeState

/** Cada pestaña lleva su ícono relleno (elegida) y de contorno (las demás), como en Material 3 */
private data class TabItem(val tab: AppTab, val title: String, val on: ImageVector, val off: ImageVector)

private val tabs = listOf(
    TabItem(AppTab.HOME, "Inicio", Icons.Filled.Home, Icons.Outlined.Home),
    TabItem(AppTab.CATALOG, "Catálogo", Icons.Rounded.GridView, Icons.Outlined.GridView),
    TabItem(AppTab.BRAVIA, "Bravo IA", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    TabItem(AppTab.BRAVISIMA, "Bravísima", Icons.Filled.CreditCard, Icons.Outlined.CreditCard),
    TabItem(AppTab.ACCOUNT, "Cuenta", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle),
)

/** Alto de la barra de pestañas flotante (sin contar la barra de navegación del sistema) */
val TAB_BAR_HEIGHT = 64.dp

/** Píldora detrás del ícono de la pestaña elegida (indicador de Material 3) */
private val INDICATOR_WIDTH = 56.dp
private val INDICATOR_HEIGHT = 30.dp

/**
 * Las 5 pestañas en una cápsula flotante (la esencia de iOS 26) con el lenguaje de Android: la
 * elegida lleva una píldora del color de la tienda detrás del ícono, que se estira al elegirla.
 */
@Composable
fun TabBar(selected: AppTab, haze: HazeState, modifier: Modifier = Modifier, onSelect: (AppTab) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val palette = LocalPalette.current
    val haptic = LocalHaptic.current
    Row(
        modifier.fillMaxWidth().padding(horizontal = 14.dp).height(TAB_BAR_HEIGHT)
            .glass(RoundedCornerShape(50), haze, floating = true)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { item ->
            val on = item.tab == selected
            val pill by animateColorAsState(if (on) accent.copy(alpha = if (palette.dark) 0.26f else 0.13f) else Color.Transparent, Motion.snappy(), label = "tab")
            val pillWidth by animateDpAsState(if (on) INDICATOR_WIDTH else INDICATOR_HEIGHT, Motion.snappy(), label = "tabWidth")
            val tint by animateColorAsState(if (on) accent else palette.secondaryLabel, Motion.snappy(), label = "tabTint")
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50))
                    .clickable(remember { MutableInteractionSource() }, indication = ripple(color = accent), role = Role.Tab) {
                        if (!on) haptic(HapticEvent.SELECTION)
                        onSelect(item.tab)
                    }
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(pillWidth).height(INDICATOR_HEIGHT).clip(RoundedCornerShape(50)).background(pill), contentAlignment = Alignment.Center) {
                        Icon(if (on) item.on else item.off, null, tint = tint, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        item.title,
                        style = Type.caption.copy(fontSize = Type.caption.fontSize * 0.88f, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
                        color = if (on) palette.label else palette.secondaryLabel, maxLines = 1,
                    )
                }
            }
        }
    }
}
