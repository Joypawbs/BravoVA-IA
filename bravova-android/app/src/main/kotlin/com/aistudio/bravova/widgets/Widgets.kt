package com.aistudio.bravova.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.aistudio.bravova.MainActivity
import java.util.Calendar

private val bravoRed = Color(0xFFE1261C)

/** Temas de "Lo del día" de Bravo, de domingo a sábado (los mismos de la app) */
private val dayThemes = listOf(
    "Domingo familiar y de embutidos", "Lunes de frutas y vegetales", "Martes de carnes y mariscos",
    "Miércoles de despensa y bebidas", "Jueves de lácteos y panadería", "Viernes de limpieza y hogar",
    "Sábado de hogar y cuidado personal",
)

private fun open(context: Context, link: String) =
    actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link), context, MainActivity::class.java))

/** "Lo del día": el pasillo destacado de hoy en Supermercados Bravo (cambia cada día) */
class OffersWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val theme = dayThemes[Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1]
        provideContent {
            GlanceTheme {
                Column(
                    GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(20.dp)
                        .padding(14.dp).clickable(open(context, "bravova://ofertas")),
                ) {
                    Text("Lo del día", style = TextStyle(color = ColorProvider(bravoRed), fontSize = 12.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.height(6.dp))
                    Text(theme, maxLines = 3, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.defaultWeight())
                    Text("Toca para ver los productos", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp))
                }
            }
        }
    }
}

/** Tu tarjeta Bravísima a un toque */
class BravisimaWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            Column(
                GlanceModifier.fillMaxSize().background(bravoRed).cornerRadius(20.dp).padding(14.dp)
                    .clickable(open(context, "bravova://bravisima")),
            ) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Bravísima", style = TextStyle(color = ColorProvider(Color.White), fontSize = 17.sp, fontWeight = FontWeight.Bold))
                }
                Spacer(GlanceModifier.height(8.dp))
                Stripes()
                Spacer(GlanceModifier.defaultWeight())
                Text("Muestra tu tarjeta en caja", style = TextStyle(color = ColorProvider(Color.White.copy(alpha = 0.85f)), fontSize = 11.sp, fontWeight = FontWeight.Medium))
            }
        }
    }

    /** Franjas tipo código de barras (decorativas) */
    @Composable
    private fun Stripes() {
        Row(GlanceModifier.height(26.dp)) {
            repeat(22) { i ->
                Box(GlanceModifier.width(if (i % 3 == 0) 3.dp else 1.5.dp).height(26.dp).background(Color.White)) {}
                Spacer(GlanceModifier.width(2.dp))
            }
        }
    }
}

class OffersWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OffersWidget()
}

class BravisimaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BravisimaWidget()
}
