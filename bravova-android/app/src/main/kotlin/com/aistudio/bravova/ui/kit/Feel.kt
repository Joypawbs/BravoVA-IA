package com.aistudio.bravova.ui.kit

import androidx.compose.runtime.staticCompositionLocalOf
import com.aistudio.bravova.adapters.HapticEvent

/**
 * Vibración para los controles del kit (interruptores, menús, pestañas, mantener presionado). Va
 * por el mismo adaptador que el resto de la app, así respeta el ajuste "Vibraciones" igual que iOS.
 */
val LocalHaptic = staticCompositionLocalOf<(HapticEvent) -> Unit> { {} }
