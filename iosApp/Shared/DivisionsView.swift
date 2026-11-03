import SwiftUI
import Shared

/// «الحزب 14 · الربع» for an eighth, or nil.
func divisionPlace(_ d: Division?) -> String? {
    d.map { DivisionNames.shared.place(d: $0) }
}

/// What the ajzāʾ and aḥzāb lists show: the eighths, their opening words and the sūrah names —
/// worked out once (it reads every āyah), the first time a list is shown.
final class DivisionsData {
    let all: [Division]
    let openings: [String]
    let surahNames: [Int32: String]

    private init(sdk: MushafSdk) {
        all = sdk.divisions()
        openings = sdk.divisionOpenings(words: 4)
        surahNames = Dictionary(sdk.surahs().map { ($0.number, $0.nameArabic) }, uniquingKeysWith: { a, _ in a })
    }

    private static var cached: DivisionsData?
    static func of(_ sdk: MushafSdk) -> DivisionsData {
        if let cached { return cached }
        let made = DivisionsData(sdk: sdk)
        cached = made
        return made
    }
}

/// Opening the book at an eighth: its page, the āyah it begins in glowing for a moment.
extension Division {
    var route: Route { .opening(Int(page), AyahRef(surah: surah, ayah: ayah, page: page)) }
}

/// «الأحزاب»: the 60 aḥzāb under their 30 ajzāʾ, each opening onto its eighths — quarters and the
/// half in the accent colour, the eighths between them quieter. [expanded] holds the open aḥzāb.
struct AhzabSections: View {
    let data: DivisionsData
    @Binding var expanded: Set<Int>

    var body: some View {
        ForEach(1...30, id: \.self) { juz in
            Section(DivisionNames.shared.juz(n: Int32(juz))) {
                ForEach([juz * 2 - 1, juz * 2], id: \.self) { hizb in
                    let first = (hizb - 1) * 8
                    DivisionRow(data: data, d: data.all[first], title: DivisionNames.shared.hizb(n: Int32(hizb)),
                                expanded: expanded.contains(hizb)) { toggle(hizb) }
                    if expanded.contains(hizb) {
                        ForEach(first + 1..<first + 8, id: \.self) { i in
                            let d = data.all[i]
                            DivisionRow(data: data, d: d, title: DivisionNames.shared.eighth(eighth: d.eighth), nested: true)
                        }
                    }
                }
            }
            .id("juz-\(juz)")
        }
    }

    private func toggle(_ hizb: Int) {
        withAnimation(.easeInOut(duration: 0.2)) {
            if expanded.contains(hizb) { expanded.remove(hizb) } else { expanded.insert(hizb) }
        }
    }
}

/// «الأجزاء»: the 30 ajzāʾ, each opening onto its second ḥizb (the first is where the juzʾ begins).
struct AjzaSections: View {
    let data: DivisionsData
    @Binding var expanded: Set<Int>

    var body: some View {
        Section {
            ForEach(1...30, id: \.self) { juz in
                DivisionRow(data: data, d: data.all[(juz - 1) * 16], title: DivisionNames.shared.juz(n: Int32(juz)),
                            expanded: expanded.contains(juz)) {
                    withAnimation(.easeInOut(duration: 0.2)) {
                        if expanded.contains(juz) { expanded.remove(juz) } else { expanded.insert(juz) }
                    }
                }
                if expanded.contains(juz) {
                    DivisionRow(data: data, d: data.all[(juz - 1) * 16 + 8],
                                title: DivisionNames.shared.hizb(n: Int32(juz * 2)), nested: true)
                }
            }
        }
    }
}

/// The aḥzāb on their own, opened from the reading bar at the ḥizb being read.
struct AhzabView: View {
    let sdk: MushafSdk
    let hizb: Int
    @State private var data: DivisionsData?
    @State private var expanded: Set<Int>

    init(sdk: MushafSdk, hizb: Int) {
        self.sdk = sdk
        self.hizb = hizb
        _expanded = State(initialValue: [hizb])
    }

    var body: some View {
        ScrollViewReader { scroll in
            List {
                if let data { AhzabSections(data: data, expanded: $expanded) }
            }
            .onAppear {
                data = DivisionsData.of(sdk)
                DispatchQueue.main.async { scroll.scrollTo("juz-\((hizb - 1) / 2 + 1)", anchor: .top) }
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        .navigationTitle("الأحزاب")
    }
}

/// One place to open the book at: its name, the sūrah and page, and the words it begins with. Aḥzāb
/// and ajzāʾ have a toggle for what lies within them; a row [nested] under one is indented.
private struct DivisionRow: View {
    let data: DivisionsData
    let d: Division
    let title: String
    var nested = false
    var expanded = false
    var onToggle: (() -> Void)? = nil
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let palette = Palette.of(scheme)
        // Within a ḥizb, the quarters and the half stand out; the eighths between are quieter.
        let strong = !nested || d.startsQuarter
        HStack(spacing: 8) {
            NavigationLink(value: d.route) {
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 8) {
                        Text(title)
                            .font(nested ? .subheadline : .headline)
                            .fontWeight(strong ? .semibold : .regular)
                            .foregroundStyle(strong ? palette.accent : palette.muted)
                        Text("سورة \(data.surahNames[d.surah] ?? "") · صفحة \(numeral(Int(d.page)))")
                            .font(.caption).foregroundStyle(palette.muted).lineLimit(1)
                    }
                    Text(data.openings.indices.contains(Int(d.number)) ? data.openings[Int(d.number)] : "")
                        .font(WarshFont.postScriptName.map { .custom($0, size: nested ? 17 : 19) } ?? .system(size: nested ? 16 : 18))
                        .lineLimit(1)
                }
                .padding(.leading, nested ? 22 : 0)
                .padding(.vertical, 2)
            }
            if let onToggle {
                Button(action: onToggle) {
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .foregroundStyle(palette.muted)
                        .frame(width: 32, height: 32)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                .help(expanded ? "إخفاء" : "التفاصيل")
            }
        }
    }
}
