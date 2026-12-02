import SwiftUI

/// El aviso que sale arriba en Inicio de BravoVa (horarios, ofertas, cierres), con vista previa
struct NoticeScreen: View {
    @Environment(DevStore.self) private var store

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle("Mostrar en Inicio", isOn: binding(\.active, default: false))
                    TextField("Título", text: binding(\.title, default: ""))
                    TextField("Mensaje", text: binding(\.message, default: ""), axis: .vertical)
                        .lineLimit(2...5)
                } footer: {
                    Text("Título hasta 60 letras y mensaje hasta 240. El cliente lo puede cerrar; vuelve a salir si lo cambias.")
                }

                Section("Así se verá en BravoVa") {
                    NoticePreview(notice: store.draft.notice)
                        .listRowInsets(EdgeInsets(top: 12, leading: 12, bottom: 12, trailing: 12))
                }

                if store.draft.notice != nil {
                    Section {
                        Button("Quitar el aviso", role: .destructive) {
                            withAnimation(.snappy) { store.draft.notice = nil }
                        }
                    }
                }
            }
            .keyboardDismissable()
            .navigationTitle("Aviso")
        }
    }

    /// Campo del aviso del borrador (lo crea al empezar a escribir)
    private func binding<V>(_ field: WritableKeyPath<RemoteContent.Notice, V>, default value: V) -> Binding<V> {
        Binding(
            get: { store.draft.notice?[keyPath: field] ?? value },
            set: { newValue in
                var notice = store.draft.notice ?? RemoteContent.Notice(title: "", message: "", active: true)
                notice[keyPath: field] = newValue
                store.draft.notice = notice
            })
    }
}

/// Réplica de la tarjeta de aviso de Inicio de BravoVa
struct NoticePreview: View {
    let notice: RemoteContent.Notice?

    var body: some View {
        if let notice, notice.active, !(notice.title + notice.message).isBlank {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: "megaphone.fill").font(.title3).foregroundStyle(Brand.bravoRed)
                VStack(alignment: .leading, spacing: 4) {
                    if !notice.title.isEmpty { Text(notice.title).font(.headline) }
                    if !notice.message.isEmpty { Text(notice.message).font(.subheadline).foregroundStyle(.secondary) }
                }
                Spacer(minLength: 0)
                Image(systemName: "xmark").font(.footnote.weight(.bold)).foregroundStyle(.secondary)
            }
            .padding(14)
            .background(Brand.bravoRed.opacity(0.08), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        } else {
            Label("Sin aviso en Inicio", systemImage: "megaphone")
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, minHeight: 60)
        }
    }
}
