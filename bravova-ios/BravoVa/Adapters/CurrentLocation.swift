import CoreLocation

/// Ubicación actual una sola vez (para marcar la dirección de entrega). Pide permiso "al usar la
/// app" la primera vez; si se niega o tarda más de 10 s, devuelve nil.
enum CurrentLocation {
    static func once(timeout seconds: Double = 10) async -> CLLocationCoordinate2D? {
        let session = CLServiceSession(authorization: .whenInUse)
        defer { session.invalidate() }
        return await withTaskGroup(of: CLLocationCoordinate2D?.self) { group in
            group.addTask {
                do {
                    for try await update in CLLocationUpdate.liveUpdates() {
                        if let location = update.location { return location.coordinate }
                        if update.authorizationDenied || update.authorizationDeniedGlobally { return nil }
                    }
                } catch {}
                return nil
            }
            group.addTask {
                try? await Task.sleep(for: .seconds(seconds))
                return nil
            }
            let first = await group.next() ?? nil
            group.cancelAll()
            return first
        }
    }
}
