package com.aistudio.bravova.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch

/*
 * Navegación al estilo de la app de iOS: cada pestaña y cada hoja tiene su propia pila. Al entrar,
 * la pantalla llega desde la derecha; "atrás" (botón o gesto del sistema) la devuelve. Las
 * pantallas de debajo conservan su desplazamiento.
 */

/** Pila de pantallas de una pestaña o una hoja */
class Navigator {
    class Route(val key: String, val content: @Composable () -> Unit)

    val stack = mutableStateListOf<Route>()
    internal var forward by mutableStateOf(true)
    private var counter = 0

    val canPop: Boolean get() = stack.isNotEmpty()

    fun push(content: @Composable () -> Unit) {
        forward = true
        stack.add(Route("r${counter++}", content))
    }

    fun pop() {
        if (stack.isEmpty()) return
        forward = false
        stack.removeAt(stack.lastIndex)
    }

    fun popToRoot() {
        forward = false
        stack.clear()
    }
}

val LocalNavigator = compositionLocalOf<Navigator?> { null }

/** Lo que ocupa abajo la barra de pestañas (para que el contenido no quede debajo) */
val LocalBottomChrome = compositionLocalOf { 0.dp }

/** Dentro de una hoja no hace falta dejar sitio para la barra de estado */
val LocalInSheet = staticCompositionLocalOf { false }

/** Color de la hoja abierta: lo pone la pantalla que tiene dentro */
internal val LocalSheetBackground = compositionLocalOf<MutableState<Color>?> { null }

/** Cierra la hoja actual (botón X) */
val LocalDismiss = compositionLocalOf<(() -> Unit)?> { null }

@Composable
fun NavStack(navigator: Navigator = remember { Navigator() }, root: @Composable () -> Unit) {
    val holder = rememberSaveableStateHolder()
    BackHandler(enabled = navigator.canPop) { navigator.pop() }
    CompositionLocalProvider(LocalNavigator provides navigator) {
        AnimatedContent(
            targetState = navigator.stack.lastOrNull(),
            transitionSpec = { pushTransition(navigator.forward) },
            contentKey = { it?.key ?: "root" },
            label = "nav",
        ) { route ->
            holder.SaveableStateProvider(route?.key ?: "root") {
                if (route == null) root() else route.content()
            }
        }
    }
}

private fun pushTransition(forward: Boolean): ContentTransform {
    val duration = 340
    return if (forward) {
        (slideInHorizontally(tween(duration)) { it } + fadeIn(tween(duration / 2)))
            .togetherWith(slideOutHorizontally(tween(duration)) { -it / 4 } + fadeOut(tween(duration)))
    } else {
        (slideInHorizontally(tween(duration)) { -it / 4 } + fadeIn(tween(duration)))
            .togetherWith(slideOutHorizontally(tween(duration)) { it } + fadeOut(tween(duration / 2)))
    }.apply { targetContentZIndex = if (forward) 1f else 0f }
}

/**
 * Pantalla con barra superior desenfocada (el contenido pasa por debajo, como en iOS) y una barra
 * inferior opcional que flota sobre el contenido. `content` recibe el espacio que debe dejar arriba y abajo.
 */
