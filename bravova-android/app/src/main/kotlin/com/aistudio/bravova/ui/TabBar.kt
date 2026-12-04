package com.aistudio.bravova.ui

import com.aistudio.bravova.adapters.HapticEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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

private data class TabItem(val tab: AppTab, val title: String, val icon: ImageVector)

private val tabs = listOf(
    TabItem(AppTab.HOME, "Inicio", Icons.Filled.Home),
    TabItem(AppTab.CATALOG, "Catálogo", Icons.Rounded.GridView),
    TabItem(AppTab.BRAVIA, "Brav IA", Icons.Filled.AutoAwesome),
    TabItem(AppTab.BRAVISIMA, "Bravísima", Icons.Filled.CreditCard),
    TabItem(AppTab.ACCOUNT, "Cuenta", Icons.Filled.AccountCircle),
)

/** Alto de la barra de pestañas flotante (sin contar la barra de navegación del sistema) */
val TAB_BAR_HEIGHT = 64.dp

/**
 * Las 5 pestañas en una barra flotante desenfocada (lo que en iOS 26 es Liquid Glass). La pestaña
 * elegida lleva una píldora del color de la tienda.
 */
@Composable
fun TabBar(selected: AppTab, haze: HazeState, modifier: Modifier = Modifier, onSelect: (AppTab) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val palette = LocalPalette.current
    val haptic = LocalHaptic.current
    Row(
        modifier.fillMaxWidth().padding(horizontal = 14.dp).height(TAB_BAR_HEIGHT)
            .glass(RoundedCornerShape(50), haze, floating = true)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { item ->
            val on = item.tab == selected
            // Como iOS 26: píldora gris neutra en la elegida, ícono y texto del color de la tienda;
            // las demás en el color del texto, con el ícono relleno
            val pill by animateColorAsState(if (on) palette.label.copy(alpha = if (palette.dark) 0.14f else 0.07f) else Color.Transparent, Motion.snappy(), label = "tab")
            val tint by animateColorAsState(if (on) accent else palette.label, Motion.snappy(), label = "tabTint")
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50)).background(pill)
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { if (!on) haptic(HapticEvent.SELECTION); onSelect(item.tab) }
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(item.icon, null, tint = tint, modifier = Modifier.size(26.dp))
                    Text(item.title, style = Type.caption.copy(fontSize = Type.caption.fontSize * 0.88f, fontWeight = FontWeight.Medium), color = tint, maxLines = 1)
                }
            }
        }
    }
}
