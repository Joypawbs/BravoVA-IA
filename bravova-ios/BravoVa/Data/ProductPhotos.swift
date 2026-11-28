import UIKit
import ImageIO
import Vision
import CoreImage

/// Fotos de producto como en la 3.0: se quita el fondo liso y el producto queda centrado
/// sobre fondo limpio. Las fotos con escena (no recortables) quedan como tarjetita redondeada.
@MainActor
final class ProductPhotos {
    static let shared = ProductPhotos()
    private let cache = NSCache<NSURL, UIImage>()
    private var inFlight: [URL: Task<UIImage?, Never>] = [:]

    func cached(_ url: URL) -> UIImage? { cache.object(forKey: url as NSURL) }

    func image(for url: URL) async -> UIImage? {
        if let hit = cached(url) { return hit }
        if let task = inFlight[url] { return await task.value }
        let task = Task.detached(priority: .utility) { () -> UIImage? in
            guard let (data, response) = try? await URLSession.shared.data(from: url) else { return nil }
            if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) { return nil }
            guard let source = ProductCutout.downsample(data, maxSide: 640) else { return nil }
            // 1. Vision separa el producto de cualquier fondo (también góndolas y mesas)
            if let lifted = ProductCutout.subjectLift(source), let centered = ProductCutout.cutoutAndCenter(lifted) {
                return UIImage(cgImage: centered)
            }
            // 2. Si no encuentra el producto: recorte de fondo liso de la 3.0
            return UIImage(cgImage: ProductCutout.cutoutAndCenter(source) ?? source)
        }
        inFlight[url] = task
        let image = await task.value
        inFlight[url] = nil
        if let image { cache.setObject(image, forKey: url as NSURL) }
        return image
    }
}

/// Recorte del producto: Vision (sujeto) y, de respaldo, el port de ProductCutout.kt (3.0).
enum ProductCutout {
    private static let ciContext = CIContext()

    /// Producto sin fondo con VNGenerateForegroundInstanceMaskRequest (como "copiar sujeto" en Fotos).
    /// Devuelve nil si no hay sujeto claro o si el recorte es demasiado pequeño para ser el producto.
    nonisolated static func subjectLift(_ image: CGImage) -> CGImage? {
        let request = VNGenerateForegroundInstanceMaskRequest()
        let handler = VNImageRequestHandler(cgImage: image)
        guard (try? handler.perform([request])) != nil,
              let result = request.results?.first, !result.allInstances.isEmpty,
              let buffer = try? result.generateMaskedImage(ofInstances: result.allInstances, from: handler,
                                                            croppedToInstancesExtent: true)
        else { return nil }
        let ci = CIImage(cvPixelBuffer: buffer)
        let area = ci.extent.width * ci.extent.height
        guard area >= 0.04 * Double(image.width * image.height) else { return nil }
        return ciContext.createCGImage(ci, from: ci.extent)
    }

