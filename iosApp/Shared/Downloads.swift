import SwiftUI
import Shared

/// Where downloaded things live: Application Support/Mushaf/… (kept, never purged by the system).
enum Storage {
    static let root: URL = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("Mushaf", isDirectory: true)

    static func dir(_ name: String) -> URL {
        let url = root.appendingPathComponent(name, isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    static func page(_ n: Int) -> URL { dir("pages").appendingPathComponent("\(n).jpg") }

    /// A page shipped with the app (tools/make-pages.py), so the book reads with no connection.
    static func shippedPage(_ n: Int) -> URL? { Bundle.main.url(forResource: "\(n)", withExtension: "webp", subdirectory: "pages") }

    /// Whether the pages came with the app (otherwise they're fetched as they're read).
    static let pagesShipped = shippedPage(1) != nil && shippedPage(hdPageCount) != nil

    static func audio(_ reciterId: String, _ url: String) -> URL {
        dir("recitations/\(reciterId)").appendingPathComponent(URL(string: url)?.lastPathComponent ?? url)
    }

    static func timings(_ reciterId: String, _ surah: Int32) -> URL {
        dir("timings").appendingPathComponent("\(reciterId)-\(surah).json")
    }

    static func exists(_ url: URL) -> Bool { FileManager.default.fileExists(atPath: url.path) }

    /// Fetch `url` to `file`, whole or not at all.
    static func fetch(_ url: URL, to file: URL) async throws {
        var request = URLRequest(url: url)
        request.setValue("Mushaf/0.1 (Apple; personal dev build)", forHTTPHeaderField: "User-Agent")
        let (temp, response) = try await URLSession.shared.download(for: request)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
        try? FileManager.default.removeItem(at: file)
        try FileManager.default.moveItem(at: temp, to: file)
    }
}

/// How far along something on the downloads screen is.
struct Progress: Equatable {
    var done = 0
    var total = 0
    var running = false
    var complete: Bool { total > 0 && done >= total }
}

/// Keeping things on the device for offline reading and listening: the muṣḥaf's pages, each
/// reciter's recitation, and the tafāsīr. Downloads run in the background while the app is open.
@MainActor
final class DownloadCenter: ObservableObject {
    static let shared = DownloadCenter()

    @Published private(set) var pages = Progress(total: hdPageCount)
    @Published private(set) var audio: [String: Progress] = [:]
    @Published private(set) var installedTafsirs: Set<String> = []
    @Published private(set) var workingTafsirs: Set<String> = []
    @Published var failed: String?

    private var pageTask: Task<Void, Never>?
    private var audioTasks: [String: Task<Void, Never>] = [:]

    /// The downloaded copy of a reciter's file, if there is one.
    nonisolated static func localAudio(_ reciterId: String, _ url: String) -> URL? {
        let file = Storage.audio(reciterId, url)
        return Storage.exists(file) ? file : nil
    }

    func refresh(sdk: MushafSdk) {
        pages.done = (1...hdPageCount).filter { Storage.exists(Storage.page($0)) }.count
        for r in sdk.reciters() {
            let files = sdk.audioFiles(reciterId: r.id)
            let done = files.filter { Storage.exists(Storage.audio(r.id, $0)) }.count
            audio[r.id] = Progress(done: done, total: files.count, running: audioTasks[r.id] != nil)
        }
        installedTafsirs = sdk.installedTafsirs()
    }

    // MARK: Pages

    /// Fetch every page not yet on the device — about 240 MB — a few at a time.
    func downloadPages() {
        guard pageTask == nil else { return }
        let missing = (1...hdPageCount).filter { !Storage.exists(Storage.page($0)) }
        pages.running = true
        pageTask = Task {
            await withTaskGroup(of: Bool.self) { group in
                var queue = missing[...]
                func next() -> Int? { queue.popFirst() }
                for _ in 0..<3 {
                    guard let p = next() else { break }
                    group.addTask { await Self.fetchPage(p) }
                }
                while let ok = await group.next() {
                    if ok { pages.done += 1 }
                    if Task.isCancelled { group.cancelAll(); break }
                    if let p = next() { group.addTask { await Self.fetchPage(p) } }
                }
            }
            pages.running = false
            pageTask = nil
        }
    }

    nonisolated private static func fetchPage(_ n: Int) async -> Bool {
        guard let url = URL(string: "\(hdPageBase)/\(n).jpg") else { return false }
        return (try? await Storage.fetch(url, to: Storage.page(n))) != nil
    }

    func stopPages() { pageTask?.cancel() }

    func deletePages() {
        stopPages()
        try? FileManager.default.removeItem(at: Storage.dir("pages"))
        pages.done = 0
    }

    // MARK: Recitations

    /// Keep a reciter's whole recitation on the device: every āyah file, or every sūrah file and its
    /// timings for a timed reciter. The player prefers these.
    func downloadAudio(_ reciter: Reciter, sdk: MushafSdk) {
        guard audioTasks[reciter.id] == nil else { return }
        let id = reciter.id
        let files = sdk.audioFiles(reciterId: id)
        let missing = files.filter { !Storage.exists(Storage.audio(id, $0)) }
        audio[id] = Progress(done: files.count - missing.count, total: files.count, running: true)
        audioTasks[id] = Task {
            if reciter.isTimed {
                for s in Int32(1)...114 where !Storage.exists(Storage.timings(id, s)) {
                    if Task.isCancelled { break }
                    if let url = URL(string: reciter.timingUrl(surah: s)) { try? await Storage.fetch(url, to: Storage.timings(id, s)) }
                }
            }
            await withTaskGroup(of: Bool.self) { group in
                var queue = missing[...]
                for _ in 0..<4 {
                    guard let u = queue.popFirst() else { break }
                    group.addTask { await Self.fetchAudio(id, u) }
                }
                while let ok = await group.next() {
                    if ok { audio[id]?.done += 1 }
                    if Task.isCancelled { group.cancelAll(); break }
                    if let u = queue.popFirst() { group.addTask { await Self.fetchAudio(id, u) } }
                }
            }
            audio[id]?.running = false
            audioTasks[id] = nil
        }
    }

    nonisolated private static func fetchAudio(_ reciterId: String, _ url: String) async -> Bool {
        guard let remote = URL(string: url) else { return false }
        return (try? await Storage.fetch(remote, to: Storage.audio(reciterId, url))) != nil
    }

    func stopAudio(_ reciterId: String) { audioTasks[reciterId]?.cancel() }

    func deleteAudio(_ reciterId: String) {
        stopAudio(reciterId)
        try? FileManager.default.removeItem(at: Storage.dir("recitations/\(reciterId)"))
        audio[reciterId]?.done = 0
    }

    // MARK: Tafāsīr

    /// Fetch a tafsīr and store it in the database (the file itself isn't kept).
    func downloadTafsir(_ source: TafsirSource, sdk: MushafSdk) {
        guard !source.bundled, !workingTafsirs.contains(source.id), let url = URL(string: source.url) else { return }
        workingTafsirs.insert(source.id)
        failed = nil
        Task {
            let ok = await Task.detached(priority: .utility) { () -> Bool in
                let file = FileManager.default.temporaryDirectory.appendingPathComponent("tafsir-\(source.id).json")
                guard (try? await Storage.fetch(url, to: file)) != nil,
                      var json = try? String(contentsOf: file, encoding: .utf8) else { return false }
                try? FileManager.default.removeItem(at: file)
                if json.hasPrefix("\u{FEFF}") { json.removeFirst() }
                return sdk.importTafsir(sourceId: source.id, json: json) > 0
            }.value
            workingTafsirs.remove(source.id)
            if !ok { failed = source.nameArabic }
            installedTafsirs = sdk.installedTafsirs()
        }
    }

    func deleteTafsir(_ id: String, sdk: MushafSdk) {
        sdk.removeTafsir(sourceId: id)
        installedTafsirs = sdk.installedTafsirs()
    }
}

/// What can be kept on the device for reading and listening offline: the muṣḥaf's pages, each
/// reciter's recitation, and the tafāsīr — each with its progress and a download / stop / delete.
struct DownloadsView: View {
    let sdk: MushafSdk
    @ObservedObject private var center = DownloadCenter.shared
    @Environment(\.colorScheme) private var scheme

    /// Rough download sizes of the reciters whose totals are known (MB).
    private static let reciterSizes = ["husary-warsh": 1200, "abdulbasit-warsh": 1900, "koushi-warsh": 800]

    var body: some View {
        let palette = Palette.of(scheme)
        List {
            Section("المصحف") {
                if Storage.pagesShipped {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("صفحات المصحف")
                            Text("مضمّنة في التطبيق، تُقرأ دون اتصال").font(.caption).foregroundStyle(palette.muted)
                        }
                    } icon: {
                        Image(systemName: "book").foregroundStyle(palette.accent).frame(width: 40)
                    }
                } else {
                row(title: "صفحات المصحف",
                    detail: "\(numeral(center.pages.done)) من \(numeral(hdPageCount)) صفحة · نحو 240 م.ب",
                    progress: center.pages, palette: palette,
                    leading: AnyView(Image(systemName: "book").foregroundStyle(palette.accent).frame(width: 40)),
                    download: center.downloadPages, stop: center.stopPages, delete: center.deletePages)
                }
            }
            Section("التلاوات") {
                ForEach(sdk.reciters(), id: \.id) { r in
                    let p = center.audio[r.id] ?? Progress()
                    let size = Self.reciterSizes[r.id].map { " · نحو \(numeral($0)) م.ب" } ?? ""
                    row(title: r.nameArabic,
                        detail: p.total == 0 ? "…" : "\(numeral(p.done)) من \(numeral(p.total)) ملف\(size)",
                        progress: p, palette: palette,
                        leading: AnyView(ReciterAvatar(reciter: r, size: 40)),
                        download: { center.downloadAudio(r, sdk: sdk) },
                        stop: { center.stopAudio(r.id) },
                        delete: { center.deleteAudio(r.id) })
                }
            }
            Section("التفاسير") {
                ForEach(sdk.tafsirSources(), id: \.id) { t in
                    let has = center.installedTafsirs.contains(t.id)
                    let busy = center.workingTafsirs.contains(t.id)
                    row(title: t.nameArabic,
                        detail: t.bundled ? "مضمّن في التطبيق" : busy ? "جارٍ التحميل…" : has ? "محمّل"
                            : "\(numeral(Int((t.sizeBytes + 999_999) / 1_000_000))) م.ب",
                        progress: Progress(done: has || t.bundled ? 1 : 0, total: 1, running: busy), palette: palette,
                        leading: nil, indeterminate: busy,
                        download: { center.downloadTafsir(t, sdk: sdk) },
                        stop: nil,
                        delete: t.bundled ? nil : { center.deleteTafsir(t.id, sdk: sdk) })
                }
            }
            if let name = center.failed {
                Text("تعذّر تحميل \(name) — تحقّق من الاتصال وأعد المحاولة.").foregroundStyle(.red)
            }
        }
        .navigationTitle("التنزيلات")
        .onAppear { center.refresh(sdk: sdk) }
    }

    private func row(title: String, detail: String, progress: Progress, palette: Palette, leading: AnyView?,
                     indeterminate: Bool = false, download: @escaping () -> Void, stop: (() -> Void)?,
                     delete: (() -> Void)?) -> some View {
        HStack(spacing: 12) {
            if let leading { leading }
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.headline)
                Text(detail).font(.caption).foregroundStyle(palette.muted)
                if progress.running, !indeterminate, progress.total > 1 {
                    ProgressView(value: Double(progress.done), total: Double(progress.total)).tint(palette.accent)
                }
            }
            Spacer()
            if indeterminate {
                ProgressView().controlSize(.small)
            } else if progress.running, let stop {
                Button(action: stop) { Image(systemName: "pause.circle") }.help("إيقاف التحميل")
            } else if progress.complete {
                Image(systemName: "checkmark.circle.fill").foregroundStyle(palette.accent)
            } else {
                Button(action: download) { Image(systemName: "arrow.down.circle") }.help("تحميل")
            }
            if let delete, progress.done > 0, !progress.running {
                Button(role: .destructive, action: delete) { Image(systemName: "trash") }.help("حذف")
            }
        }
        .buttonStyle(.borderless)
        .font(.title3)
        .padding(.vertical, 4)
    }
}
