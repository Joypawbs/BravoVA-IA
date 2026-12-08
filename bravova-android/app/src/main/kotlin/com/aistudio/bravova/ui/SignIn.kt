package com.aistudio.bravova.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.aistudio.bravova.adapters.AuthService
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.glassCapsule
import com.aistudio.bravova.ui.kit.pressable
import kotlinx.coroutines.launch

/*
 * Inicio de sesión, igual que en iOS: con cuenta se ve nombre, correo y foto; sin cuenta, el botón
 * "Continuar con Google" de vidrio. Con la cuenta, los pedidos (y los puntos) se sincronizan.
 */

/** Botón de vidrio "Continuar con Google" (en iOS: .glass con g.circle.fill). */
@Composable
fun GoogleSignInButton(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val auth = app.auth
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier
            .defaultMinSize(minHeight = 50.dp)
            .glassCapsule()
            .pressable(!auth.busy, label = "Continuar con Google") {
                scope.launch { auth.signInWithGoogle(context.findActivity() ?: context) }
            }
            .alpha(if (auth.busy) 0.6f else 1f)
            .padding(horizontal = Space.xl),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(auth.busy, label = "google") { busy ->
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = accent, strokeWidth = 2.dp)
            else GoogleMark(accent)
        }
        Spacer(Modifier.width(Space.s))
        Text("Continuar con Google", style = Type.headline, color = accent)
    }
}

/** La "G" en un círculo lleno, como el símbolo g.circle.fill de iOS. */
@Composable
private fun GoogleMark(color: Color) {
    Box(Modifier.size(20.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Text("G", style = Type.caption.copy(fontWeight = FontWeight.Bold), color = Color.White)
    }
}

/** Mensaje de error del inicio de sesión (rojo, con triángulo). */
@Composable
fun SignInError(auth: AuthService, modifier: Modifier = Modifier) {
    val message = auth.errorMessage ?: return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.WarningAmber, null, tint = Color(0xFFFF3B30), modifier = Modifier.size(16.dp))
        Text(message, style = Type.footnote, color = Color(0xFFFF3B30))
    }
}

/** Sección de Cuenta: perfil con cerrar sesión, o el botón para entrar. */
@Composable
fun AccountSessionSection() {
    val app = LocalApp.current
    val auth = app.auth
    val scope = rememberCoroutineScope()
    val user = auth.user
    if (user != null) {
        GroupSection {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), verticalAlignment = Alignment.CenterVertically) {
                Avatar(user.photo)
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(user.name.ifBlank { "Tu cuenta" }, style = Type.headline, color = LocalPalette.current.label)
                    if (user.email.isNotBlank()) Text(user.email, style = Type.subheadline, color = LocalPalette.current.secondaryLabel)
                    Text("Con ${user.provider}", style = Type.caption, color = LocalPalette.current.secondaryLabel)
                }
            }
            GroupRow("Cerrar sesión", titleColor = Color(0xFFFF3B30), chevron = false, onClick = {
                app.signOut()
                scope.launch { auth.forgetChosenAccount() }
            })
        }
    } else {
        GroupSection(header = "Inicia sesión", footer = "Con tu cuenta, tus pedidos y puntos Bravísima son los mismos en Android y en iPhone. Sin cuenta se guardan solo en este teléfono.") {
            Column(Modifier.padding(Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                GoogleSignInButton(Modifier.fillMaxWidth())
                SignInError(auth)
            }
        }
    }
}

@Composable
private fun Avatar(photo: String?) {
    val modifier = Modifier.size(52.dp).clip(CircleShape)
    if (photo == null) {
        Icon(Icons.Rounded.AccountCircle, null, tint = LocalPalette.current.secondaryLabel, modifier = modifier)
    } else {
        AsyncImage(photo, null, modifier, contentScale = ContentScale.Crop)
    }
}
