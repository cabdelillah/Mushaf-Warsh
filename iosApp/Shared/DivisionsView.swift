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

/// Reciting from an eighth to the end of its eighth, quarter, ḥizb or juzʾ.
typealias Listen = (Division, PlayScope) -> Void

/// Reciting a part: it starts, and the book opens there to follow it.
@MainActor
func listen(_ player: RecitationPlayer, open: @escaping (Route) -> Void) -> Listen {
    { d, scope in
        player.play(from: AyahRef(surah: d.surah, ayah: d.ayah, page: d.page), scope: scope)
        open(d.route)
    }
}

/// The eighth (0–479) the reader is in: while reciting, that of the āyah being recited ([playing]);
/// otherwise that of the page last read.
func currentEighth(_ sdk: MushafSdk, playing: AyahRef? = nil) -> Int? {
    if let p = playing { return sdk.divisionAt(surah: p.surah, ayah: p.ayah).map { Int($0.number) } }
    return sdk.divisionOfPage(page: Int32(ReadingPosition.page)).map { Int($0.number) }
}

/// «الأحزاب»: the 60 aḥzāb under their 30 ajzāʾ, each a card listing its 8 eighths like the contents
/// of a printed muṣḥaf — each with the words it begins with and its page, the quarters marked as the
/// margin marks them (◔ ◑ ◕). Tap a row to open the book there. A card shows only the ḥizb's own
/// row until opened ([expanded] holds the open aḥzāb). The ḥizb being read has a gold border, and the
/// eighth the reader is in is lit.
struct AhzabSections: View {
    let data: DivisionsData
    let current: Int?
    @Binding var expanded: Set<Int>
    let open: (Route) -> Void
    let listen: Listen

    var body: some View {
        ForEach(1...30, id: \.self) { juz in
            Section(DivisionNames.shared.juz(n: Int32(juz))) {
                ForEach([juz * 2 - 1, juz * 2], id: \.self) { hizb in
                    let first = (hizb - 1) * 8
                    DivisionCard(data: data, title: DivisionNames.shared.hizb(n: Int32(hizb)),
                                 rows: Array(first..<first + 8), current: current, open: open, listen: listen,
                                 whole: .hizb, expanded: expanded.contains(hizb)) { expanded.toggle(hizb) }
                }
            }
            .id("juz-\(juz)")
        }
    }
}

/// «الأجزاء»: the 30 ajzāʾ as cards, opening onto their 8 quarters — the two aḥzāb named where they
/// begin. [expanded] holds the open ajzāʾ.
struct AjzaSections: View {
    let data: DivisionsData
    let current: Int?
    @Binding var expanded: Set<Int>
    let open: (Route) -> Void
    let listen: Listen

    var body: some View {
        Section {
            ForEach(1...30, id: \.self) { juz in
                let first = (juz - 1) * 16
                DivisionCard(data: data, title: DivisionNames.shared.juz(n: Int32(juz)),
                             rows: Array(stride(from: first, to: first + 16, by: 2)), current: current,
                             open: open, listen: listen, whole: .juz, expanded: expanded.contains(juz),
                             nameAhzab: true) { expanded.toggle(juz) }
            }
        }
    }
}

/// The aḥzāb on their own, opened from the reading bar at the ḥizb being read.
struct AhzabView: View {
    let sdk: MushafSdk
    let hizb: Int
    let open: (Route) -> Void
    @EnvironmentObject private var player: RecitationPlayer
    @State private var data: DivisionsData?
    @State private var current: Int?
    @State private var expanded: Set<Int>

    init(sdk: MushafSdk, hizb: Int, open: @escaping (Route) -> Void) {
        self.sdk = sdk
        self.hizb = hizb
        self.open = open
        _expanded = State(initialValue: [hizb])
    }

