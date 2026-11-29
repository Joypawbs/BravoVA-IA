// Recorta las fotos de estudio con Vision (el mismo "levantar sujeto" de Fotos de Apple):
// reconoce el producto aunque sea blanco sobre fondo claro y deja fuera la sombra.
// Uso: swift recortar_fotos.swift <carpeta jpg> <carpeta png>
import Foundation
import Vision
import CoreImage

let args = CommandLine.arguments
guard args.count == 3 else { print("uso: recortar_fotos <entrada> <salida>"); exit(2) }
let entrada = URL(fileURLWithPath: args[1]), salida = URL(fileURLWithPath: args[2])
try? FileManager.default.createDirectory(at: salida, withIntermediateDirectories: true)
let ctx = CIContext()
let srgb = CGColorSpace(name: CGColorSpace.sRGB)!
let fotos = (try FileManager.default.contentsOfDirectory(at: entrada, includingPropertiesForKeys: nil))
    .filter { $0.pathExtension == "jpg" }
    .sorted { $0.path < $1.path }

var hechas = 0
var fallidas: [String] = []
for foto in fotos {
    let sku = foto.deletingPathExtension().lastPathComponent
    guard let imagen = CIImage(contentsOf: foto) else { fallidas.append(sku); continue }
    let handler = VNImageRequestHandler(ciImage: imagen)
    let pedido = VNGenerateForegroundInstanceMaskRequest()
    do {
        try handler.perform([pedido])
        guard let resultado = pedido.results?.first, !resultado.allInstances.isEmpty else {
            fallidas.append(sku); continue
        }
        let mascara = try resultado.generateMaskedImage(ofInstances: resultado.allInstances, from: handler,
                                                        croppedToInstancesExtent: false)
        var recorte = CIImage(cvPixelBuffer: mascara)
        let escala = 512.0 / max(recorte.extent.width, recorte.extent.height)
        recorte = recorte.transformed(by: CGAffineTransform(scaleX: escala, y: escala))
        try ctx.writePNGRepresentation(of: recorte, to: salida.appendingPathComponent("\(sku).png"),
                                       format: .RGBA8, colorSpace: srgb)
        hechas += 1
    } catch {
        print("\(sku): \(error.localizedDescription)")
        fallidas.append(sku)
    }
}
print("RECORTE hechas=\(hechas) fallidas=\(fallidas.count) \(fallidas.joined(separator: ","))")
