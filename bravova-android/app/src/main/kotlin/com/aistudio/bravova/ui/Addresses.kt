package com.aistudio.bravova.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.Places
import com.aistudio.bravova.domain.SavedAddress
import com.aistudio.bravova.ui.kit.BravoMap
import com.aistudio.bravova.ui.kit.EmptyState
import com.aistudio.bravova.ui.kit.FieldRow
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LocalNavigator
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.MapPin
import com.aistudio.bravova.ui.kit.ProminentButton
import com.aistudio.bravova.ui.kit.RowDivider
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.TextAction
import com.aistudio.bravova.ui.kit.ToolbarIcon
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.plus
import kotlinx.coroutines.launch

/** Mis direcciones (Cuenta): casa, trabajo… cada una con su referencia y su punto en el mapa. */
@Composable
fun AddressesScreen() {
    val app = LocalApp.current
    val navigator = LocalNavigator.current
    val all = app.addresses.all
    Screen("Mis direcciones", background = LocalPalette.current.groupedBackground, actions = { ToolbarIcon(Icons.Rounded.Add, "Nueva dirección") { navigator?.push { AddressEditorScreen(null) } } }) { padding ->
        if (all.isEmpty()) {
            EmptyState(Icons.Outlined.LocationOn, "Sin direcciones", "Guarda dónde recibes tus pedidos y marca tu puerta en el mapa.", Modifier.padding(padding)) {
                ProminentButton("Añadir dirección") { navigator?.push { AddressEditorScreen(null) } }
            }
            return@Screen
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l)) {
            item {
                GroupSection(footer = "Toca una dirección para cambiarla.") {
                    all.forEachIndexed { i, address ->
                        if (i > 0) RowDivider()
                        AddressRow(address) { navigator?.push { AddressEditorScreen(address) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddressRow(address: SavedAddress, onClick: () -> Unit) {
    val palette = LocalPalette.current
    GroupRow(address.title, titleStyle = Type.headline, subtitle = address.text, chevron = true, onClick = onClick) {
        if (address.point != null) Icon(Icons.Rounded.Place, "Con punto en el mapa", tint = palette.secondaryLabel, modifier = Modifier.size(18.dp))
    }
}

/**
 * Crear o cambiar una dirección. El punto se marca tocando el mapa, buscando lo escrito o con la
 * ubicación actual; así no depende de cómo se escriba la dirección.
 */
@Composable
fun AddressEditorScreen(address: SavedAddress?, onSave: (SavedAddress) -> Unit = {}) {
    val app = LocalApp.current
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(address ?: SavedAddress(name = "", text = "")) }
    var locating by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    val center = draft.point ?: Places.santoDomingo
    val zoom = if (draft.point == null) 12.0 else 17.0

    val locate = {
        scope.launch {
            locating = true
            val p = Places.currentLocation(context)
            locating = false
            if (p == null) hint = "No se pudo leer tu ubicación. Revisa el permiso en Ajustes › Apps › BravoVa › Ubicación."
            else { draft = draft.copy(point = p); hint = null }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) locate()
        else hint = "Sin permiso de ubicación. Puedes tocar el mapa donde está tu puerta."
    }

    Screen(
        if (address == null) "Nueva dirección" else draft.title, background = LocalPalette.current.groupedBackground,
        actions = {
            TextAction("Guardar", bold = true, enabled = draft.text.isNotBlank()) {
                app.addresses.upsert(draft)
                onSave(draft)
                navigator?.pop()
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(top = padding.calculateTopPadding() + Space.l, bottom = padding.calculateBottomPadding() + Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.xl),
        ) {
            GroupSection {
                FieldRow(draft.name, { draft = draft.copy(name = it) }, "Nombre (Casa, Trabajo…)")
                RowDivider()
                FieldRow(draft.text, { draft = draft.copy(text = it) }, "Dirección: calle, número, sector", minLines = 2, maxLines = 4)
                RowDivider()
                FieldRow(draft.reference, { draft = draft.copy(reference = it) }, "Referencia (ej. frente al colmado, portón verde)", maxLines = 3)
            }
            GroupSection(
                header = "Tu puerta en el mapa",
                footer = hint ?: if (draft.point == null) "Toca el mapa donde está tu puerta. Es opcional, pero evita vueltas."
                else "Punto marcado. Toca otro lugar del mapa para moverlo.",
            ) {
                BravoMap(
                    center, zoom,
                    pins = listOfNotNull(draft.point?.let { MapPin(it, draft.title, accent) }),
                    modifier = Modifier.fillMaxWidth().height(240.dp),
                    onTap = { p ->
                        draft = draft.copy(point = p)
                        app.haptics.play(HapticEvent.ADD_TO_CART)
                    },
                )
                GroupRow("Buscar lo escrito en el mapa", icon = Icons.Outlined.Search, onClick = {
                    if (draft.text.isNotBlank()) scope.launch {
                        val p = Places.find(context, draft.text)
                        if (p == null) hint = "No se encontró en el mapa. Toca el mapa donde está tu puerta."
                        else { draft = draft.copy(point = p); hint = "Revisa que el punto esté en tu puerta; si no, toca el lugar correcto." }
                    }
                })
                RowDivider(inset = 52.dp)
                GroupRow("Usar mi ubicación actual", icon = Icons.Outlined.MyLocation, onClick = {
                    if (!locating) permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) {
                    if (locating) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                }
            }
            if (address != null) {
                GroupSection {
                    GroupRow("Borrar dirección", icon = Icons.Outlined.Delete, iconTint = Color(0xFFFF3B30), titleColor = Color(0xFFFF3B30), onClick = {
                        app.addresses.remove(address.id)
                        navigator?.pop()
                    })
                }
            }
        }
    }
}
