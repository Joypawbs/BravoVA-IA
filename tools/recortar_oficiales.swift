// Recorta las fotos oficiales con Vision (el mismo "levantar sujeto" de Fotos de Apple):
// reconoce el producto aunque sea blanco sobre fondo claro y deja fuera la sombra. Luego lo
// centra sobre un cuadrado transparente con 2% de margen, a lo sumo 600 px, y lo guarda como PNG.
// Uso: recortar_oficiales <lista.txt> <carpeta jpg> <carpeta png>   (lista.txt: un SKU por línea)
import Foundation
import Vision
import CoreImage

let args = CommandLine.arguments
guard args.count == 4 else { print("uso: recortar_oficiales <lista.txt> <carpeta jpg> <carpeta png>"); exit(2) }
let lista = URL(fileURLWithPath: args[1])
let jpgDir = URL(fileURLWithPath: args[2])
let pngDir = URL(fileURLWithPath: args[3])
try? FileManager.default.createDirectory(at: pngDir, withIntermediateDirectories: true)

let skus = ((try? String(contentsOf: lista, encoding: .utf8)) ?? "")
    .split(whereSeparator: { $0 == "\n" || $0 == "\r" })
    .map { $0.trimmingCharacters(in: .whitespaces) }
    .filter { !$0.isEmpty }

// Un solo contexto compartido (es seguro para varios hilos); cada iteración su propio handler.
let ctx = CIContext()
let srgb = CGColorSpace(name: CGColorSpace.sRGB)!

let lock = NSLock()
var hechas = 0
var fallidas: [String] = []

func recortar(_ sku: String) -> Bool {
    let foto = jpgDir.appendingPathComponent("\(sku).jpg")
    guard let imagen = CIImage(contentsOf: foto) else { return false }
    let handler = VNImageRequestHandler(ciImage: imagen)
    let pedido = VNGenerateForegroundInstanceMaskRequest()
    do {
        try handler.perform([pedido])
        guard let resultado = pedido.results?.first, !resultado.allInstances.isEmpty else { return false }
        let mascara = try resultado.generateMaskedImage(ofInstances: resultado.allInstances, from: handler,
                                                        croppedToInstancesExtent: true)
        let recorte = CIImage(cvPixelBuffer: mascara)
        // El producto queda con su origen en (0,0)
        let base = recorte.transformed(by: CGAffineTransform(translationX: -recorte.extent.origin.x,
                                                             y: -recorte.extent.origin.y))
        let w = Double(recorte.extent.width), h = Double(recorte.extent.height)
        guard w >= 1, h >= 1 else { return false }
        let lado = max(w, h) * 1.04            // 2% de margen a cada lado
        let escala = min(1.0, 600.0 / lado)    // el lado como mucho 600 px
        let sidePx = max(1, Int((lado * escala).rounded()))
        let offX = (Double(sidePx) - w * escala) / 2.0
        let offY = (Double(sidePx) - h * escala) / 2.0
        // Centrado sobre un cuadrado transparente del tamaño final
        let centrado = base
            .transformed(by: CGAffineTransform(scaleX: CGFloat(escala), y: CGFloat(escala)))
            .transformed(by: CGAffineTransform(translationX: CGFloat(offX), y: CGFloat(offY)))
        let rect = CGRect(x: 0, y: 0, width: sidePx, height: sidePx)
        let fondo = CIImage(color: CIColor(red: 0, green: 0, blue: 0, alpha: 0)).cropped(to: rect)
        let salida = centrado.composited(over: fondo)
        try ctx.writePNGRepresentation(of: salida, to: pngDir.appendingPathComponent("\(sku).png"),
                                       format: .RGBA8, colorSpace: srgb)
        return true
    } catch {
        return false
    }
}

DispatchQueue.concurrentPerform(iterations: skus.count) { i in
    let sku = skus[i]
    let ok = recortar(sku)
    lock.lock()
    if ok { hechas += 1 } else { fallidas.append(sku) }
    lock.unlock()
}

let muestra = fallidas.prefix(50).joined(separator: ",")
print("RECORTE hechas=\(hechas) fallidas=\(fallidas.count) \(muestra)")
