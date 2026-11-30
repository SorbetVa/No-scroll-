import FamilyControls
import ManagedSettings
import StoreKit
import SwiftUI

@main
struct NoScrollApp: App {
    var body: some Scene { WindowGroup { ContentView() } }
}

/// Blocage d'applications entières : Apple ne permet pas de viser un onglet précis.
@MainActor
final class Shield: ObservableObject {
    @Published var selection: FamilyActivitySelection {
        didSet {
            apply()
            if let data = try? JSONEncoder().encode(selection) { UserDefaults.standard.set(data, forKey: "selection") }
        }
    }
    @Published var enabled: Bool {
        didSet {
            UserDefaults.standard.set(enabled, forKey: "enabled")
            apply()
        }
    }
    @Published var error: String?
    private let store = ManagedSettingsStore()

    init() {
        let data = UserDefaults.standard.data(forKey: "selection")
        _selection = Published(initialValue: data.flatMap { try? JSONDecoder().decode(FamilyActivitySelection.self, from: $0) } ?? FamilyActivitySelection())
        enabled = UserDefaults.standard.bool(forKey: "enabled")
        apply()
    }

    func authorize() async -> Bool {
        do {
            try await AuthorizationCenter.shared.requestAuthorization(for: .individual)
            error = nil
            return true
        } catch {
            self.error = NSLocalizedString("ios_denied", comment: "")
            return false
        }
    }

    private func apply() {
        guard enabled else {
            store.clearAllSettings()
            return
        }
        store.shield.applications = selection.applicationTokens.isEmpty ? nil : selection.applicationTokens
        store.shield.applicationCategories = selection.categoryTokens.isEmpty ? nil : .specific(selection.categoryTokens)
        store.shield.webDomains = selection.webDomainTokens.isEmpty ? nil : selection.webDomainTokens
    }
}

/// Café : sur l'App Store, le pourboire passe par l'achat intégré (règle 3.1.1).
@MainActor
final class Tip: ObservableObject {
    @Published var product: Product?
    @Published var thanks = false
    private var updates: Task<Void, Never>?

    init() {
        updates = Task { [weak self] in
            for await result in Transaction.updates { await self?.handle(result) }
        }
    }

    func load() async { product = try? await Product.products(for: ["app.noscroll.ios.coffee"]).first }

    func buy() async {
        guard let product, case .success(let result)? = try? await product.purchase() else { return }
        await handle(result)
    }

    private func handle(_ result: VerificationResult<StoreKit.Transaction>) async {
        guard case .verified(let transaction) = result else { return }
        await transaction.finish()
        thanks = true
    }
}

/// Molette de défilement barrée d'un trait blanc, sur une grille de 60.
struct Logo: View {
    var shift: CGFloat = 0
    var slash: CGFloat = 1

    var body: some View {
        ZStack {
            Capsule().stroke(.white, lineWidth: 3).frame(width: 30, height: 52)
            Chevrons().stroke(.white, style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round)).offset(y: shift)
            Slash().trim(from: 0, to: slash).stroke(.black, style: StrokeStyle(lineWidth: 9, lineCap: .round)).opacity(slash > 0 ? 1 : 0)
            Slash().trim(from: 0, to: slash).stroke(.white, style: StrokeStyle(lineWidth: 3.5, lineCap: .round)).opacity(slash > 0 ? 1 : 0)
        }
        .frame(width: 60, height: 60)
        .accessibilityHidden(true)
    }

    private struct Chevrons: Shape {
        func path(in rect: CGRect) -> Path {
            Path { p in
                p.move(to: CGPoint(x: 24.5, y: 17)); p.addLine(to: CGPoint(x: 30, y: 11.5)); p.addLine(to: CGPoint(x: 35.5, y: 17))
                p.move(to: CGPoint(x: 24.5, y: 43)); p.addLine(to: CGPoint(x: 30, y: 48.5)); p.addLine(to: CGPoint(x: 35.5, y: 43))
            }
        }
    }

    private struct Slash: Shape {
        func path(in rect: CGRect) -> Path {
            Path { p in
                p.move(to: CGPoint(x: 9, y: 9))
                p.addLine(to: CGPoint(x: 51, y: 51))
            }
        }
    }
}

