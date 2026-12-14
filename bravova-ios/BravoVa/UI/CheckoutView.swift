import SwiftUI
import LocalAuthentication

/// Confirmar pedido: forma de entrega, sucursal o dirección guardada, forma de pago y Face ID.
/// No se guardan tarjetas ni se cobra nada en la app.
struct CheckoutView: View {
    @Environment(AppState.self) private var app
    @Environment(\.dismiss) private var dismiss
    @AppStorage("entrega.modo") private var modeRaw = FulfillmentMode.pickup.rawValue
    @AppStorage("entrega.sucursal") private var bravoBranch = ""
    @AppStorage("entrega.sucursal.arca") private var arcaBranch = ""
    /// Dirección guardada a la que va este pedido (se propone la última usada)
    @State private var addressID: UUID?
    @AppStorage("pago.forma") private var paymentRaw = PaymentOption.offered[0].rawValue
    @State private var authError: String?
    @State private var placed: Order?
    @State private var working = false

    private var branch: String { app.store == .bravo ? bravoBranch : arcaBranch }
    private var branchSelection: Binding<String> {
        Binding(
            get: { app.store == .bravo ? bravoBranch : arcaBranch },
            set: { if app.store == .bravo { bravoBranch = $0 } else { arcaBranch = $0 } }
        )
    }
    private var mode: FulfillmentMode { FulfillmentMode(rawValue: modeRaw) ?? .pickup }
    private var branches: [String] { Catalog.shared.branches(for: app.store) }
    @State private var extras = OrderExtras()
    @State private var forSomeoneElse = false
    @AppStorage("sustitucion") private var substitution = "similar"

    private var subtotal: Int { app.cart.subtotal(app.store) }
    private var address: SavedAddress? { app.addresses.address(addressID) }
    /// Envío publicado desde BravDev para esta tienda; sin publicar no se inventa un monto
    private var fee: Int? { Catalog.shared.content.deliveryFee(for: app.store.rawValue) }
    /// Puntos Bravísima (solo Bravo): se pueden usar desde 100, hasta el subtotal
    @State private var usePoints = false
    private var pointsBalance: Int { app.store == .bravo ? app.bravisimaPoints.balance : 0 }
    private var pointsAvailable: Int { BravisimaPoints.redeemable(balance: pointsBalance, subtotal: subtotal) }
    private var redeem: Int { usePoints ? pointsAvailable : 0 }
    private var total: Int { subtotal + (mode == .delivery ? extras.tip + (fee ?? 0) : 0) - redeem }
    private var approx: String { app.cart.hasWeighed(app.store) ? "≈ " : "" }
    private var rncValid: Bool { [9, 11].contains(extras.rnc.filter(\.isNumber).count) }
    private var canConfirm: Bool {
        app.cart.itemCount(app.store) > 0 && (mode == .pickup ? branches.contains(branch) : address != nil)
            && (extras.ncf == "B02" || rncValid)
            && (!forSomeoneElse || (!extras.recipient.isBlank && !extras.recipientPhone.isBlank))
    }

    var body: some View {
        if let placed {
            OrderPlacedView(order: placed) { app.showCart = false }
        } else {
            form
        }
    }

