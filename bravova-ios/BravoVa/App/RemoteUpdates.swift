import Foundation

/// Trae lo publicado desde BravDev al arrancar, sin hacer esperar a nadie:
/// - si llega en menos de `waitingAtMost`, la tienda se abre ya con los cambios;
/// - si tarda más (o no hay conexión), se guarda y se aplica en el próximo arranque.
/// El aviso de Inicio sí se muestra en cuanto llega.
@MainActor
enum RemoteUpdates {
    private enum Outcome { case arrived(RemoteContent?), late }

    @MainActor
    private final class OneShot {
        private var cont: CheckedContinuation<Outcome, Never>?
        init(_ cont: CheckedContinuation<Outcome, Never>) { self.cont = cont }
        func resume(_ value: Outcome) {
            cont?.resume(returning: value)
            cont = nil
        }
    }

    static func refresh(_ app: AppState, waitingAtMost seconds: Double) async {
        app.notice = Catalog.shared.content.notice
        let download = Task.detached(priority: .utility) { await Ports.remoteContent.fetch() }
        let outcome = await withCheckedContinuation { (cont: CheckedContinuation<Outcome, Never>) in
            let oneShot = OneShot(cont)
            Task { @MainActor in
                let content = await download.value
                oneShot.resume(.arrived(content))
            }
            Task { @MainActor in
                try? await Task.sleep(for: .seconds(seconds))
                oneShot.resume(.late)
            }
        }
        switch outcome {
        case .arrived(let content):
            receive(content, app: app, applyNow: true)
        case .late:
            Task { @MainActor in receive(await download.value, app: app, applyNow: false) }
        }
    }

    private static func receive(_ content: RemoteContent?, app: AppState, applyNow: Bool) {
        guard let content, content.revision > Catalog.shared.content.revision,
              let valid = content.validated(knownSkus: Catalog.shared.knownSkus) else {
            print("NUBE revision=\(Catalog.shared.content.revision)")
            return
        }
        RemoteContentCache.save(valid)
        if applyNow { Catalog.shared.apply(valid) }
        app.notice = valid.notice
        print("NUBE revision=\(valid.revision) aplicada=\(applyNow)")
    }
}