struct ContentView: View {
    @StateObject private var shield = Shield()
    @StateObject private var tip = Tip()
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var picking = false
    @State private var shift: CGFloat = 0
    @State private var slash: CGFloat = 0
    @State private var ready = false

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            ScrollView {
                VStack(spacing: 16) {
                    Color.clear.frame(height: 110)
                    Text(verbatim: "NoScroll").font(.largeTitle.weight(.semibold))
                    Text("tagline").foregroundStyle(.secondary).multilineTextAlignment(.center)
                    card(on: shield.enabled) {
                        Toggle("ios_apps", isOn: Binding(get: { shield.enabled }, set: setShield)).font(.title3.weight(.medium)).tint(.gray)
                        Button("ios_pick") { pick() }.buttonStyle(.bordered)
                        Text("ios_limit").font(.footnote)
                        if let error = shield.error { Text(error).font(.footnote.bold()) }
                    }
                    card(on: false) {
                        Text("ios_safari").font(.title3.weight(.medium))
                        Text("ios_safari_text").font(.subheadline)
                    }
                    card(on: true) {
                        Image("Chibi").resizable().scaledToFit().frame(height: 180).frame(maxWidth: .infinity).accessibilityHidden(true)
                        Text("coffee_text").multilineTextAlignment(.center).frame(maxWidth: .infinity)
                        if let product = tip.product {
                            Button { Task { await tip.buy() } } label: {
                                Text(tip.thanks ? "thanks" : "coffee") + Text(verbatim: tip.thanks ? "" : " · \(product.displayPrice)")
                            }
                            .frame(maxWidth: .infinity, minHeight: 52).background(.black, in: Capsule()).foregroundStyle(.white)
                        }
                    }
                }
                .padding(24)
                .opacity(ready ? 1 : 0)
                .offset(y: ready ? 0 : 24)
                .overlay(alignment: .top) { if ready { Logo().scaleEffect(1.6).padding(.top, 48).transition(.opacity) } }
            }
            if !ready { Logo(shift: shift, slash: slash).scaleEffect(2.8).transition(.scale(scale: 0.6).combined(with: .opacity)) }
        }
        .preferredColorScheme(.dark)
        .familyActivityPicker(isPresented: $picking, selection: $shield.selection)
        .task { await intro() }
        .task { await tip.load() }
    }

    private func card<Content: View>(on: Bool, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 12, content: content)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(20)
            .foregroundStyle(on ? Color.black : Color.white)
            .background(on ? Color.white : Color.black, in: RoundedRectangle(cornerRadius: 24))
            .overlay(RoundedRectangle(cornerRadius: 24).stroke(Color(white: on ? 1 : 0.28), lineWidth: 1.5))
            .animation(.easeInOut(duration: 0.28), value: on)
    }

    private func setShield(_ on: Bool) {
        guard on else { shield.enabled = false; return }
        Task {
            guard await shield.authorize() else { return }
            shield.enabled = true
            if shield.selection.applicationTokens.isEmpty && shield.selection.categoryTokens.isEmpty { picking = true }
        }
    }

    private func pick() {
        Task { if await shield.authorize() { picking = true } }
    }

    /// Le défilement s'emballe, le trait l'arrête, puis le menu apparaît.
    private func intro() async {
        guard !ready else { return }
        if !reduceMotion {
            for y in [-6, 5, -4, 0] as [CGFloat] {
                withAnimation(.easeInOut(duration: 0.2)) { shift = y }
                try? await Task.sleep(nanoseconds: 200_000_000)
            }
            withAnimation(.easeOut(duration: 0.38)) { slash = 1 }
            try? await Task.sleep(nanoseconds: 550_000_000)
        }
        withAnimation(.easeInOut(duration: reduceMotion ? 0 : 0.55)) { ready = true }
    }
}
