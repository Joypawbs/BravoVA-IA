package com.aistudio.bravova.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aistudio.bravova.adapters.BarcodeLookup
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.Nutrition
import com.aistudio.bravova.domain.BravIaText
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.ui.kit.FieldRow
import com.aistudio.bravova.ui.kit.GroupRow
import com.aistudio.bravova.ui.kit.GroupSection
import com.aistudio.bravova.ui.kit.LocalDismiss
import com.aistudio.bravova.ui.kit.LocalNavigator
import com.aistudio.bravova.ui.kit.LocalPalette
import com.aistudio.bravova.ui.kit.NavStack
import com.aistudio.bravova.ui.kit.RowDivider
import com.aistudio.bravova.ui.kit.Screen
import com.aistudio.bravova.ui.kit.Space
import com.aistudio.bravova.ui.kit.ToolbarIcon
import com.aistudio.bravova.ui.kit.Type
import com.aistudio.bravova.ui.kit.glassCapsule
import com.aistudio.bravova.ui.kit.plus
import com.aistudio.bravova.ui.kit.pressable
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/**
 * Escáner de códigos de barras (CameraX + ML Kit, en el teléfono). El catálogo no trae códigos, así
 * que el número se consulta en Open Food Facts para saber qué producto es y se muestran los
 * parecidos del catálogo. Nunca se da por hecho una coincidencia.
 */
@Composable
fun ScannerScreen() = NavStack { ScannerRoot() }

@Composable
private fun ScannerRoot() {
    val app = LocalApp.current
    val context = LocalContext.current
    val dismiss = LocalDismiss.current
    var code by remember { mutableStateOf<String?>(null) }
    var lookup by remember { mutableStateOf<BarcodeLookup>(BarcodeLookup.Loading) }
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (hasCamera && !granted) permission.launch(Manifest.permission.CAMERA) }

    LaunchedEffect(code) {
        val c = code ?: return@LaunchedEffect
        app.haptics.play(HapticEvent.REPLY_DONE)
        lookup = BarcodeLookup.Loading
        lookup = Nutrition.lookUp(c)
    }

    Screen(
        "Escanear", background = LocalPalette.current.groupedBackground,
        leading = { ToolbarIcon(Icons.Rounded.Close, "Cerrar") { dismiss?.invoke() } },
    ) { padding ->
        val current = code
        val mode = when {
            current != null -> ScanMode.RESULT
            hasCamera && granted -> ScanMode.CAMERA
            hasCamera && !asked -> ScanMode.WAITING
            else -> ScanMode.MANUAL
        }
        AnimatedContent(mode, label = "escaner") { m ->
            when (m) {
                ScanMode.RESULT -> ScanResult(current.orEmpty(), lookup, padding) { code = null }
                ScanMode.CAMERA -> Box(Modifier.fillMaxSize()) {
                    CameraScanner { if (code == null) code = it }
                    Text(
                        "Apunta al código de barras del producto", style = Type.subheadline, color = LocalPalette.current.label,
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp)
                            .glassCapsule().padding(horizontal = Space.l, vertical = 10.dp),
                    )
                }
                ScanMode.WAITING -> Box(Modifier.fillMaxSize())
                ScanMode.MANUAL -> ManualEntry(padding, hasCamera) { code = it }
            }
        }
    }
}

private enum class ScanMode { RESULT, CAMERA, WAITING, MANUAL }

@Composable
private fun ManualEntry(padding: androidx.compose.foundation.layout.PaddingValues, hasCamera: Boolean, onCode: (String) -> Unit) {
    var manual by remember { mutableStateOf("") }
    val digits = manual.filter(Char::isDigit)
    Column(Modifier.padding(padding.plus(top = Space.l))) {
        GroupSection(
            footer = if (hasCamera) "Sin permiso para la cámara. Puedes escribir el número que aparece debajo de las barras, o darle permiso en los ajustes del teléfono."
            else "La cámara no está disponible en este dispositivo. Puedes escribir el número que aparece debajo de las barras.",
        ) {
            FieldRow(manual, { manual = it }, "Número del código de barras", keyboard = KeyboardType.Number, capitalize = false)
            RowDivider()
            GroupRow(
                "Buscar", titleColor = if (digits.length >= 8) accent else LocalPalette.current.tertiaryLabel,
                onClick = { if (digits.length >= 8) onCode(digits) },
            )
        }
    }
}

