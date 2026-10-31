import SwiftUI

@main
struct MushafApp: App {
    @AppStorage(ThemeMode.storageKey) private var appearance = ThemeMode.system

    var body: some Scene {
        WindowGroup {
            ReaderView()
                // An Arabic app: right-to-left throughout, whatever the device's language. The
                // book draws its own pages and keeps them left-to-right (BookView).
                .environment(\.layoutDirection, .rightToLeft)
                #if os(macOS)
                // On the Mac, SwiftUI's preferredColorScheme gets stuck once it has been switched
                // (it wouldn't go dark again): set the app's appearance directly instead.
                .onAppear { applyAppearance(appearance) }
                .onChange(of: appearance) { _, mode in applyAppearance(mode) }
                #else
                .preferredColorScheme(appearance.scheme)
                #endif
        }
    }

    #if os(macOS)
    private func applyAppearance(_ mode: ThemeMode) {
        switch mode {
        case .system: NSApp.appearance = nil
        case .light: NSApp.appearance = NSAppearance(named: .aqua)
        case .dark: NSApp.appearance = NSAppearance(named: .darkAqua)
        }
    }
    #endif
}
