package com.aistudio.bravova.dev.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NoEncryption
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.dev.app.AppLock
import com.aistudio.bravova.dev.app.DevStore
import com.aistudio.bravova.ui.kit.Brand

/** El estado de BravDev, a mano en cualquier pantalla */
val LocalStore = staticCompositionLocalOf<DevStore> { error("Sin DevStore") }

/** Las hojas y diálogos van en su propia ventana: mientras está bloqueada, no se muestran */
val LocalUnlocked = compositionLocalOf { true }

/** Pestañas de BravDev ("aviso" se queda como nombre interno de Tienda, igual que en iOS) */
enum class DevTab(val raw: String, val title: String, val icon: ImageVector) {
    PRODUCTOS("productos", "Productos", Icons.Outlined.Inventory2),
    AVISO("aviso", "Tienda", Icons.Outlined.Storefront),
    PUBLICAR("publicar", "Publicar", Icons.Outlined.CloudUpload),
    AJUSTES("ajustes", "Ajustes", Icons.Outlined.Settings);

    companion object {
        fun named(raw: String?): DevTab? = entries.firstOrNull { it.raw == raw }
    }
}

/** Argumentos de las capturas del CI (adb shell am start ... --es tab publicar --es sku BRV-001) */
data class LaunchArguments(val tab: DevTab?, val sku: String?)

@Composable
fun DevRoot(store: DevStore, lock: AppLock, arguments: LaunchArguments, unlock: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(arguments.tab ?: DevTab.PRODUCTOS) }
    val holder = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val unlocked = lock.isUnlocked
    val palette = LocalDevPalette.current

    LaunchedEffect(Unit) { store.reload() }
    // Al bloquear se cierra el teclado, para que no quede flotando encima del candado
    LaunchedEffect(unlocked) { if (!unlocked) focus.clearFocus(force = true) }

    Box(Modifier.fillMaxSize().background(palette.background)) {
        CompositionLocalProvider(LocalStore provides store, LocalUnlocked provides unlocked) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    holder.SaveableStateProvider(tab.raw) {
                        when (tab) {
                            DevTab.PRODUCTOS -> ProductsScreen(arguments.sku)
                            DevTab.AVISO -> StoreScreen()
                            DevTab.PUBLICAR -> PublishScreen()
                            DevTab.AJUSTES -> SettingsScreen(lockNow = lock::lock)
                        }
                    }
                }
                TabBar(tab, store.changes.size) { tab = it }
            }
        }
        // Debajo del candado la app sigue viva (no se pierde lo que se estaba escribiendo),
        // pero no se ve ni se puede tocar
        if (!unlocked) LockScreen(lock.state, unlock)
    }
}

@Composable
private fun TabBar(selected: DevTab, pending: Int, onSelect: (DevTab) -> Unit) {
    val palette = LocalDevPalette.current
    NavigationBar(containerColor = palette.cell, tonalElevation = 0.dp) {
        DevTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = {
                    BadgedBox(badge = { if (tab == DevTab.PUBLICAR && pending > 0) Badge(containerColor = Brand.bravoRed) { Text("$pending") } }) {
                        Icon(tab.icon, null)
                    }
                },
                label = { Text(tab.title, fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Brand.bravoRed, selectedTextColor = Brand.bravoRed,
                    indicatorColor = palette.fill, unselectedIconColor = palette.secondaryLabel, unselectedTextColor = palette.secondaryLabel,
                ),
            )
        }
    }
}

/** Pantalla del candado, opaca de borde a borde: ningún toque pasa a la app de abajo */
@Composable
private fun LockScreen(state: AppLock.State, unlock: () -> Unit) {
    val palette = LocalDevPalette.current
    val unavailable = state == AppLock.State.UNAVAILABLE
    Column(
        Modifier.fillMaxSize().background(palette.background)
            .clickable(interactionSource = MutableInteractionSource(), indication = null) {}
            .statusBarsPadding().navigationBarsPadding().padding(horizontal = 32.dp).padding(bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(84.dp).clip(RoundedCornerShape(22.dp)).background(Brand.bravoRed), contentAlignment = Alignment.Center) {
            Icon(if (unavailable) Icons.Filled.NoEncryption else Icons.Filled.Lock, null, tint = Color.White, modifier = Modifier.size(38.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("BravDev", color = palette.label, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(
                if (unavailable) "Este teléfono no tiene bloqueo de pantalla. Actívalo en Ajustes › Seguridad para usar BravDev."
                else "Bloqueada para proteger la tienda. Se abre con tu huella, tu cara o el código de este teléfono.",
                color = palette.secondaryLabel, fontSize = 15.sp, textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.weight(1f))
        if (!unavailable) {
            val enabled = state != AppLock.State.CHECKING
            Box(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(CircleShape)
                    .background(if (enabled) Brand.bravoRed else Brand.bravoRed.copy(alpha = 0.5f))
                    .clickable(enabled = enabled, onClick = unlock),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LockOpen, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Gap(8.dp)
                    Text("Desbloquear", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Text("Diseñado por BravoVa en RD", color = palette.tertiaryLabel, fontSize = 12.sp)
    }
}
