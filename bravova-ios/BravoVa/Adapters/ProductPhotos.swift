import UIKit
import ImageIO

/// Fotos de producto como en la 3.0: se quita el fondo liso y el producto queda centrado
/// sobre fondo limpio. Las fotos con escena (no recortables) quedan como tarjetita redondeada.
@MainActor
final class ProductPhotos {
    static let shared = ProductPhotos()
    /// ~1.6 MB por foto de 640 px: unas 200 caben sin presionar la memoria al recorrer el catálogo
    private let cache: NSCache<NSURL, UIImage> = {
        let c = NSCache<NSURL, UIImage>()
        c.countLimit = 200
        return c
    }()
    private var inFlight: [URL: Task<UIImage?, Never>] = [:]

    func cached(_ url: URL) -> UIImage? { cache.object(forKey: url as NSURL) }

    /// Olvida las fotos ya recortadas (deslizar para actualizar en Inicio)
    func clear() { cache.removeAllObjects() }

    /// Foto del producto sin depender de la red, en este orden:
    /// 1. memoria · 2. dentro de la app (las 750 de estudio, tools/preparar_fotos.sh)
    /// 3. disco (las que ya se bajaron) · 4. internet, si se permite (y se guarda en disco)
    func image(for url: URL, allowNetwork: Bool = true) async -> UIImage? {
        if let hit = cached(url) { return hit }
        if let task = inFlight[url] { return await task.value }
        let task = Task.detached(priority: .utility) { () -> UIImage? in
            let data: Data
            if let local = PhotoFiles.bundled(url) ?? PhotoFiles.saved(url) {
                data = local
            } else {
                guard allowNetwork, let (remote, response) = try? await URLSession.shared.data(from: url) else { return nil }
                if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) { return nil }
                PhotoFiles.save(remote, for: url)
                data = remote
            }
            guard let source = ProductCutout.downsample(data, maxSide: 640) else { return nil }
            // Las oficiales traen fondo blanco puro: umbral estricto para no comerse los empaques blancos
            // Oficiales: además sin huecos blancos y casi sin margen (la foto llena la tarjeta)
            let official = PhotoFiles.isOfficial(url)
            let cut = official
                ? ProductCutout.cutoutAndCenter(source, padding: 0.02, lightThreshold: 24, holeThreshold: 12)
                : ProductCutout.cutoutAndCenter(source)
            return UIImage(cgImage: cut ?? source)
        }
        inFlight[url] = task
        let image = await task.value
        inFlight[url] = nil
        if let image { cache.setObject(image, forKey: url as NSURL) }
        return image
    }
}

/// Fotos guardadas como archivo: las que trae la app y las que se bajaron de internet.
enum PhotoFiles {
    /// Carpeta propia en Application Support (iOS no la borra para liberar espacio, como haría
    /// con Caches) y fuera de la copia de iCloud, porque se puede volver a bajar.
    private static let folder: URL? = {
        guard var dir = try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                                     appropriateFor: nil, create: true)
            .appendingPathComponent("Fotos", isDirectory: true) else { return nil }
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? dir.setResourceValues(values)
        return dir
    }()

    /// Nombre de archivo estable para una URL: "BRV-003.png" para las de estudio, o un
    /// resumen de la URL para cualquier otra
    private static func name(_ url: URL) -> String {
        isStudioPhoto(url) ? url.lastPathComponent : stableHash(url.absoluteString) + ".img"
    }

    /// Foto de la app oficial (rama fotos-ia, carpeta oficial/): fondo blanco, ya recortada
    static func isOfficial(_ url: URL) -> Bool { url.path.contains("/oficial/") }

    private static func isStudioPhoto(_ url: URL) -> Bool {
        url.lastPathComponent.range(of: #"^[A-Z]{3}-\d{3}\.png$"#, options: .regularExpression) != nil
    }

    /// FNV-1a de 64 bits: el mismo nombre en cada arranque (hashValue cambia entre arranques)
    private static func stableHash(_ s: String) -> String {
        var h: UInt64 = 0xcbf29ce484222325
        for byte in s.utf8 { h = (h ^ UInt64(byte)) &* 0x100000001b3 }
        return String(h, radix: 36)
    }

    /// Foto de estudio incluida en la app (mismo nombre que en la rama fotos-ia)
    static func bundled(_ url: URL) -> Data? {
        guard isStudioPhoto(url),
              let file = Bundle.main.url(forResource: url.deletingPathExtension().lastPathComponent, withExtension: "png")
        else { return nil }
        return try? Data(contentsOf: file)
    }

    static func saved(_ url: URL) -> Data? {
        guard let file = folder?.appendingPathComponent(name(url)) else { return nil }
        return try? Data(contentsOf: file)
    }

    static func save(_ data: Data, for url: URL) {
        guard let file = folder?.appendingPathComponent(name(url)) else { return }
        try? data.write(to: file, options: .atomic)
    }
}

/// Port directo de ProductCutout.kt (3.0).
enum ProductCutout {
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
    /// lightThreshold: cuánto puede diferir un píxel del fondo claro para quitarlo (bajo = solo casi blanco exacto); holeThreshold > 0 también quita los huecos grandes del color del fondo
    nonisolated static func cutoutAndCenter(_ image: CGImage, padding: Double = 0.06, lightThreshold: Int = 70, holeThreshold: Int = 0) -> CGImage? {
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
                    let threshold = (bgR > 200 && bgG > 200 && bgB > 200) ? lightThreshold : 48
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

                    // Huecos encerrados (el asa de un galón, entre las patas…): zonas grandes del mismo
                    // blanco que el fondo, con umbral aún más estricto. Las pequeñas (letras, brillos) se quedan.
                    if holeThreshold > 0 {
                        let minHole = max(40, w * h / 500)
                        var seen = [Bool](repeating: false, count: w * h)
                        var comp = [Int](repeating: 0, count: w * h)
                        func isHole(_ i: Int) -> Bool {
                            let (r, g, b) = rgb(i)
                            return abs(r - bgR) + abs(g - bgG) + abs(b - bgB) <= holeThreshold
                        }
                        for start in 0..<(w * h) where !visited[start] && !seen[start] && isHole(start) {
                            var n2 = 0, h2 = 0
                            seen[start] = true; comp[n2] = start; n2 += 1
                            while h2 < n2 {
                                let i = comp[h2]; h2 += 1
                                let x = i % w, y = i / w
                                for nb in [x > 0 ? i - 1 : -1, x + 1 < w ? i + 1 : -1, y > 0 ? i - w : -1, y + 1 < h ? i + w : -1]
                                where nb >= 0 && !visited[nb] && !seen[nb] && isHole(nb) {
                                    seen[nb] = true; comp[n2] = nb; n2 += 1
                                }
                            }
                            if n2 >= minHole {
                                for k in 0..<n2 {
                                    let i = comp[k]
                                    visited[i] = true
                                    px[i * 4] = 0; px[i * 4 + 1] = 0; px[i * 4 + 2] = 0; px[i * 4 + 3] = 0
                                }
                            }
                        }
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