    var body: some View {
        ScrollViewReader { scroll in
            List {
                if let data {
                    AhzabSections(data: data, current: current, expanded: $expanded, open: open,
                                  listen: listen(player, open: open))
                }
            }
            .onChange(of: player.playing?.ref) { _, ref in
                // Following the recitation: "you are here" moves with it, opening the next ḥizb.
                current = currentEighth(sdk, playing: ref)
                if let current { expanded.insert(current / 8 + 1) }
            }
            .onAppear {
                data = DivisionsData.of(sdk)
                current = currentEighth(sdk, playing: player.playing?.ref)
                DispatchQueue.main.async { scroll.scrollTo("juz-\((hizb - 1) / 2 + 1)", anchor: .top) }
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        .navigationTitle("الأحزاب")
    }
}

extension Set where Element == Int {
    mutating func toggle(_ n: Int) {
        withAnimation(.easeInOut(duration: 0.2)) { if contains(n) { remove(n) } else { insert(n) } }
    }
}

/// A ḥizb or a juzʾ: its name and sūrah over one row for each of [rows] (eighths, by number) — only
/// the first until [expanded]; the heading opens and closes it ([onToggle]), and its play button
/// recites it all ([whole]). The row the reader is in — the last one at or before [current] — is lit;
/// with [nameAhzab], rows where a ḥizb begins say which. A row's menu (long press, or right-click)
/// recites from it to the end of its eighth, quarter, ḥizb or juzʾ.
private struct DivisionCard: View {
    let data: DivisionsData
    let title: String
    let rows: [Int]
    let current: Int?
    let open: (Route) -> Void
    let listen: Listen
    let whole: PlayScope
    let expanded: Bool
    var nameAhzab = false
    let onToggle: () -> Void
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let palette = Palette.of(scheme)
        let start = data.all[rows[0]]
        let end = rows[rows.count - 1] + (nameAhzab ? 1 : 0)
        let here = current.map { (rows[0]...end).contains($0) } ?? false
        let lit = here ? rows.last { $0 <= current! } : nil
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 4) {
                Button(action: onToggle) {
                    HStack(spacing: 6) {
                        Text(title).font(.headline).foregroundStyle(palette.accent)
                        if here { Text("· أنت هنا").font(.caption).foregroundStyle(Color.mushafGold) }
                        Spacer(minLength: 8)
                        Text("سورة \(data.surahNames[start.surah] ?? "")").font(.caption).foregroundStyle(palette.muted).lineLimit(1)
                    }
                    .padding(.horizontal, 6).padding(.vertical, 4)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                Button { listen(start, whole) } label: {
                    Image(systemName: "play.circle.fill").font(.title3).foregroundStyle(palette.accent)
                        .frame(width: 32, height: 32).contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                .help("استمع إلى \(title)")
                .accessibilityLabel("استمع إلى \(title)")
                Button(action: onToggle) {
                    Image(systemName: "chevron.down")
                        .font(.caption.weight(.semibold)).foregroundStyle(palette.muted)
                        .rotationEffect(.degrees(expanded ? 180 : 0))
                        .frame(width: 28, height: 32).contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                .help(expanded ? "إخفاء الأثمان" : "إظهار الأثمان")
            }
            ForEach(expanded ? rows : [rows[0]], id: \.self) { n in
                let d = data.all[n]
                row(d, lit: n == lit, tag: nameAhzab && d.startsHizb ? DivisionNames.shared.hizb(n: d.hizb) : nil, palette)
            }
        }
        .padding(.horizontal, 8).padding(.top, 10).padding(.bottom, 6)
        .background(here ? Color.mushafGold.opacity(0.10) : palette.tint.opacity(0.35),
                    in: RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14)
            .strokeBorder(here ? Color.mushafGold : palette.muted.opacity(0.25), lineWidth: here ? 1.5 : 0.5))
        .listRowInsets(EdgeInsets(top: 4, leading: 12, bottom: 4, trailing: 12))
        .listRowBackground(Color.clear)
        .listRowSeparator(.hidden)
    }

    /// One eighth: its mark, the words it begins with — quarters stronger, the eighths between
    /// quieter — and its page. [tag] names a ḥizb beginning there.
    private func row(_ d: Division, lit: Bool, tag: String?, _ palette: Palette) -> some View {
        let words = data.openings.indices.contains(Int(d.number)) ? data.openings[Int(d.number)] : ""
        let place = "\(divisionPlace(d) ?? "") · صفحة \(numeral(Int(d.page)))"
        return Button { open(d.route) } label: {
            HStack(spacing: 8) {
                QuarterMark(division: d, color: lit ? .mushafGold : palette.accent).frame(width: 22)
                Text(words)
                    .font(WarshFont.postScriptName.map { .custom($0, size: d.startsQuarter ? 18 : 17) } ?? .system(size: 17))
                    .fontWeight(d.startsQuarter ? .medium : .regular)
                    .foregroundStyle(d.startsQuarter ? palette.ink : palette.muted)
                    .lineLimit(1)
                Spacer(minLength: 4)
                if let tag { Text(tag).font(.caption).foregroundStyle(palette.accent) }
                Text(numeral(Int(d.page))).font(.caption).foregroundStyle(palette.muted).monospacedDigit()
            }
            .padding(.horizontal, 6).padding(.vertical, 4)
            .frame(minHeight: 40)
            .background(lit ? Color.mushafGold.opacity(0.28) : .clear, in: RoundedRectangle(cornerRadius: 8))
            .contentShape(Rectangle())
        }
        .buttonStyle(.borderless)
        .help(place)
        .accessibilityLabel(place)
        .contextMenu {
            ForEach(Self.listenTo.indices, id: \.self) { i in
                let (scope, part) = Self.listenTo[i]
                Button { listen(d, scope) } label: { Label("استمع إلى نهاية \(part)", systemImage: "play.fill") }
            }
        }
    }

    private static let listenTo: [(PlayScope, String)] = [(.eighth, "الثمن"), (.quarter, "الربع"), (.hizb, "الحزب"), (.juz, "الجزء")]
}

/// How the margin marks an eighth: a full disc where a ḥizb begins, a disc a quarter, half or three
/// quarters filled (◔ ◑ ◕) where a quarter does, a small dot for the eighths between.
private struct QuarterMark: View {
    let division: Division
    let color: Color

    var body: some View {
        if !division.startsQuarter {
            Circle().fill(color.opacity(0.45)).frame(width: 6, height: 6)
        } else {
            let filled = division.startsHizb ? 1.0 : Double(division.quarter - 1) / 4
            ZStack {
                Circle().fill(color.opacity(0.18))
                Pie(fraction: filled).fill(color)
                Circle().strokeBorder(color, lineWidth: 1.2)
            }
            .frame(width: 14, height: 14)
            .environment(\.layoutDirection, .leftToRight)
        }
    }
}

/// A slice from the top, clockwise.
private struct Pie: Shape {
    let fraction: Double
    func path(in rect: CGRect) -> Path {
        let c = CGPoint(x: rect.midX, y: rect.midY)
        var p = Path()
        p.move(to: c)
        p.addArc(center: c, radius: rect.width / 2, startAngle: .degrees(-90),
                 endAngle: .degrees(-90 + 360 * fraction), clockwise: false)
        p.closeSubpath()
        return p
    }
}
