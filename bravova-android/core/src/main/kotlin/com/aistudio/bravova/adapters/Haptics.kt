package com.aistudio.bravova.adapters

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager

/** Momentos de la app que se sienten en la mano (los mismos de iOS) */
enum class HapticEvent {
    /** Producto al carrito: toque firme y un rebote corto, como algo que cae en la cesta */
    ADD_TO_CART,
    /** Quitar uno: toque suave y apagado */
    REMOVE_FROM_CART,
    /** "Agregar todo": cascada de toques que suben, uno por producto */
    BULK_ADD,
    /** Pedido confirmado: crece y remata con un golpe claro */
    ORDER_PLACED,
    /** Cambio de tienda: dos toques, nítido y luego redondo */
    STORE_SWITCH,
    /** Bravo IA terminó de escribir: un toque leve */
    REPLY_DONE,
    /** El pedido avanzó de etapa: doble toque */
    STAGE_CHANGE,
    /** Favorito: latido */
    FAVORITE,
    /** Huevo de pascua o logro: ráfaga brillante */
    CELEBRATE,
    /** Elegir algo (día, estrellas, opción de un menú, pestaña): el tic de selección de iOS */
    SELECTION,
    /** Interruptor: un clic corto, como el UISwitch */
    TOGGLE,
    /** Algo quedó guardado o encontrado: dos toques que suben, como .success de iOS */
    SUCCESS,
    /** Toque ligero (deshacer), como .impact(weight: .light) */
    LIGHT,
    /** Mantener presionado para la vista rápida: un golpe medio, como el menú contextual de iOS */
    LONG_PRESS,
}

/**
 * Vibración con primitivas del motor háptico de Android (VibrationEffect.Composition): cada
 * momento tiene su propio patrón, como los de Core Haptics en iOS. Los teléfonos que no tienen
 * esas primitivas usan el efecto del sistema más parecido; sin motor de vibración no se hace nada.
 */
class Haptics(context: Context, private val enabled: () -> Boolean) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
    }

    /** Un toque: primitiva, intensidad (0–1) y espera antes de él (ms) */
    private data class Tap(val primitive: Int, val scale: Float, val delay: Int = 0)

    private val patterns: Map<HapticEvent, List<Tap>> = mapOf(
        HapticEvent.ADD_TO_CART to listOf(Tap(Composition.PRIMITIVE_CLICK, 0.8f), Tap(Composition.PRIMITIVE_TICK, 0.45f, 70)),
        HapticEvent.REMOVE_FROM_CART to listOf(Tap(lowTick(), 0.6f)),
        HapticEvent.BULK_ADD to (0 until 5).map { Tap(Composition.PRIMITIVE_TICK, 0.35f + it * 0.13f, if (it == 0) 0 else 55) } +
            Tap(Composition.PRIMITIVE_QUICK_RISE, 0.35f, 40),
        HapticEvent.ORDER_PLACED to listOf(Tap(Composition.PRIMITIVE_SLOW_RISE, 0.7f), Tap(Composition.PRIMITIVE_CLICK, 1f, 20)),
        HapticEvent.STORE_SWITCH to listOf(Tap(Composition.PRIMITIVE_TICK, 0.75f), Tap(Composition.PRIMITIVE_CLICK, 0.5f, 90)),
        HapticEvent.REPLY_DONE to listOf(Tap(Composition.PRIMITIVE_TICK, 0.5f)),
        HapticEvent.STAGE_CHANGE to listOf(Tap(Composition.PRIMITIVE_CLICK, 0.8f), Tap(Composition.PRIMITIVE_TICK, 0.6f, 120)),
        HapticEvent.FAVORITE to listOf(Tap(thud(), 0.85f), Tap(thud(), 0.5f, 130)),
        HapticEvent.CELEBRATE to (0 until 7).map { Tap(Composition.PRIMITIVE_TICK, 0.5f + (it % 3) * 0.2f, if (it == 0) 0 else 45) },
        HapticEvent.SELECTION to listOf(Tap(Composition.PRIMITIVE_TICK, 0.4f)),
        HapticEvent.TOGGLE to listOf(Tap(Composition.PRIMITIVE_CLICK, 0.45f)),
        HapticEvent.SUCCESS to listOf(Tap(Composition.PRIMITIVE_TICK, 0.55f), Tap(Composition.PRIMITIVE_CLICK, 0.9f, 90)),
        HapticEvent.LIGHT to listOf(Tap(Composition.PRIMITIVE_TICK, 0.65f)),
        HapticEvent.LONG_PRESS to listOf(Tap(Composition.PRIMITIVE_CLICK, 0.7f)),
    )

    /*
     * Sin primitivas (teléfonos más sencillos): el efecto del sistema que más se parece a cada
     * patrón, en vez del mismo toque para todo. Los que no salen aquí usan un tic.
     */
    private val fallbacks: Map<HapticEvent, Int> = mapOf(
        HapticEvent.ADD_TO_CART to VibrationEffect.EFFECT_CLICK,
        HapticEvent.BULK_ADD to VibrationEffect.EFFECT_DOUBLE_CLICK,
        HapticEvent.ORDER_PLACED to VibrationEffect.EFFECT_HEAVY_CLICK,
        HapticEvent.STORE_SWITCH to VibrationEffect.EFFECT_DOUBLE_CLICK,
        HapticEvent.STAGE_CHANGE to VibrationEffect.EFFECT_DOUBLE_CLICK,
        HapticEvent.FAVORITE to VibrationEffect.EFFECT_HEAVY_CLICK,
        HapticEvent.CELEBRATE to VibrationEffect.EFFECT_DOUBLE_CLICK,
        HapticEvent.TOGGLE to VibrationEffect.EFFECT_CLICK,
        HapticEvent.SUCCESS to VibrationEffect.EFFECT_DOUBLE_CLICK,
        HapticEvent.LONG_PRESS to VibrationEffect.EFFECT_HEAVY_CLICK,
    )

    private val effects = HashMap<HapticEvent, VibrationEffect?>()

    fun play(event: HapticEvent) {
        val v = vibrator ?: return
        if (!enabled() || !v.hasVibrator()) return
        runCatching { effect(v, event)?.let(v::vibrate) }
    }

    private fun effect(v: Vibrator, event: HapticEvent): VibrationEffect? = effects.getOrPut(event) {
        val taps = patterns[event].orEmpty()
        if (Build.VERSION.SDK_INT >= 30 && v.areAllPrimitivesSupported(*taps.map { it.primitive }.distinct().toIntArray())) {
            VibrationEffect.startComposition().apply { taps.forEach { addPrimitive(it.primitive, it.scale, it.delay) } }.compose()
        } else if (Build.VERSION.SDK_INT >= 29) {
            VibrationEffect.createPredefined(fallbacks[event] ?: VibrationEffect.EFFECT_TICK)
        } else {
            // Android 8 y 9: solo un pulso corto
            VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE)
        }
    }

    private fun lowTick() = if (Build.VERSION.SDK_INT >= 31) Composition.PRIMITIVE_LOW_TICK else Composition.PRIMITIVE_TICK
    private fun thud() = if (Build.VERSION.SDK_INT >= 31) Composition.PRIMITIVE_THUD else Composition.PRIMITIVE_CLICK
}
