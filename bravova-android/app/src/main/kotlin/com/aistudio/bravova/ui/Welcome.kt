package com.aistudio.bravova.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Motion
import com.aistudio.bravova.ui.kit.PickerRow
import com.aistudio.bravova.ui.kit.TextAction
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.logo
import com.aistudio.bravova.ui.kit.pressable
import com.aistudio.bravova.ui.kit.surface
import com.aistudio.bravova.ui.kit.accent as storeAccent

/** Bienvenida (solo la primera vez): elegir tienda y sucursal, y entrar */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val app = LocalApp.current
    val palette = LocalPalette.current
    var branch by rememberStored("entrega.sucursal", "")
    val branches = Catalog.shared.bravoBranches

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Bienvenido a BravoVa", style = Type.largeTitle, color = palette.label)
            Text("Tu súper y tu tienda de mascotas, con Bravo IA para armar la compra.", style = Type.body, color = palette.secondaryLabel)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("¿Dónde compras?", style = Type.headline, color = palette.label)
            StoreMode.entries.forEach { mode -> StoreChoice(mode, selected = app.store == mode) { app.switchStore(mode) } }
        }
        if (app.store == StoreMode.BRAVO && branches.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tu sucursal", style = Type.headline, color = palette.label)
                Column(Modifier.fillMaxWidth().surface(12.dp)) {
                    PickerRow("Sucursal", branch, listOf("" to "Elegir después") + branches.map { it to it }) { branch = it }
                }
            }
        }
        // Como en iOS: entrar con Google cierra la bienvenida sola; "invitado" entra sin cuenta
        LaunchedEffect(app.auth.user?.uid) { if (app.auth.user != null) onDone() }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GoogleSignInButton(Modifier.fillMaxWidth())
            TextAction("Entrar como invitado", Modifier.padding(top = 4.dp), bold = true, onClick = onDone)
            SignInError(app.auth)
        }
        Text(
            "Con tu cuenta, tus pedidos y puntos te siguen entre Android y iPhone. Tus listas y conversaciones se guardan en este teléfono.",
            style = Type.footnote, color = palette.secondaryLabel,
        )
    }
}

@Composable
private fun StoreChoice(mode: StoreMode, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    val stroke by animateColorAsState(if (selected) mode.storeAccent else Color.Transparent, Motion.fade(), label = "borde")
    Row(
        Modifier.fillMaxWidth().surface(16.dp).border(2.dp, stroke, shape)
            .pressable(label = mode.title, onClick = onClick)
            .semantics { this.selected = selected; role = Role.RadioButton }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Image(painterResource(mode.logo), null, Modifier.size(72.dp, 30.dp), contentScale = ContentScale.Fit)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(mode.title, style = Type.subheadline, color = palette.label)
            Text(mode.subtitle, style = Type.caption, color = palette.secondaryLabel)
        }
        Icon(
            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
            tint = if (selected) mode.storeAccent else palette.tertiaryLabel, modifier = Modifier.size(26.dp),
        )
    }
}