@Composable
fun Screen(
    title: String,
    modifier: Modifier = Modifier,
    /** Título visible en la barra (las pantallas con título grande lo muestran solo al desplazar) */
    showTitle: Boolean = true,
    background: Color = LocalPalette.current.background,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    /** Va fijo debajo de la barra, dentro del mismo desenfoque (la búsqueda de Inicio y Catálogo) */
    accessory: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    val haze = rememberHazeState()
    val density = LocalDensity.current
    val inSheet = LocalInSheet.current
    // La barra de estado de Android es más baja que la de iPhone: la barra no sube de donde la pone iOS
    val top = if (inSheet) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding().coerceAtLeast(IOS_STATUS_BAR)
    val chrome = LocalBottomChrome.current
    val navBottom = if (chrome > 0.dp) chrome else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var barHeight by remember { mutableStateOf(0.dp) }
    var accessoryHeight by remember { mutableStateOf(0.dp) }
    val navigator = LocalNavigator.current
    val dismiss = LocalDismiss.current

    // La hoja que contiene esta pantalla toma su mismo fondo (sin franja blanca arriba)
    LocalSheetBackground.current?.let { sheet -> SideEffect { sheet.value = background } }

    Box(modifier.fillMaxSize().background(background)) {
        CompositionLocalProvider(LocalHaze provides haze, LocalScreenBackground provides background) {
            Box(Modifier.fillMaxSize().hazeSource(haze)) {
                content(PaddingValues(top = top + BAR_HEIGHT + accessoryHeight, bottom = navBottom + barHeight))
            }
            // Como iOS 26: sin franja; el contenido se desvanece arriba y los botones flotan en vidrio
            Column(Modifier.fillMaxWidth().zIndex(1f).scrollEdge(haze, background).padding(top = top, bottom = EDGE_FADE)) {
            Row(
                Modifier.fillMaxWidth().height(BAR_HEIGHT).padding(horizontal = Space.l),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.widthIn(min = 44.dp)) {
                    when {
                        leading != null -> leading()
                        navigator?.canPop == true -> GlassCircleButton(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") { navigator.pop() }
                        dismiss != null -> GlassCircleButton(Icons.Rounded.Close, "Cerrar", onClick = dismiss)
                    }
                }
                val titleAlpha by animateFloatAsState(if (showTitle) 1f else 0f, Motion.fade(), label = "title")
                // Como la barra superior de Android: el título a la izquierda, junto al botón de atrás.
                // Con el logo de la tienda a la izquierda (pestañas), el título va al centro para no chocar
                val centered = leading != null
                Box(Modifier.weight(1f).padding(horizontal = Space.m).alpha(titleAlpha), contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
                    Text(
                        title, style = if (centered) Type.headline else Type.title3.copy(fontWeight = FontWeight.SemiBold), color = LocalPalette.current.label, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                Box(Modifier.widthIn(min = 44.dp), contentAlignment = Alignment.CenterEnd) { ToolbarGroup(actions) }
            }
            if (accessory != null) {
                Box(Modifier.fillMaxWidth().onSizeChanged { accessoryHeight = with(density) { it.height.toDp() } }) { accessory() }
            }
            }
            if (bottomBar != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().zIndex(1f).padding(bottom = navBottom)
                        .onSizeChanged { barHeight = with(density) { it.height.toDp() } },
                ) { bottomBar() }
            }
        }
    }
}

private val BAR_HEIGHT = 52.dp
/** Alto de la barra de estado de un iPhone sin isla: la barra de navegación empieza ahí o más abajo */
private val IOS_STATUS_BAR = 44.dp
/** Lo que el desvanecido sigue por debajo de los botones */
private val EDGE_FADE = 14.dp

/**
 * Botones de la derecha de la barra en una sola cápsula de vidrio, como un ToolbarItemGroup de
 * iOS 26. Si la pantalla no tiene botones, no se dibuja nada.
 */
@Composable
private fun ToolbarGroup(actions: @Composable RowScope.() -> Unit) {
    var filled by remember { mutableStateOf(false) }
    Row(
        (if (filled) Modifier.height(44.dp).glassCapsule() else Modifier)
            .onSizeChanged { filled = it.width > 0 },
        verticalAlignment = Alignment.CenterVertically,
        content = actions,
    )
}

/** Botón redondo de vidrio (atrás, cerrar), como los de la barra de iOS 26 */
@Composable
fun GlassCircleButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).glass(androidx.compose.foundation.shape.CircleShape, floating = true), contentAlignment = Alignment.Center) {
        ToolbarIcon(icon, label, onClick = onClick)
    }
}

/** Título grande al principio de una lista (Catálogo, Cuenta, Bravo IA...) */
@Composable
fun LargeTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title, style = Type.largeTitle, color = LocalPalette.current.label,
        modifier = modifier.padding(horizontal = Space.l).padding(top = 4.dp, bottom = Space.s).semantics { heading() },
    )
}

/**
 * Hoja que sube desde abajo (fichas, carrito, pago). Tiene su propia pila y un botón X para cerrar.
 * La hoja se cierra con animación antes de avisar a `onDismiss`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { state.hide() }.invokeOnCompletion { onDismiss() } }
    val palette = LocalPalette.current
    val background = remember { mutableStateOf(palette.background) }
    val container by animateColorAsState(background.value, Motion.fade(), label = "hoja")
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Como las hojas de iOS: empiezan debajo de la barra de estado, con un poco de aire arriba
        modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 10.dp),
        sheetState = state,
        containerColor = container,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        CompositionLocalProvider(LocalInSheet provides true, LocalDismiss provides close, LocalBottomChrome provides 0.dp, LocalSheetBackground provides background) {
            NavStack { content() }
        }
    }
}

/** Pantalla completa encima de todo (escáner, bienvenida, foto ampliada) */
@Composable
fun FullScreenCover(visible: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible,
        enter = slideInVertically(Motion.smooth()) { it } + fadeIn(),
        exit = slideOutVertically(Motion.smooth()) { it } + fadeOut(),
        modifier = Modifier.zIndex(5f),
    ) {
        BackHandler(onBack = onDismiss)
        CompositionLocalProvider(LocalDismiss provides onDismiss, LocalBottomChrome provides 0.dp) {
            Box(Modifier.fillMaxSize().background(LocalPalette.current.background)) { content() }
        }
    }
}

/** Ancho mínimo táctil para los íconos de las barras */
val TOUCH: Dp = 44.dp

@Composable
internal fun BarSpacer() = Box(Modifier.width(TOUCH))