    private var form: some View {
        Form {
            if Connectivity.shared.isOffline {
                Section {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Sin conexión").font(.subheadline.weight(.semibold))
                            Text("Puedes confirmar igual: el pedido queda esperando y se confirma solo en cuanto vuelva internet.")
                                .font(.footnote).foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "wifi.slash").foregroundStyle(.orange)
                    }
                }
            }
            Section("Entrega") {
                Picker("Forma de entrega", selection: $modeRaw) {
                    ForEach(FulfillmentMode.allCases) { Label($0.title, systemImage: $0.symbol).tag($0.rawValue) }
                }
                .pickerStyle(.inline)
                .labelsHidden()
                if mode == .pickup {
                    Picker("Sucursal", selection: branchSelection) {
                        Text("Elige una").tag("")
                        ForEach(branches, id: \.self) { Text($0).tag($0) }
                    }
                } else {
                    if !app.addresses.all.isEmpty {
                        Picker("Entregar en", selection: $addressID) {
                            ForEach(app.addresses.all) { Text($0.title).tag(Optional($0.id)) }
                        }
                    }
                    if let address {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(address.text).font(.subheadline)
                            if !address.reference.isBlank {
                                Text(address.reference).font(.footnote).foregroundStyle(.secondary)
                            }
                            Label(address.point == nil ? "Sin punto en el mapa" : "Puerta marcada en el mapa",
                                  systemImage: address.point == nil ? "mappin.slash" : "mappin.and.ellipse")
                                .font(.footnote)
                                .foregroundStyle(address.point == nil ? Color.secondary : app.store.accent)
                        }
                        NavigationLink { AddressEditor(address: address) } label: {
                            Label("Cambiar esta dirección", systemImage: "pencil")
                        }
                    }
                    NavigationLink {
                        AddressEditor(address: nil) { saved in addressID = saved.id }
                    } label: {
                        Label(app.addresses.all.isEmpty ? "Añadir dirección de entrega" : "Otra dirección", systemImage: "plus")
                    }
                }
                Picker(mode == .pickup ? "Horario para recoger" : "Horario de entrega", selection: $extras.slot) {
                    ForEach(OrderExtras.slots, id: \.self) { Text($0).tag($0) }
                }
            }
            if mode == .delivery {
                Section {
                    Picker("Propina para el repartidor", selection: $extras.tip) {
                        ForEach(OrderExtras.tips, id: \.self) { Text($0 == 0 ? "Sin propina" : Money.rd($0)).tag($0) }
                    }
                    .pickerStyle(.segmented)
                } header: {
                    Text("Propina")
                } footer: {
                    Text("Va completa al repartidor.")
                }
            }
            Section {
                Picker("Comprobante", selection: $extras.ncf) {
                    Text("Consumidor final (B02)").tag("B02")
                    Text("Crédito fiscal (B01)").tag("B01")
                }
                if extras.ncf == "B01" {
                    TextField("RNC o cédula", text: $extras.rnc)
                        .keyboardType(.numberPad)
                }
            } header: {
                Text("Comprobante fiscal (NCF)")
            } footer: {
                if extras.ncf == "B01" && !rncValid {
                    Text("El RNC tiene 9 dígitos y la cédula 11.").foregroundStyle(.red)
                }
            }
            Section {
                Toggle("Pago desde el exterior", isOn: $forSomeoneElse.animation())
                if forSomeoneElse {
                    TextField("Nombre de quien recibe", text: $extras.recipient)
                        .textContentType(.name)
                    TextField("Teléfono de quien recibe", text: $extras.recipientPhone)
                        .keyboardType(.phonePad)
                        .textContentType(.telephoneNumber)
                }
            } footer: {
                Text("Para la diáspora: compras desde fuera y alguien en RD recibe o recoge el pedido.")
            }
            Section("Pago") {
                Picker("Forma de pago", selection: $paymentRaw) {
                    ForEach(PaymentOption.offered) { Label($0.title, systemImage: $0.symbol).tag($0.rawValue) }
                }
                .pickerStyle(.inline)
                .labelsHidden()
                // Lo guardado antes (efectivo, tarjeta al recibir) ya no se ofrece: queda marcada la primera
                .onAppear { paymentRaw = payment.rawValue }
            }
            if app.store == .bravo {
                Section {
                    if pointsAvailable > 0 {
                        Toggle(isOn: $usePoints.animation()) {
                            Label {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Usar mis puntos")
                                    Text("Tienes \(pointsBalance) · descuentas \(Money.rd(pointsAvailable))")
                                        .font(.footnote).foregroundStyle(.secondary)
                                }
                            } icon: {
                                Image(systemName: "creditcard")
                            }
                        }
                    } else {
                        LabeledContent {
                            Text("\(pointsBalance) de \(BravisimaPoints.minimumToRedeem) para canjear")
                        } label: {
                            Label("Tus puntos", systemImage: "creditcard")
                        }
                    }
                } header: {
                    Text("Bravísima")
                } footer: {
                    Text("1 punto = RD$1. Se canjean desde \(BravisimaPoints.minimumToRedeem) puntos; el descuento se aplica al pagar, presentando tu membresía. Es un saldo estimado con tus pedidos de BravoVa: el oficial lo da Bravo.")
                }
            }
            Section {
                LabeledContent("Artículos", value: "\(app.cart.itemCount(app.store))")
                LabeledContent("Subtotal", value: approx + Money.rd(subtotal))
                if mode == .delivery {
                    LabeledContent("Envío", value: fee.map { $0 == 0 ? "Gratis" : Money.rd($0) } ?? "Se confirma al entregar")
                    if extras.tip > 0 { LabeledContent("Propina", value: Money.rd(extras.tip)) }
                }
                if redeem > 0 {
                    LabeledContent("Puntos Bravísima", value: "−" + Money.rd(redeem))
                }
                LabeledContent {
                    Text(approx + Money.rd(total)).bold().monospacedDigit()
                } label: {
                    Text(mode == .delivery && fee == nil ? "Total sin envío" : "Total").bold()
                }
                if app.store == .bravo {
                    LabeledContent("Puntos que ganas (estimado)", value: "\(BravisimaPoints.earned(subtotal: subtotal, used: redeem))")
                }
            } footer: {
                Text(footer)
            }
            if let authError {
                Section { Label(authError, systemImage: "exclamationmark.triangle").foregroundStyle(.red) }
            }
        }
        .keyboardDismissable()
        .navigationTitle("Confirmar pedido")
        .navigationBarTitleDisplayMode(.inline)
        .safeAreaInset(edge: .bottom) {
            Button { Task { await confirm() } } label: {
                Group {
                    if working { ProgressView() } else {
                        Label("Confirmar \(approx)\(Money.rd(total))", systemImage: "faceid")
                    }
                }
                .frame(maxWidth: .infinity)
            }
            .buttonStyle(.glassProminent)
            .controlSize(.large)
            .disabled(!canConfirm || working)
            .padding()
        }
        .onAppear {
            // La sucursal guardada puede ser de la otra tienda: solo vale si está en la lista de esta
            if !branches.contains(branch) { branchSelection.wrappedValue = branches.count == 1 ? branches[0] : "" }
            // La dirección de la vez pasada, o la que se acaba de borrar deja de valer
            if address == nil { addressID = app.addresses.preferred?.id }
        }
    }

    private var payment: PaymentOption {
        PaymentOption.offered.first { $0.rawValue == paymentRaw } ?? PaymentOption.offered[0]
    }

    private var footer: String {
        let weighed = app.cart.hasWeighed(app.store) ? " Lo que se vende por libra se pesa al preparar: el total puede variar un poco." : ""
        let noFee = mode == .delivery && fee == nil ? " El envío se confirma al entregar." : ""
        return "El cobro con \(payment.title) lo hace Bravo al confirmar tu pedido: BravoVa no cobra ni guarda tarjetas ni datos de pago." + noFee + weighed
    }

    private func confirm() async {
        working = true
        defer { working = false }
        authError = nil
        let context = LAContext()
        var error: NSError?
        // Con Face ID o el código del iPhone; sin ninguno configurado se confirma directo
        if context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &error) {
            do {
                guard try await context.evaluatePolicy(.deviceOwnerAuthentication,
                                                       localizedReason: "Confirma tu pedido") else { return }
            } catch {
                authError = "No se confirmó el pedido. Inténtalo de nuevo."
                return
            }
        }
        var final = extras
        final.substitution = substitution
        final.reference = address?.reference ?? ""
        final.deliveryFee = mode == .delivery ? fee : nil
        if mode == .pickup { final.tip = 0; final.reference = "" }
        if !forSomeoneElse { final.recipient = ""; final.recipientPhone = "" }
        if mode == .delivery, let id = addressID { app.addresses.prefer(id) }
        let order = app.orders.place(cart: app.cart, store: app.store, mode: mode, branch: branch,
                                     address: mode == .delivery ? address?.text ?? "" : "",
                                     payment: payment,
                                     extras: final, point: address?.point, online: !Connectivity.shared.isOffline,
                                     pointsUsed: redeem, owner: app.auth.user?.uid)
        Haptics.shared.play(.orderPlaced)
        Motion.run(Motion.bouncy) { placed = order }
        let track = OrderProgress(order: order)
        LiveOrder.update(order: order, track: track, stage: track.stage())
        Task { await Notifier.schedule(for: order) }
    }
}

