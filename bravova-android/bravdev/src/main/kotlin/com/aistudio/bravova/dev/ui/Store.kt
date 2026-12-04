package com.aistudio.bravova.dev.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.dev.domain.Shop
import com.aistudio.bravova.domain.RemoteContent
import com.aistudio.bravova.ui.kit.Brand
import com.aistudio.bravova.ui.kit.Money

/**
 * Lo de la tienda que no es un producto: el aviso de Inicio de BravoVa (horarios, ofertas,
 * cierres), con vista previa, y el costo del envío a domicilio de cada tienda.
 */
@Composable
fun StoreScreen() {
    val store = LocalStore.current
    val notice = store.draft.notice
    // Escribir en un campo vacío crea el aviso (activo, como en iOS)
    val editing = notice ?: RemoteContent.Notice(title = "", message = "", active = true)
    val edit: (RemoteContent.Notice) -> Unit = store::setNotice

    FormScreen(title = "Tienda") {
        section(
            key = "aviso", header = "Aviso de Inicio",
            footer = { Footer("Título hasta 60 letras y mensaje hasta 240. El cliente lo puede cerrar; vuelve a salir si lo cambias.") },
            rows = rows(
                row { ToggleRow("Mostrar en Inicio", notice?.active ?: false) { edit(editing.copy(active = it)) } },
                row { FieldRow(notice?.title.orEmpty(), { edit(editing.copy(title = it)) }, "Título") },
                row { FieldRow(notice?.message.orEmpty(), { edit(editing.copy(message = it)) }, "Mensaje", maxLines = 5) },
            ),
        )
        section(key = "vista", header = "Así se verá en BravoVa", rows = rows(row { NoticePreview(notice) }))
        if (notice != null) {
            section(key = "quitar", rows = rows(row { ButtonRow("Quitar el aviso", destructive = true) { store.setNotice(null) } }))
        }
        section(
            key = "envio", header = "Envío a domicilio",
            footer = {
                Footer("Lo que paga el cliente por llevarle el pedido, hasta ${Money.rd(RemoteContent.MAX_DELIVERY_FEE)}. Vacío: BravoVa dice «Se confirma al entregar». 0: «Gratis».")
            },
            rows = Shop.entries.map { shop -> @Composable { DeliveryFeeRow(shop) } },
        )
    }
}

/** Envío de una tienda: vacío = sin publicar, 0 = gratis */
@Composable
private fun DeliveryFeeRow(shop: Shop) {
    val store = LocalStore.current
    val palette = LocalDevPalette.current
    FormRow {
        Icon(
            if (shop == Shop.BRAVO) Icons.Outlined.ShoppingCart else Icons.Outlined.Pets, null,
            tint = if (shop == Shop.BRAVO) Brand.bravoRed else Brand.arcaTeal, modifier = Modifier.size(22.dp),
        )
        Text(shop.shortName, color = palette.label, fontSize = 17.sp)
        Column(Modifier.weight(1f)) {
            FieldRowBare(
                value = store.deliveryFee(shop)?.toString().orEmpty(),
                onChange = { text -> store.setDeliveryFee(shop, text.filter(Char::isDigit).take(5).toIntOrNull()) },
            )
        }
    }
}

/** El número del envío, alineado a la derecha y sin fila propia */
@Composable
private fun FieldRowBare(value: String, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = TextStyle(
            color = LocalDevPalette.current.label, fontSize = 17.sp, textAlign = TextAlign.End, fontFamily = Inter,
        ),
        cursorBrush = SolidColor(Brand.bravoRed),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterEnd) {
                if (value.isEmpty()) Text("Sin publicar", color = LocalDevPalette.current.tertiaryLabel, fontSize = 17.sp)
                inner()
            }
        },
    )
}

/** Réplica de la tarjeta de aviso de Inicio de BravoVa */
@Composable
fun NoticePreview(notice: RemoteContent.Notice?) {
    val palette = LocalDevPalette.current
    val shown = notice?.takeIf { it.active && (it.title + it.message).isNotBlank() }
    shown?.let { n ->
        Row(
            Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(20.dp))
                .background(Brand.bravoRed.copy(alpha = 0.08f)).padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Filled.Campaign, null, tint = Brand.bravoRed, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (n.title.isNotEmpty()) Text(n.title, color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (n.message.isNotEmpty()) Text(n.message, color = palette.secondaryLabel, fontSize = 15.sp)
            }
            Icon(Icons.Outlined.Close, null, tint = palette.secondaryLabel, modifier = Modifier.size(16.dp))
        }
    } ?: Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Campaign, null, tint = palette.secondaryLabel, modifier = Modifier.size(20.dp))
        Text("  Sin aviso en Inicio", color = palette.secondaryLabel, fontSize = 17.sp)
    }
}
