package com.aistudio.bravova.expressive.ui

import android.provider.Settings as SystemSettings
import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.aistudio.bravova.app.AppState
import com.aistudio.bravova.expressive.R
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.dynamicColorScheme

val LocalApp = staticCompositionLocalOf<AppState> { error("Falta LocalApp") }

/** Colores de marca: nunca cambian. Toda la paleta sale de ellos. */
object BrandSeed {
    val bravoRed = Color(0xFFE21C1B)
    val accentOrange = Color(0xFFF5B335)
}

/**
 * Ajustes propios de BravoVa Expressive. "Reducir movimiento" (lo pide la guía de Google para
 * quien se marea con las animaciones) cambia los resortes expresivos por los estándar.
 */
class ExpressiveSettings(private val app: AppState) {
    var reducedMotion by mutableStateOf(app.prefs.flag(KEY, false))
        private set

    fun changeReducedMotion(value: Boolean) {
        reducedMotion = value
        app.prefs.setFlag(KEY, value)
    }

    private companion object {
        const val KEY = "expressive.movimientoReducido"
    }
}

/**
 * Paleta HCT a partir del rojo Bravo. "Fidelity" respeta el croma de la semilla (TonalSpot lo
 * apagaría). El naranja va como secundario: las acciones clave (Pagar, Enviar, Ver carrito) usan
 * ese contenedor, como pide la guía. Se calcula una vez (by lazy) y la app la prepara en otro hilo
 * al arrancar, para no gastar tiempo del primer cuadro.
 */
object BrandScheme {
    private fun build(dark: Boolean) = dynamicColorScheme(
        seedColor = BrandSeed.bravoRed,
        isDark = dark,
        primary = BrandSeed.bravoRed,
        secondary = BrandSeed.accentOrange,
        // Fidelity giraría el terciario hacia el azul (fuera de la marca): sale del mismo rojo
        tertiary = BrandSeed.bravoRed,
        style = PaletteStyle.Fidelity,
        // En claro, el tono que elige HCT para el primario es más oscuro que el logo: se fija el
        // rojo exacto (el blanco encima cumple contraste AA). En oscuro se queda el tono claro.
        modifyColorScheme = { s -> s.takeIf { dark } ?: s.copy(primary = BrandSeed.bravoRed, onPrimary = Color.White) },
    )

    val light by lazy { build(false) }
    val dark by lazy { build(true) }
}

val LocalExpressiveSettings = staticCompositionLocalOf<ExpressiveSettings> { error("Falta LocalExpressiveSettings") }

/** Google Sans Flex: fuente variable; cada peso es la misma fuente con otro eje "wght" */
private val sansFlex: FontFamily = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map { w ->
        Font(R.font.google_sans_flex, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
    },
)

private val expressiveTypography: Typography = Typography().let { base ->
    Typography(
        displayLarge = base.displayLarge.copy(fontFamily = sansFlex, fontWeight = FontWeight.ExtraBold),
        displayMedium = base.displayMedium.copy(fontFamily = sansFlex, fontWeight = FontWeight.ExtraBold),
        displaySmall = base.displaySmall.copy(fontFamily = sansFlex, fontWeight = FontWeight.Bold),
        headlineLarge = base.headlineLarge.copy(fontFamily = sansFlex, fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontFamily = sansFlex, fontWeight = FontWeight.Bold),
        headlineSmall = base.headlineSmall.copy(fontFamily = sansFlex, fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontFamily = sansFlex, fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontFamily = sansFlex, fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontFamily = sansFlex, fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(fontFamily = sansFlex),
        bodyMedium = base.bodyMedium.copy(fontFamily = sansFlex),
        bodySmall = base.bodySmall.copy(fontFamily = sansFlex),
        labelLarge = base.labelLarge.copy(fontFamily = sansFlex, fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.copy(fontFamily = sansFlex, fontWeight = FontWeight.SemiBold),
        labelSmall = base.labelSmall.copy(fontFamily = sansFlex, fontWeight = FontWeight.Medium),
    )
}

/** Apariencia elegida en Cuenta: "system" | "light" | "dark" (la misma clave que BravoVa) */
private val darkByAppearance: Map<String, Boolean?> = mapOf("light" to false, "dark" to true)

@Composable
fun ExpressiveTheme(content: @Composable () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val settings = remember { ExpressiveSettings(app) }
    val dark = darkByAppearance[app.appearance] ?: isSystemInDarkTheme()
    // "Quitar animaciones" del sistema también cuenta como movimiento reducido
    val systemReduced = remember {
        SystemSettings.Global.getFloat(context.contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val reduced = settings.reducedMotion || systemReduced

    val scheme = if (dark) BrandScheme.dark else BrandScheme.light
    // Íconos de la barra de estado y de navegación según la apariencia de la app (no la del sistema)
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalExpressiveSettings provides settings) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = if (reduced) MotionScheme.standard() else MotionScheme.expressive(),
            typography = expressiveTypography,
            content = content,
        )
    }
}