struct OrderPlacedView: View {
    let order: Order
    let done: () -> Void

    var body: some View {
        VStack(spacing: 20) {
            Spacer()
            let waiting = order.isWaitingForConnection
            Image(systemName: waiting ? "wifi.slash" : "checkmark.circle.fill")
                .font(.system(size: 72))
                .foregroundStyle(waiting ? Color.orange : Brand.positive)
                .symbolEffect(.bounce, options: .nonRepeating)
            Text(waiting ? "Pedido \(order.id) guardado" : "Pedido \(order.id) listo")
                .font(.title2.bold())
            let total = (order.hasWeighed ? "≈ " : "") + Money.rd(order.total)
            Text(waiting
                 ? "Total \(total) · \(order.itemCount) artículos.\nNo hay conexión: se confirma solo en cuanto vuelva internet."
                 : "Total \(total) · \(order.itemCount) artículos.\nLo encuentras en Cuenta › Mis pedidos.")
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
            if let pin = order.pin {
                VStack(spacing: 4) {
                    Text("Código de entrega").font(.footnote).foregroundStyle(.secondary)
                    Text(pin)
                        .font(.title.bold())
                        .monospacedDigit()
                        .tracking(6)
                        .foregroundStyle(StoreMode.named(order.store).accent)
                }
                .padding(.horizontal, Space.xl).padding(.vertical, Space.m)
                .surface(Radius.card)
                .accessibilityElement(children: .combine)
            }
            Spacer()
            NavigationLink {
                TrackingView(order: order)
            } label: {
                Label("Seguir mi pedido", systemImage: "map").frame(maxWidth: .infinity)
            }
            .buttonStyle(.glass)
            .controlSize(.large)
            Button(action: done) { Text("Listo").frame(maxWidth: .infinity) }
                .buttonStyle(.glassProminent)
                .controlSize(.large)
        }
        .padding()
        .overlay { ConfettiBurst().allowsHitTesting(false).ignoresSafeArea() }
        .navigationBarBackButtonHidden()
    }
}

