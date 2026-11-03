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

/// The eighth (0–479) the reader is in: that of the page last read.
func currentEighth(_ sdk: MushafSdk) -> Int? {
    sdk.divisionOfPage(page: Int32(ReadingPosition.page)).map { Int($0.number) }
}

/// «الأحزاب»: the 60 aḥzāb under their 30 ajzāʾ, each a card — its opening words, sūrah and page —
/// with a strip of its 8 eighths to open the book at any of them. The ḥizb being read stands out,
/// its strip filled up to the eighth the reader is in.
struct AhzabSections: View {
    let data: DivisionsData
    let current: Int?
    let open: (Route) -> Void

    var body: some View {
        ForEach(1...30, id: \.self) { juz in
            Section(DivisionNames.shared.juz(n: Int32(juz))) {
                ForEach([juz * 2 - 1, juz * 2], id: \.self) { hizb in
                    let first = (hizb - 1) * 8
                    DivisionCard(data: data, title: DivisionNames.shared.hizb(n: Int32(hizb)),
                                 eighths: first..<first + 8, current: current, open: open)
                }
            }
            .id("juz-\(juz)")
        }
    }
}

/// «الأجزاء»: the 30 ajzāʾ as cards, each with a strip of its 16 eighths — its two aḥzāb side by side.
struct AjzaSections: View {
    let data: DivisionsData
    let current: Int?
    let open: (Route) -> Void

    var body: some View {
        Section {
            ForEach(1...30, id: \.self) { juz in
                let first = (juz - 1) * 16
                DivisionCard(data: data, title: DivisionNames.shared.juz(n: Int32(juz)),
                             eighths: first..<first + 16, current: current, open: open)
            }
        }
    }
}

/// The aḥzāb on their own, opened from the reading bar at the ḥizb being read.
struct AhzabView: View {
    let sdk: MushafSdk
    let hizb: Int
    let open: (Route) -> Void
    @State private var data: DivisionsData?
    @State private var current: Int?

    var body: some View {
        ScrollViewReader { scroll in
            List {
                if let data { AhzabSections(data: data, current: current, open: open) }
            }
            .onAppear {
                data = DivisionsData.of(sdk)
                current = currentEighth(sdk)
                DispatchQueue.main.async { scroll.scrollTo("juz-\((hizb - 1) / 2 + 1)", anchor: .top) }
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        .navigationTitle("الأحزاب")
    }
}

/// A ḥizb or a juzʾ: its name, sūrah and page, and opening words — tap to open the book there — over
/// a strip of its [eighths], one cell each, to open the book at any of them. Quarters (and the half)
/// are the darker cells; the cells already read in the ḥizb being read are filled, its current one gold.
private struct DivisionCard: View {
    let data: DivisionsData
    let title: String
    let eighths: Range<Int>
    let current: Int?
    let open: (Route) -> Void
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let palette = Palette.of(scheme)
        let start = data.all[eighths.lowerBound]
        let here = current.map { eighths.contains($0) } ?? false
        VStack(alignment: .leading, spacing: 0) {
            Button { open(start.route) } label: {
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(title).font(.headline).foregroundStyle(palette.accent)
                        if here { Text("· أنت هنا").font(.caption).foregroundStyle(Color.mushafGold) }
                        Spacer(minLength: 8)
                        Text("سورة \(data.surahNames[start.surah] ?? "") · صفحة \(numeral(Int(start.page)))")
                            .font(.caption).foregroundStyle(palette.muted).lineLimit(1)
                    }
                    Text(data.openings.indices.contains(eighths.lowerBound) ? data.openings[eighths.lowerBound] : "")
                        .font(WarshFont.postScriptName.map { .custom($0, size: 19) } ?? .system(size: 18))
                        .foregroundStyle(palette.ink)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.borderless)
            .padding(.bottom, 10)
            strip(palette)
        }
        .padding(.horizontal, 14).padding(.top, 10).padding(.bottom, 12)
        .background(here ? Color.mushafGold.opacity(0.12) : palette.tint.opacity(0.35),
                    in: RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14)
            .strokeBorder(here ? Color.mushafGold : palette.muted.opacity(0.25), lineWidth: here ? 1.5 : 0.5))
        .listRowInsets(EdgeInsets(top: 4, leading: 12, bottom: 4, trailing: 12))
        .listRowBackground(Color.clear)
        .listRowSeparator(.hidden)
    }

    /// One cell per eighth, right to left as the muṣḥaf runs, with the quarter names under the cells
    /// they begin at (a juzʾ's strip names its two aḥzāb instead).
    @ViewBuilder
    private func strip(_ palette: Palette) -> some View {
        let wide = eighths.count > 8
        HStack(spacing: wide ? 2 : 3) {
            ForEach(eighths, id: \.self) { n in
                let d = data.all[n]
                Button { open(d.route) } label: {
                    RoundedRectangle(cornerRadius: 5).fill(cellColor(n, d, palette)).frame(height: 26)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                .help("\(divisionPlace(d) ?? "") · صفحة \(numeral(Int(d.page)))")
                .accessibilityLabel("\(divisionPlace(d) ?? "") · صفحة \(numeral(Int(d.page)))")
            }
        }
        HStack(spacing: 0) {
            if wide {
                ForEach([eighths.lowerBound / 8 + 1, eighths.lowerBound / 8 + 2], id: \.self) { h in
                    Text(DivisionNames.shared.hizb(n: Int32(h))).frame(maxWidth: .infinity, alignment: .leading)
                }
            } else {
                ForEach([1, 3, 5, 7], id: \.self) { e in
                    Text(e == 7 ? "ثلاثة أرباع" : DivisionNames.shared.eighth(eighth: Int32(e)))
                        .lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
        .font(.caption2).foregroundStyle(palette.muted)
        .padding(.top, 4)
    }

    private func cellColor(_ n: Int, _ d: Division, _ palette: Palette) -> Color {
        guard let current, eighths.contains(current) else {
            return palette.accent.opacity(d.startsQuarter ? 0.30 : 0.14)
        }
        if n < current { return palette.accent.opacity(d.startsQuarter ? 1 : 0.7) }
        if n == current { return .mushafGold }
        return palette.accent.opacity(d.startsQuarter ? 0.30 : 0.14)
    }
}