    nonisolated static func downsample(_ data: Data, maxSide: Int) -> CGImage? {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let opts: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxSide,
        ]
        return CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary)
    }

    /// 1. Mira el borde: si es de un color parejo, ese es el fondo.
    /// 2. Rellena desde los bordes todo lo parecido y lo vuelve transparente.
    /// 3. Suaviza el contorno, recorta al producto y lo centra en un lienzo cuadrado.
    nonisolated static func cutoutAndCenter(_ image: CGImage, padding: Double = 0.06) -> CGImage? {
        let w = image.width, h = image.height
        guard w >= 8, h >= 8 else { return nil }
        let space = CGColorSpaceCreateDeviceRGB()
        let info = CGImageAlphaInfo.premultipliedLast.rawValue
        var buffer = [UInt8](repeating: 0, count: w * h * 4)
        let drawn = buffer.withUnsafeMutableBytes { raw -> Bool in
            guard let ctx = CGContext(data: raw.baseAddress, width: w, height: h, bitsPerComponent: 8,
                                      bytesPerRow: w * 4, space: space, bitmapInfo: info) else { return false }
            ctx.draw(image, in: CGRect(x: 0, y: 0, width: w, height: h))
            return true
        }
        guard drawn else { return nil }

        return buffer.withUnsafeMutableBufferPointer { px -> CGImage? in
            @inline(__always) func alpha(_ i: Int) -> Int { Int(px[i &* 4 &+ 3]) }
            @inline(__always) func rgb(_ i: Int) -> (Int, Int, Int) {
                (Int(px[i &* 4]), Int(px[i &* 4 &+ 1]), Int(px[i &* 4 &+ 2]))
            }

            // --- 1. Color del borde
            var n = 0, transparent = 0
            var sr = 0.0, sg = 0.0, sb = 0.0, sr2 = 0.0, sg2 = 0.0, sb2 = 0.0
            func sample(_ i: Int) {
                n += 1
                if alpha(i) < 160 { transparent += 1; return }
                let (r, g, b) = rgb(i)
                sr += Double(r); sg += Double(g); sb += Double(b)
                sr2 += Double(r * r); sg2 += Double(g * g); sb2 += Double(b * b)
            }
            for x in 0..<w { sample(x); sample((h - 1) * w + x) }
            for y in 1..<(h - 1) { sample(y * w); sample(y * w + w - 1) }
            let opaque = n - transparent
            var sceneMode = false

            if transparent <= n / 3, opaque > 0 {
                let o = Double(opaque)
                let mr = sr / o, mg = sg / o, mb = sb / o
                let spread = (max(0, sr2 / o - mr * mr) + max(0, sg2 / o - mg * mg) + max(0, sb2 / o - mb * mb)).squareRoot()
                if spread >= 38 {
                    sceneMode = true
                } else {
                    let bgR = Int(mr), bgG = Int(mg), bgB = Int(mb)
                    let threshold = (bgR > 200 && bgG > 200 && bgB > 200) ? 70 : 48
                    func isBg(_ i: Int) -> Bool {
                        if alpha(i) < 32 { return true }
                        let (r, g, b) = rgb(i)
                        return abs(r - bgR) + abs(g - bgG) + abs(b - bgB) <= threshold
                    }

                    // --- 2. Relleno desde los bordes
                    var visited = [Bool](repeating: false, count: w * h)
                    var queue = [Int](repeating: 0, count: w * h)
                    var head = 0, tail = 0
                    func push(_ x: Int, _ y: Int) {
                        let i = y * w + x
                        if !visited[i] && isBg(i) { visited[i] = true; queue[tail] = i; tail += 1 }
                    }
                    for x in 0..<w { push(x, 0); push(x, h - 1) }
                    for y in 0..<h { push(0, y); push(w - 1, y) }
                    while head < tail {
                        let i = queue[head]; head += 1
                        px[i * 4] = 0; px[i * 4 + 1] = 0; px[i * 4 + 2] = 0; px[i * 4 + 3] = 0
                        let x = i % w, y = i / w
                        if x > 0 { push(x - 1, y) }
                        if x + 1 < w { push(x + 1, y) }
                        if y > 0 { push(x, y - 1) }
                        if y + 1 < h { push(x, y + 1) }
                    }

                    // Contorno suave (alfa premultiplicado: se escala también el color)
                    let limit = Double(threshold) * 1.8
                    for y in 1..<(h - 1) {
                        for x in 1..<(w - 1) {
                            let i = y * w + x
                            if visited[i] { continue }
                            guard visited[i - 1] || visited[i + 1] || visited[i - w] || visited[i + w] else { continue }
                            let (r, g, b) = rgb(i)
                            let diff = Double(abs(r - bgR) + abs(g - bgG) + abs(b - bgB))
                            if diff < limit {
                                let a = min(235, max(60, Int(diff / limit * 255)))
                                px[i * 4] = UInt8(r * a / 255)
                                px[i * 4 + 1] = UInt8(g * a / 255)
                                px[i * 4 + 2] = UInt8(b * a / 255)
                                px[i * 4 + 3] = UInt8(a)
                            }
                        }
                    }
                }
            }

            // --- 3. Recorte y centrado
            var minX = w, minY = h, maxX = -1, maxY = -1
            for y in 0..<h {
                for x in 0..<w where alpha(y * w + x) > 24 {
                    minX = min(minX, x); maxX = max(maxX, x)
                    minY = min(minY, y); maxY = max(maxY, y)
                }
            }
            guard maxX > minX, maxY > minY else { return nil }
            let cw = maxX - minX + 1, ch = maxY - minY + 1
            let pad = sceneMode ? max(padding, 0.10) : padding
            let side = Int(Double(max(cw, ch)) * (1 + pad * 2))
            let offX = (side - cw) / 2, offY = (side - ch) / 2
            let radius = sceneMode ? Double(min(cw, ch)) * 0.12 : 0
            var out = [UInt8](repeating: 0, count: side * side * 4)
            for y in 0..<ch {
                for x in 0..<cw {
                    let s = ((minY + y) * w + minX + x) * 4
                    let d = ((offY + y) * side + offX + x) * 4
                    var k = 1.0
                    if radius > 0 {
                        let fx = Double(x), fy = Double(y)
                        let dx = fx < radius ? radius - fx : (fx > Double(cw - 1) - radius ? fx - (Double(cw - 1) - radius) : 0)
                        let dy = fy < radius ? radius - fy : (fy > Double(ch - 1) - radius ? fy - (Double(ch - 1) - radius) : 0)
                        if dx > 0, dy > 0 {
                            let dist = (dx * dx + dy * dy).squareRoot()
                            if dist > radius { k = min(1, max(0, 1 - (dist - radius))) }
                        }
                    }
                    for c in 0..<4 { out[d + c] = k == 1 ? px[s + c] : UInt8(Double(px[s + c]) * k) }
                }
            }
            return out.withUnsafeMutableBytes { raw -> CGImage? in
                CGContext(data: raw.baseAddress, width: side, height: side, bitsPerComponent: 8,
                          bytesPerRow: side * 4, space: space, bitmapInfo: info)?.makeImage()
            }
        }
    }
}