/// Celebración de la 3.1: una sola ráfaga de papelitos (2.5 s) con los colores de la tienda.
/// Con "Reducir movimiento" no se muestra.
struct ConfettiBurst: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var start = Date()
    private let pieces: [(angle: Double, speed: Double, spin: Double, color: Int, w: Double)] = (0..<70).map { _ in
        (Double.random(in: -.pi * 0.95 ... -.pi * 0.05), Double.random(in: 380...820),
         Double.random(in: -6...6), Int.random(in: 0..<4), Double.random(in: 6...11))
    }

    var body: some View {
        if !reduceMotion {
            TimelineView(.animation) { ctx in
                let t = ctx.date.timeIntervalSince(start)
                Canvas { g, size in
                    guard t < 2.6 else { return }
                    let colors: [Color] = [Brand.bravoRed, Brand.arcaTeal, .yellow, .orange]
                    let origin = CGPoint(x: size.width / 2, y: size.height * 0.38)
                    for p in pieces {
                        let x = origin.x + cos(p.angle) * p.speed * t
                        let y = origin.y + sin(p.angle) * p.speed * t + 900 * t * t / 2
                        var c = g
                        c.opacity = max(0, 1 - t / 2.6)
                        c.translateBy(x: x, y: y)
                        c.rotate(by: .radians(p.spin * t))
                        c.fill(Path(CGRect(x: -p.w / 2, y: -p.w / 4, width: p.w, height: p.w / 2)),
                               with: .color(colors[p.color]))
                    }
                }
            }
        }
    }
}
