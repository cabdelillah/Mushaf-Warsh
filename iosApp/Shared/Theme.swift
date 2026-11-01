import SwiftUI
import Shared

/// Light or dark: following the device, or chosen in the app (saved as "appearance").
enum ThemeMode: String, CaseIterable, Identifiable {
    case system, light, dark
    var id: String { rawValue }

    var label: String {
        switch self {
        case .system: return "تلقائي"
        case .light: return "فاتح"
        case .dark: return "داكن"
        }
    }

    /// What to force on the window: nothing for "follow the device".
    var scheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }

    static let storageKey = "appearance"
}

/// Which side of the book the āyah and tafsīr panel opens on (saved as "panelSide").
enum PanelSide: String, CaseIterable, Identifiable {
    case right, left
    var id: String { rawValue }
    var label: String { self == .right ? "يمين" : "يسار" }
    static let storageKey = "panelSide"
}

/// The deep green and gold of the app: the same in light and dark.
extension Color {
    static let mushafGreen = Color(red: 0x0B / 255, green: 0x4A / 255, blue: 0x38 / 255)
    static let mushafGold = Color(red: 0xD9 / 255, green: 0xB4 / 255, blue: 0x5A / 255)

    /// An ARGB colour as the shared code gives it (0xAARRGGBB).
    init(argb: Int32) {
        let v = UInt32(bitPattern: argb)
        self.init(red: Double(v >> 16 & 0xFF) / 255, green: Double(v >> 8 & 0xFF) / 255, blue: Double(v & 0xFF) / 255)
    }
}

/// The app's colours for light or dark; everything drawn on the background comes from here.
struct Palette {
    let accent: Color   // green text and icons on the background
    let tint: Color     // a soft green panel
    let ink: Color      // main text
    let muted: Color    // secondary text
    let raised: Color   // small buttons sitting on a tinted panel

    static func of(_ scheme: ColorScheme) -> Palette {
        scheme == .dark
            ? Palette(accent: Color(red: 0x86 / 255, green: 0xC9 / 255, blue: 0xA8 / 255),
                      tint: Color(red: 0x24 / 255, green: 0x33 / 255, blue: 0x2C / 255),
                      ink: Color(red: 0xE6 / 255, green: 0xE0 / 255, blue: 0xD4 / 255),
                      muted: Color(red: 0x9A / 255, green: 0x95 / 255, blue: 0x8B / 255),
                      raised: Color(red: 0x30 / 255, green: 0x2E / 255, blue: 0x2A / 255))
            : Palette(accent: .mushafGreen,
                      tint: Color(red: 0xDD / 255, green: 0xEF / 255, blue: 0xE6 / 255),
                      ink: Color(red: 0x1C / 255, green: 0x2B / 255, blue: 0x25 / 255),
                      muted: Color(red: 0x6B / 255, green: 0x7A / 255, blue: 0x73 / 255),
                      raised: .white)
    }
}

/// How pages look at night (shared with Android): charcoal paper, off-white ink, heavier strokes.
enum Night {
    static let tone = NightTone.companion.Bold
    /// The paper colour of a page at night (white paper in [tone]).
    static let paper = Color(argb: tone.apply(argb: Int32(bitPattern: 0xFFFF_FFFF)))
}
