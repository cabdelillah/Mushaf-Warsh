import CoreGraphics
import CoreText
import Foundation

/// Registers the bundled KFGQPC Warsh font (local dev only) and exposes its PostScript name.
/// Returns nil if the font isn't bundled (e.g. a clean/release build) so callers fall back.
enum WarshFont {
    static let postScriptName: String? = register()

    private static func register() -> String? {
        guard
            let url = Bundle.main.url(forResource: "UthmanicWarshV21East", withExtension: "ttf"),
            let data = try? Data(contentsOf: url),
            let provider = CGDataProvider(data: data as CFData),
            let font = CGFont(provider)
        else { return nil }
        CTFontManagerRegisterGraphicsFont(font, nil)
        return font.postScriptName as String?
    }
}
