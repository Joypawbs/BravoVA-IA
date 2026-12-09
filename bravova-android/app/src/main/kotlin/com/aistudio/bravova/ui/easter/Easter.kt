package com.aistudio.bravova.ui.easter

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.adapters.ChipNote
import com.aistudio.bravova.adapters.ChipSynth
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.domain.folded
import kotlinx.coroutines.delay

/**
 * Huevos de pascua (Undertale / Deltarune), iguales a la 3.1 y a iOS: se activan escribiendo la
 * palabra en un buscador o en Bravo IA. 5 toques seguidos al logo muestran las huellitas.
 */
object Easter {
    var line by mutableStateOf<String?>(null)
        private set
    var serial by mutableIntStateOf(0)
        private set
    var pawVisible by mutableStateOf(false)
        private set
    /** Enlace del huevo que se ve (si tiene) */
    var link by mutableStateOf<String?>(null)
        private set
    /** Vibración de festejo (la pone la app al arrancar) */
    var celebrate: (HapticEvent) -> Unit = {}
    private var lastLine = ""
    private var taps = 0
    private var lastTap = 0L

    /** Revisa lo escrito; si es un huevo lo dispara y devuelve true */
    fun check(query: String): Boolean {
        val q = query.trim().folded
        val egg = if (q.isEmpty()) null else EASTER_EGGS.firstOrNull { q in it.keywords }
        if (egg == null) {
            lastLine = ""
            return false
        }
        if (egg.line == lastLine) return true
        lastLine = egg.line
        serial++
        line = egg.line
        link = egg.link
        egg.effect?.let { EasterEffects.start(it, egg.particles) }
        ChipSynth.play(egg.sound)
        celebrate(HapticEvent.CELEBRATE)
        return true
    }

    /** El tiempo que se ve la frase: lo que dura el efecto, y nunca menos de 4 s */
    internal fun lineDuration(): Long = maxOf(EasterEffects.active?.durationMs ?: 4_000, 4_000)

    internal fun hideLine(mine: Int) {
        if (serial == mine) line = null
    }

    /** 5 toques seguidos al logo (menos de 3 s entre cada uno) muestran las huellitas */
    fun logoTapped() {
        val now = System.currentTimeMillis()
        taps = if (now - lastTap <= 3_000) taps + 1 else 1
        lastTap = now
        if (taps >= 5) {
            taps = 0
            pawVisible = true
            ChipSynth.play(listOf(ChipNote("A4", 90, slide = 5f), ChipNote("-", 60), ChipNote("A4", 90, slide = 5f)))
        }
    }

    fun dismissPaw() {
        pawVisible = false
    }
}

/** Capa de los huevos: efecto, frase y huellitas. Solo las huellitas reciben toques. */
@Composable
fun EasterOverlay() {
    val serial = Easter.serial
    LaunchedEffect(serial) {
        if (Easter.line == null) return@LaunchedEffect
        delay(Easter.lineDuration())
        Easter.hideLine(serial)
    }
    Box(Modifier.fillMaxSize()) {
        EasterEffectsOverlay()
        AnimatedVisibility(Easter.line != null, enter = fadeIn(tween(350)), exit = fadeOut(tween(600)), modifier = Modifier.align(Alignment.BottomCenter)) {
            var shown by remember { mutableStateOf("") }
            Easter.line?.let { shown = it }
            val uri = LocalUriHandler.current
            val open = Easter.link?.let { url -> Modifier.clickable(role = Role.Button) { uri.openUri(url) } } ?: Modifier
            DialogBox(shown, Modifier.padding(bottom = 110.dp).then(open))
        }
        AnimatedVisibility(Easter.pawVisible, enter = fadeIn(tween(300)), exit = fadeOut(tween(300))) { PawWalk() }
    }
}

/** Cuadro de diálogo de 8 bits: negro, borde blanco, letra monoespaciada */
@Composable
private fun DialogBox(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 16.sp, lineHeight = 22.sp, color = Color.White),
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp)
            .background(Color.Black, RoundedCornerShape(4.dp))
            .border(3.dp, Color.White, RoundedCornerShape(4.dp))
            .padding(16.dp),
    )
}

/** Huellitas que cruzan la pantalla y el aviso del perro molesto; un toque las cierra */
@Composable
private fun PawWalk() {
    val clock = rememberInfiniteTransition(label = "huellitas")
    val walk by clock.animateFloat(0f, 1f, infiniteRepeatable(tween(5_200, easing = LinearEasing), RepeatMode.Restart), label = "paso")
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.12f))
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { Easter.dismissPaw() }
            .semantics { contentDescription = "Un perro molesto se echó a dormir sobre el logo. Toca para despertarlo." },
    ) {
        Layout(content = {
            repeat(9) { i ->
                val t = i / 8f
                val phase = ((walk - t * 0.7f) * 3f).coerceIn(0f, 1f)
                val alpha = if (phase <= 0f) 0f else (1f - maxOf(phase - 0.15f, 0f)).coerceIn(0f, 1f)
                Icon(Icons.Rounded.Pets, null, tint = Color(0xFF3A2E2A).copy(alpha = 0.75f),
                    modifier = Modifier.alpha(alpha).rotate(35f).padding(1.dp))
            }
        }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
            val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeables.forEachIndexed { i, p ->
                    val t = i / 8f
                    val x = constraints.maxWidth * (0.08f + 0.78f * t) + (if (i % 2 == 0) -9 else 9) * density - p.width / 2
                    val y = constraints.maxHeight * (0.82f - 0.6f * t) - p.height / 2
                    p.place(x.toInt(), y.toInt())
                }
            }
        }
        DialogBox(
            "* (Un perro molesto se echó a dormir sobre el logo.)\n* Toca para despertarlo.",
            Modifier.align(Alignment.BottomCenter).padding(bottom = 120.dp),
        )
    }
}
