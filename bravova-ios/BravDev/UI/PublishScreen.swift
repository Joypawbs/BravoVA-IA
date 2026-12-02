import SwiftUI

/// Estado de la nube, cambios pendientes y el botón de publicar
struct PublishScreen: View {
    @Environment(DevStore.self) private var store
    @State private var confirmDiscard = false

    var body: some View {
        let changes = store.changes
        NavigationStack {
            List {
                Section { CloudStatusCard() }
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)

                Section {
                    if changes.isEmpty {
                        Label("Todo está publicado", systemImage: "checkmark.circle")
                            .foregroundStyle(.secondary)
                    }
                    ForEach(changes) { change in
                        Label {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(change.title).font(.subheadline.weight(.medium)).lineLimit(1)
                                Text(change.detail).font(.caption).foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: change.symbol).foregroundStyle(Brand.bravoRed)
                        }
                    }
                } header: {
                    Text(changes.isEmpty ? "Cambios" : "\(changes.count) cambios sin publicar")
                }

                Section {
                    PublishButton(count: changes.count)
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                } footer: {
                    Text("Los clientes ven los cambios al abrir BravoVa, unos minutos después de publicar. Las pantallas y funciones nuevas siguen necesitando una versión nueva de la app.")
                }

                if !changes.isEmpty {
                    Section {
                        Button("Descartar cambios", role: .destructive) { confirmDiscard = true }
                    }
                }
            }
            .navigationTitle("Publicar")
            .refreshable { await store.reload() }
            .confirmationDialog("¿Descartar los \(changes.count) cambios sin publicar?", isPresented: $confirmDiscard,
                                titleVisibility: .visible) {
                Button("Descartar", role: .destructive) { withAnimation(.snappy) { store.discardChanges() } }
            }
        }
    }
}

/// Qué hay publicado ahora y si la nube responde
struct CloudStatusCard: View {
    @Environment(DevStore.self) private var store

    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: symbol)
                .font(.title2)
                .foregroundStyle(color)
                .symbolEffect(.pulse, isActive: store.connection == .loading)
                .frame(width: 44, height: 44)
                .background(color.opacity(0.12), in: Circle())
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.headline)
                Text(detail).font(.subheadline).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
        }
        .padding(16)
        .background(.background.secondary, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    private var symbol: String {
        switch store.connection {
        case .loading: "icloud"
        case .ready: "checkmark.icloud"
        case .nothingPublished: "icloud.dashed"
        case .failed: "exclamationmark.icloud"
        }
    }

    private var color: Color {
        switch store.connection {
        case .loading: .secondary
        case .ready: Brand.positive
        case .nothingPublished: .orange
        case .failed: .red
        }
    }

    private var title: String {
        switch store.connection {
        case .loading: "Conectando…"
        case .ready: "Revisión \(store.published.revision) publicada"
        case .nothingPublished: "Nada publicado todavía"
        case .failed: "Sin acceso a la nube"
        }
    }

    private var detail: String {
        switch store.connection {
        case .loading: "\(CloudData.owner)/\(CloudData.repo)"
        case .ready: store.published.updatedAt.formatted(.relative(presentation: .named)).capitalizedFirst
        case .nothingPublished: "BravoVa usa el catálogo que trae dentro."
        case .failed(let error): error.errorDescription ?? ""
        }
    }
}

/// Botón grande de publicar con su estado (publicando, hecho, error)
struct PublishButton: View {
    @Environment(DevStore.self) private var store
    let count: Int

    var body: some View {
        VStack(spacing: 10) {
            Button {
                Task { await store.publish() }
            } label: {
                HStack {
                    if store.publishState == .publishing { ProgressView().tint(.white) }
                    Text(label).fontWeight(.semibold)
                }
                .frame(maxWidth: .infinity, minHeight: 30)
            }
            .buttonStyle(.glassProminent)
            .controlSize(.large)
            .disabled(count == 0 || !store.hasToken || store.publishState == .publishing)

            if let message {
                Label(message.text, systemImage: message.symbol)
                    .font(.footnote)
                    .foregroundStyle(message.color)
                    .multilineTextAlignment(.center)
                    .transition(.opacity)
            }
        }
        .animation(.snappy, value: store.publishState)
        .sensoryFeedback(trigger: store.publishState) { _, new in
            switch new {
            case .done: .success
            case .failed: .error
            default: nil
            }
        }
    }

    private var label: String {
        if store.publishState == .publishing { return "Publicando…" }
        return count == 0 ? "Nada que publicar" : "Publicar \(count) \(count == 1 ? "cambio" : "cambios")"
    }

    private var message: (text: String, symbol: String, color: Color)? {
        if !store.hasToken { return ("Para publicar, agrega el token de GitHub en Ajustes.", "key", .secondary) }
        switch store.publishState {
        case .done(let revision): return ("Revisión \(revision) publicada.", "checkmark.circle.fill", Brand.positive)
        case .failed(let error): return (error.errorDescription ?? "", "exclamationmark.triangle.fill", .red)
        default: return nil
        }
    }
}

private extension String {
    var capitalizedFirst: String { prefix(1).uppercased() + dropFirst() }
}
