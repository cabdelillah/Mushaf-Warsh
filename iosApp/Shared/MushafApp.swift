import SwiftUI
import Shared

@main
struct MushafApp: App {
    @AppStorage(ThemeMode.storageKey) private var appearance = ThemeMode.system

    init() {
        // The shared ḥizb and juzʾ names write numbers as the app does.
        DivisionNames.shared.digits = { numeral(Int(truncating: $0)) }
    }

    var body: some Scene {
        WindowGroup {
            ReaderView()
                // An Arabic app: right-to-left throughout, whatever the device's language. The
                // book draws its own pages and keeps them left-to-right (BookView).
                .environment(\.layoutDirection, .rightToLeft)
                #if os(macOS)
                // On the Mac, SwiftUI's preferredColorScheme gets stuck once it has been switched
                // (it wouldn't go dark again): the app's appearance is set directly instead.
                .onAppear { MacAppearance.shared.start() }
                #else
                .preferredColorScheme(appearance.scheme)
                #endif
        }
    }

}

#if os(macOS)
/// Keeps the Mac app's appearance in step with the light/dark setting, wherever it's changed (the
/// settings, the book's button). The setting is watched directly: an onChange on the App's own
/// stored setting fires only for its first change on macOS, so the switch worked once.
@MainActor
final class MacAppearance {
    static let shared = MacAppearance()
    private var applied: ThemeMode?
    private var observer: NSObjectProtocol?

    func start() {
        apply()
        guard observer == nil else { return }
        observer = NotificationCenter.default.addObserver(forName: UserDefaults.didChangeNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { MacAppearance.shared.apply() }
        }
    }

    private func apply() {
        let mode = ThemeMode(rawValue: UserDefaults.standard.string(forKey: ThemeMode.storageKey) ?? "") ?? .system
        guard mode != applied else { return }
        applied = mode
        switch mode {
        case .system: NSApp.appearance = nil
        case .light: NSApp.appearance = NSAppearance(named: .aqua)
        case .dark: NSApp.appearance = NSAppearance(named: .darkAqua)
        }
    }
}
#endif

