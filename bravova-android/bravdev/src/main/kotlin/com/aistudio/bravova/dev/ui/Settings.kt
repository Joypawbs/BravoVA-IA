package com.aistudio.bravova.dev.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.dev.BuildConfig
import com.aistudio.bravova.dev.adapters.tokenHint
import com.aistudio.bravova.domain.CloudData
import com.aistudio.bravova.ui.kit.Brand
import kotlinx.coroutines.launch

/** Token de GitHub (solo en este teléfono), a dónde se publica y cómo llega a BravoVa */
@Composable
fun SettingsScreen(lockNow: () -> Unit) {
    val store = LocalStore.current
    val palette = LocalDevPalette.current
    val uri = LocalUriHandler.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var newToken by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val error = MaterialTheme.colorScheme.error

    fun save() {
        keyboard?.hide()
        scope.launch {
            checking = true
            val failure = store.saveToken(newToken)
            newToken = ""
            checking = false
            result = failure?.let { false to it.message } ?: (true to "Listo: puede publicar en ${CloudData.REPO}.")
        }
    }

    FormScreen(title = "Ajustes") {
        section(
            key = "token", header = "Token de GitHub",
            footer = { Footer("Se guarda cifrado solo en este teléfono. Sin token, BravDev muestra lo publicado pero no puede publicar.") },
            rows = rows(
                row(store.hasToken) { LabeledRow("Token guardado", tokenHint(store.token) ?: "••••") },
                row(store.hasToken) {
                    ButtonRow("Quitar el token", destructive = true) {
                        store.removeToken()
                        result = null
                    }
                },
                row(!store.hasToken) {
                    FieldRow(
                        newToken, { newToken = it.trim() }, "Pega aquí el token",
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        visual = PasswordVisualTransformation(),
                    )
                },
                row(!store.hasToken) {
                    FormRow(onClick = ::save.takeIf { newToken.isNotBlank() && !checking }) {
                        Text(
                            "Guardar y comprobar", fontSize = 17.sp, modifier = Modifier.weight(1f),
                            color = if (newToken.isNotBlank() && !checking) Brand.bravoRed else palette.tertiaryLabel,
                        )
                        if (checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                },
                result?.let { (ok, text) ->
                    row {
                        FormRow {
                            Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning, null, tint = if (ok) Brand.positive else error, modifier = Modifier.size(18.dp))
                            Text(text, color = if (ok) Brand.positive else error, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        }
                    }
                },
            ),
        )
        section(
            key = "seguridad", header = "Seguridad",
            footer = { Footer("Aunque alguien tenga tu teléfono desbloqueado, no puede abrir BravDev ni publicar sin tu huella, tu cara o tu código.") },
            rows = rows(
                row { IconRow(Icons.Outlined.Shield, "Pide la huella, la cara o el código del teléfono al abrir y al volver a la app") },
                row { ButtonRow("Bloquear ahora", icon = Icons.Outlined.Lock, onClick = lockNow) },
            ),
        )
        section(
            key = "como", header = "Cómo crear el token",
            rows = rows(
                row { StepRow(1, "Abre GitHub › Fine-grained tokens › Generate new token.") },
                row { StepRow(2, "En Repository access elige «Only select repositories» y marca ${CloudData.REPO}.") },
                row { StepRow(3, "En Permissions pulsa «Add permissions», busca Contents, márcalo y cámbialo a «Read and write». Nada más.") },
                row { StepRow(4, "Ponle vencimiento (por ejemplo 90 días), créalo y pégalo arriba.") },
                row { ButtonRow("Abrir GitHub") { uri.openUri(CREATE_TOKEN_URL) } },
            ),
        )
        section(
            key = "donde", header = "Dónde se publica",
            footer = { Footer("Es un repositorio solo de datos: el token no puede tocar el código de BravoVa.") },
            rows = rows(
                row { LabeledRow("Repositorio", "${CloudData.OWNER}/${CloudData.REPO}") },
                row { LabeledRow("Archivo", CloudData.PATH) },
                row { ButtonRow("Ver en GitHub") { uri.openUri(WEB_URL) } },
            ),
        )
        section(
            key = "que", header = "Qué cambia sin reinstalar",
            rows = rows(
                row { IconRow(Icons.Outlined.Sell, "Precios, nombres y etiquetas") },
                row { IconRow(Icons.Outlined.Visibility, "Ocultar o mostrar productos") },
                row { IconRow(Icons.Outlined.Campaign, "Aviso en Inicio") },
                row {
                    IconRow(
                        Icons.Outlined.SystemUpdate, "Pantallas y funciones nuevas necesitan una versión nueva de la app",
                        tint = palette.secondaryLabel, textColor = palette.secondaryLabel,
                    )
                },
            ),
        )
        section(
            key = "version",
            footer = { Footer("BravDev · Diseñado por BravoVa en RD. Expertos en desarrollar barato.") },
            rows = rows(
                row { LabeledRow("Versión", BuildConfig.VERSION_NAME) },
                row { LabeledRow("Catálogo de la app", "${store.catalog.bravo.size + store.catalog.arca.size} productos") },
            ),
        )
    }
}

private const val CREATE_TOKEN_URL = "https://github.com/settings/personal-access-tokens/new"
private const val WEB_URL = "https://github.com/${CloudData.OWNER}/${CloudData.REPO}"
