import SwiftUI

/// Token de GitHub (solo en el llavero de este iPhone), a dónde se publica y cómo llega a BravoVa
struct DevSettingsScreen: View {
    @Environment(DevStore.self) private var store
    @Environment(AppLock.self) private var lock
    @Environment(\.openURL) private var openURL
    @State private var newToken = ""
    @State private var checking = false
    @State private var result: (ok: Bool, text: String)?

    private static let createTokenURL = URL(string: "https://github.com/settings/personal-access-tokens/new")!

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    if store.hasToken {
                        LabeledContent("Token guardado", value: TokenVault.hint ?? "••••")
                            .monospacedDigit()
                        Button("Quitar el token", role: .destructive) {
                            store.removeToken()
                            result = nil
                        }
                    } else {
                        SecureField("Pega aquí el token", text: $newToken)
                            .textContentType(.password)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                        Button {
                            Task { await save() }
                        } label: {
                            HStack {
                                Text("Guardar y comprobar")
                                if checking { Spacer(); ProgressView() }
                            }
                        }
                        .disabled(newToken.isBlank || checking)
                    }
                    if let result {
                        Label(result.text, systemImage: result.ok ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                            .font(.footnote)
                            .foregroundStyle(result.ok ? Brand.positive : .red)
                    }
                } header: {
                    Text("Token de GitHub")
                } footer: {
                    Text("Se guarda solo en el llavero de este iPhone. Sin token, BravDev muestra lo publicado pero no puede publicar.")
                }

                Section {
                    Label("Pide Face ID o el código del iPhone al abrir y al volver a la app", systemImage: "lock.shield")
                    Button("Bloquear ahora", systemImage: "lock") { lock.lock() }
                } header: {
                    Text("Seguridad")
                } footer: {
                    Text("Aunque alguien tenga tu iPhone desbloqueado, no puede abrir BravDev ni publicar sin tu cara o tu código.")
                }

                Section("Cómo crear el token") {
                    Step(n: 1, text: "Abre GitHub › Fine-grained tokens › Generate new token.")
                    Step(n: 2, text: "En Repository access elige «Only select repositories» y marca \(CloudData.repo).")
                    Step(n: 3, text: "En Permissions pulsa «Add permissions», busca Contents, márcalo y cámbialo a «Read and write». Nada más.")
                    Step(n: 4, text: "Ponle vencimiento (por ejemplo 90 días), créalo y pégalo arriba.")
                    Button("Abrir GitHub") { openURL(Self.createTokenURL) }
                }

                Section {
                    LabeledContent("Repositorio", value: "\(CloudData.owner)/\(CloudData.repo)")
                    LabeledContent("Archivo", value: CloudData.path)
                    Button("Ver en GitHub") { openURL(CloudData.webURL) }
                } header: {
                    Text("Dónde se publica")
                } footer: {
                    Text("Es un repositorio solo de datos: el token no puede tocar el código de BravoVa.")
                }

                Section("Qué cambia sin reinstalar") {
                    Label("Precios, nombres y etiquetas", systemImage: "tag")
                    Label("Ocultar o mostrar productos", systemImage: "eye")
                    Label("Aviso en Inicio", systemImage: "megaphone")
                    Label("Pantallas y funciones nuevas necesitan una versión nueva de la app", systemImage: "arrow.down.app")
                        .foregroundStyle(.secondary)
                }

                Section {
                    LabeledContent("Versión", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
                    LabeledContent("Catálogo de la app", value: "\(store.bravo.count + store.arca.count) productos")
                } footer: {
                    Text("BravDev · Diseñado por BravoVa en RD. Expertos en desarrollar barato.")
                }
            }
            .keyboardDismissable()
            .navigationTitle("Ajustes")
        }
    }

    private func save() async {
        checking = true
        let error = await store.saveToken(newToken)
        newToken = ""
        checking = false
        if let error {
            result = (ok: false, text: error.errorDescription ?? "")
        } else {
            result = (ok: true, text: "Listo: puede publicar en \(CloudData.repo).")
        }
    }
}

private struct Step: View {
    let n: Int
    let text: String

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 10) {
            Text("\(n)")
                .font(.caption.weight(.bold))
                .foregroundStyle(.white)
                .frame(width: 20, height: 20)
                .background(Brand.bravoRed, in: Circle())
            Text(text).font(.subheadline)
        }
    }
}
