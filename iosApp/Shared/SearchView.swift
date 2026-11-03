import SwiftUI
import Shared

/// Search the Qur'an: type a word or phrase — vowels and marks don't matter — and every āyah that
/// contains it is listed in muṣḥaf order; choosing one opens the book there with it selected.
struct SearchView: View {
    let sdk: MushafSdk
    @State private var query = ""
    @State private var results: [Ayah] = []
    @State private var total = 0
    @Environment(\.colorScheme) private var scheme
    private static let maxResults: Int32 = 300

    var body: some View {
        let palette = Palette.of(scheme)
        let names = Dictionary(sdk.surahs().map { ($0.number, $0.nameArabic) }, uniquingKeysWith: { a, _ in a })
        List {
            if !query.trimmingCharacters(in: .whitespaces).isEmpty {
                Section {
                    ForEach(results, id: \.self) { a in
                        NavigationLink(value: Route.book(Int(a.page), AyahRef(surah: a.surah, ayah: a.number, page: a.page))) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(["سورة \(names[a.surah] ?? "") · الآية \(numeral(Int(a.number))) · صفحة \(numeral(Int(a.page)))",
                                      divisionPlace(sdk.divisionAt(surah: a.surah, ayah: a.number))]
                                        .compactMap { $0 }.joined(separator: " · "))
                                    .font(.caption).foregroundStyle(palette.accent)
                                Text(a.text)
                                    .font(WarshFont.postScriptName.map { .custom($0, size: 20) } ?? .system(size: 19))
                                    .lineLimit(3)
                            }
                            .padding(.vertical, 2)
                        }
                    }
                } header: {
                    Text(total == 0 ? "لا نتائج"
                         : total > results.count ? "\(numeral(total)) نتيجة — أول \(numeral(results.count))"
                         : "\(numeral(total)) نتيجة")
                }
            }
        }
        .searchable(text: $query, prompt: "ابحث في القرآن")
        .navigationTitle("البحث")
        .task(id: query) {
            try? await Task.sleep(for: .milliseconds(250))     // wait for typing to pause
            guard !Task.isCancelled else { return }
            let q = query
            let (hits, count) = await Task.detached(priority: .userInitiated) {
                (sdk.search(query: q, limit: Self.maxResults), Int(sdk.searchCount(query: q)))
            }.value
            guard q == query else { return }
            results = hits
            total = count
        }
    }
}

/// The āyah's tafsīr: the tafāsīr on the device to choose from (the choice is remembered), and the
/// chosen one's text — a passage per Ḥafṣ āyah when this Warsh āyah joins or splits them.
struct TafsirSection: View {
    let sdk: MushafSdk
    let ref: AyahRef
    @AppStorage("tafsirSource") private var chosen = "muyassar"
    @ObservedObject private var center = DownloadCenter.shared
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let palette = Palette.of(scheme)
        let available = sdk.tafsirSources().filter { center.installedTafsirs.contains($0.id) }
        let source = available.first { $0.id == chosen } ?? available.first
        let passages = source.map { sdk.tafsir(sourceId: $0.id, surah: ref.surah, ayah: ref.ayah) } ?? []
        VStack(alignment: .leading, spacing: 10) {
            Text("التفسير").font(.headline).foregroundStyle(palette.accent)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(available, id: \.id) { t in
                        Button { chosen = t.id } label: {
                            Text(t.nameArabic).font(.callout)
                                .padding(.horizontal, 12).padding(.vertical, 6)
                                .foregroundStyle(t.id == source?.id ? Color.white : palette.ink)
                                .background(t.id == source?.id ? Color.mushafGreen : palette.tint, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                    NavigationLink(value: Route.downloads) {
                        Label("تفاسير أخرى", systemImage: "arrow.down.circle").font(.callout)
                    }
                }
            }
            if passages.isEmpty {
                Text("لا يوجد تفسير لهذه الآية في هذا الكتاب.").foregroundStyle(palette.muted)
            }
            ForEach(passages, id: \.hafsAyah) { p in
                if passages.count > 1 {
                    Text("الآية \(numeral(Int(p.hafsAyah))) في عدّ حفص").font(.caption).foregroundStyle(palette.muted)
                }
                Text(p.text).lineSpacing(6).textSelection(.enabled)
            }
        }
        .onAppear { center.refresh(sdk: sdk) }
    }
}