@Composable
private fun ScanResult(code: String, lookup: BarcodeLookup, padding: androidx.compose.foundation.layout.PaddingValues, again: () -> Unit) {
    val app = LocalApp.current
    val navigator = LocalNavigator.current
    val palette = LocalPalette.current
    val similar = remember(lookup, app.store) { (lookup as? BarcodeLookup.Found)?.let { similarProducts(it, app.store) }.orEmpty() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.plus(top = Space.l, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
        item("codigo") {
            GroupSection(header = "Código $code") {
                when (lookup) {
                    BarcodeLookup.Loading -> Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Buscando el producto…", style = Type.body, color = palette.label, modifier = Modifier.weight(1f))
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = palette.secondaryLabel)
                    }
                    is BarcodeLookup.Found -> GroupRow(lookup.name, subtitle = lookup.brand, titleStyle = Type.headline)
                    BarcodeLookup.Unknown -> GroupRow("No encontramos este código en la base pública de productos.")
                    BarcodeLookup.Failed -> GroupRow("No se pudo consultar el código. Revisa tu conexión.")
                }
            }
        }
        if (lookup is BarcodeLookup.Found) item("parecidos") {
            GroupSection(header = "Parecidos en ${app.store.title}", footer = "Son sugerencias por nombre; puede que no sea exactamente el mismo producto.") {
                if (similar.isEmpty()) GroupRow("No hay productos parecidos en el catálogo de ${app.store.title}.", titleColor = palette.secondaryLabel)
                similar.forEachIndexed { i, p ->
                    if (i > 0) RowDivider(inset = 92.dp)
                    Row(Modifier.padding(horizontal = Space.l, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProductRow(p, Modifier.weight(1f).pressable(label = "Abrir ${p.name}") { navigator?.push { ProductDetailScreen(p) } })
                        QuantityControl(p.sku, compact = true)
                    }
                }
            }
        }
        item("otro") {
            GroupSection { GroupRow("Escanear otro", icon = Icons.Outlined.QrCodeScanner, titleColor = accent, onClick = again) }
        }
    }
}

/** Productos del catálogo con más palabras en común con el nombre y la marca escaneados (hasta 8) */
internal fun similarProducts(found: BarcodeLookup.Found, store: StoreMode, catalog: List<Product> = Catalog.shared.products(store)): List<Product> {
    val words = BravIaText.stems(found.name + " " + found.brand.orEmpty())
    if (words.isEmpty()) return emptyList()
    return catalog
        .map { it to BravIaText.stems(it.name + " " + it.category).intersect(words).size }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .take(8)
        .map { it.first }
}

/** Cámara trasera con ML Kit: avisa con el primer EAN/UPC/Code 128 que ve */
@SuppressLint("UnsafeOptInUsageError")
@Composable
private fun CameraScanner(onCode: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_CODE_128)
                .build(),
        )
    }
    val main = remember { ContextCompat.getMainExecutor(context) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            provider?.unbindAll()
            scanner.close()
            executor.shutdown()
        }
    }
    AndroidView(
        factory = { ctx ->
            val view = PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                val p = future.get().also { provider = it }
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(executor) { proxy ->
                    val media = proxy.image ?: return@setAnalyzer proxy.close()
                    scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                        .addOnSuccessListener(main) { codes -> codes.firstNotNullOfOrNull { it.rawValue?.takeIf(String::isNotEmpty) }?.let(onCode) }
                        .addOnCompleteListener { proxy.close() }
                }
                runCatching {
                    p.unbindAll()
                    p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
            }, main)
            view
        },
        modifier = Modifier.fillMaxSize(),
    )
}
