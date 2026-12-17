import SwiftUI
import ImageIO
import Shared

// MARK: - Helpers

/// Show numbers in Arabic-Indic digits (٠١٢…) instead of Western ones — to become a setting.
/// Numbers in Arabic-Indic digits (٠١٢…) rather than Western ones: chosen in the settings.
var arabicIndicDigits: Bool { UserDefaults.standard.bool(forKey: arabicDigitsKey) }
let arabicDigitsKey = "arabicDigits"

/// A number as the app shows it: Western digits unless `arabicIndicDigits`.
func numeral(_ n: Int) -> String {
    guard arabicIndicDigits else { return String(n) }
    let map: [Character: Character] = [
        "0": "٠", "1": "١", "2": "٢", "3": "٣", "4": "٤",
        "5": "٥", "6": "٦", "7": "٧", "8": "٨", "9": "٩",
    ]
    return String(String(n).map { map[$0] ?? $0 })
}

/// An āyah on screen. `page` is where it was tapped (0 if unknown, e.g. opened from elsewhere).
struct AyahRef: Hashable, Identifiable {
    let surah: Int32; let ayah: Int32; var page: Int32 = 0
    var id: String { "\(surah):\(ayah)" }
}

/// Base URL for the Warsh HD page images.
/// DEV-ONLY: KFGQPC proprietary pages served from the source app's R2 bucket — never ship this.
let hdPageBase = "https://pub-2c9250476682477b9396d119c306fa11.r2.dev/warshHDAzra9"
let hdPageCount = 604
private let pageAspect: CGFloat = 2520.0 / 3858.0 // width / height
private let singlePageFill: CGFloat = 0.94             // of the height, for a single page in a tall space

/// The page the reader was last on, so the app reopens there (page 1, al-Fātiḥa, the first time).
enum ReadingPosition {
    private static let key = "lastPage"
    static var page: Int {
        get { min(max(UserDefaults.standard.integer(forKey: key), 1), hdPageCount) }
        set { UserDefaults.standard.set(newValue, forKey: key) }
    }
}

// MARK: - Root: sūrah index into the book

struct ReaderView: View {
    private let sdk: MushafSdk
    @StateObject private var player: RecitationPlayer
    @State private var path: [Route] = ReaderView.launchPath()
    @State private var indexTab = ReaderView.launchTab()
    @State private var divisions: DivisionsData?
    @State private var current: Int?           // the eighth being read, marked in the ajzāʾ and aḥzāb
    @State private var openJuz: Set<Int> = []   // the cards open in the ajzāʾ and aḥzāb
    @State private var openHizb: Set<Int> = []
    /// Numbers are drawn as plain strings: the index redraws when the digits setting changes.
    @AppStorage(arabicDigitsKey) private var arabicDigits = false

    /// Open the book where the reader left off — at al-Fātiḥa the first time; back leads to the
    /// sūrah index. DEBUG: `-openPage N` / `-openBookmarks` / `-openSettings` / `-openAt P:S:A` / `-index TAB` open somewhere else (for testing).
    private static func launchPath() -> [Route] {
        #if DEBUG
        let args = ProcessInfo.processInfo.arguments
        if let i = args.firstIndex(of: "-openPage"), i + 1 < args.count, let p = Int(args[i + 1]) {
            return [.book(p)]
        }
        if args.contains("-openBookmarks") { return [.bookmarks] }
        if args.contains("-openSettings") { return [.settings] }
        if args.contains("-index") { return [] }
        // `-openAt P:S:A`: page P, as from the aḥzāb, with S:A lit up.
        if let i = args.firstIndex(of: "-openAt"), i + 1 < args.count {
            let n = args[i + 1].split(separator: ":").compactMap { Int32($0) }
            if n.count == 3 { return [.opening(Int(n[0]), AyahRef(surah: n[1], ayah: n[2], page: n[0]))] }
        }
        #endif
        return [.book(ReadingPosition.page)]
    }

    /// DEBUG: `-index ajza|ahzab` opens on the index, at that tab.
    private static func launchTab() -> IndexTab {
        #if DEBUG
        let args = ProcessInfo.processInfo.arguments
        if let i = args.firstIndex(of: "-index"), i + 1 < args.count, let tab = IndexTab(rawValue: args[i + 1]) {
            return tab
        }
        #endif
        return .surahs
    }

    init() {
        sdk = Self.core
        _player = StateObject(wrappedValue: RecitationPlayer(sdk: Self.core))
    }

    /// The shared core, made once for the app's whole life. ReaderView itself is made again whenever
    /// the app's scene redraws — on every change in the settings — and making the core reads all its
    /// bundled files: done there, each tap in the settings lagged while they were read again.
    private static let core: MushafSdk = {
        let reader = ResourceReader()
        return MushafSdk(
            driverFactory: DatabaseDriverFactory(),
            ayatText: reader.readText(name: "quran-warsh.txt"),
            surahsText: reader.readText(name: "quran-surahs.txt"),
            mutunText: reader.readText(name: "mutun.tsv"),
            glyphsText: reader.readText(name: "glyphs.tsv"),
            hafsMapText: reader.readText(name: "warsh-hafs.tsv"),
            muyassarText: reader.readText(name: "tafsir-muyassar.tsv"),
            divisionsText: reader.readText(name: "divisions.tsv")
        )
    }()

    /// Where the reader is in the ajzāʾ and aḥzāb — the āyah being recited ([playing]), or else the
    /// page last read — with its ḥizb and juzʾ opened of themselves.
    private func follow(_ playing: AyahRef?) {
        let now = currentEighth(sdk, playing: playing)
        if let now, now != current { openHizb.insert(now / 8 + 1); openJuz.insert(now / 16 + 1) }
        current = now
    }

    var body: some View {
        NavigationStack(path: $path) {
            // Drawn by hand rather than as a List, so the ajzāʾ and aḥzāb cards can open and close
            // with a spring (a List snaps a row to its new height) and the tabs cross-fade.
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 18) {
                    // Back in the index by mistake? The way back to the page — or to the recitation.
                    ContinueCard(sdk: sdk).padding(.horizontal, 16)
                    IndexGroup {
                        IndexLink(Route.book(ReadingPosition.page), "المصحف", "book")
                        IndexDivider()
                        IndexLink(.mutun, "متون التجويد والقراءات", "text.book.closed")
                        IndexDivider()
                        IndexLink(.search, "البحث في القرآن", "magnifyingglass")
                        IndexDivider()
                        IndexLink(.bookmarks, "العلامات", "bookmark")
                        IndexDivider()
                        IndexLink(.downloads, "التنزيلات: المصحف والتلاوات والتفاسير", "arrow.down.circle")
                        IndexDivider()
                        IndexLink(.settings, "الإعدادات", "gearshape")
                    }
                    // The three ways into the book: by sūrah, juzʾ or ḥizb.
                    Picker("الفهرس", selection: $indexTab.animation(.easeInOut(duration: 0.25))) {
                        ForEach(IndexTab.allCases) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .padding(.horizontal, 16)
                    Group {
                        switch indexTab {
                        case .surahs: surahSection
                        case .ajza:
                            if let divisions {
                                AjzaSections(data: divisions, current: current, expanded: $openJuz, open: { path.append($0) },
                                             listen: listen(player, open: { path.append($0) }))
                            }
                        case .ahzab:
                            if let divisions {
                                AhzabSections(data: divisions, current: current, expanded: $openHizb, open: { path.append($0) },
                                              listen: listen(player, open: { path.append($0) }))
                            }
                        }
                    }
                    .transition(.opacity)
                }
                .padding(.vertical, 12)
            }
            .background(Color.groupedBackground)
            .id(arabicDigits)
            .onChange(of: indexTab) { _, tab in
                if tab != .surahs, divisions == nil { divisions = DivisionsData.of(sdk) }
            }
            .onAppear {
                follow(player.playing?.ref)
                if indexTab != .surahs, divisions == nil { divisions = DivisionsData.of(sdk) }
            }
            // While reciting, "you are here" follows the āyah being recited.
            .onChange(of: player.playing?.ref) { _, ref in follow(ref) }
            .navigationTitle("ورش")
            .navigationDestination(for: Route.self) { route in
                switch route {
                case .book(let p, let sel): BookView(sdk: sdk, startPage: p, select: sel)
                case .opening(let p, let at): BookView(sdk: sdk, startPage: p, glow: at)
                case .ahzab(let h): AhzabView(sdk: sdk, hizb: h, open: { path.append($0) })
                case .bookmarks: BookmarksView(sdk: sdk)
                case .mutun: MutunListView(sdk: sdk)
                case .matn(let c): MatnView(sdk: sdk, category: c)
                case .downloads: DownloadsView(sdk: sdk)
                case .search: SearchView(sdk: sdk)
                case .settings: SettingsView(sdk: sdk)
                }
            }
        }
        .environmentObject(player)
        #if DEBUG
        .task {
            debugPlayIfRequested()
            await debugSnapshotIfRequested()
        }
        #endif
    }

    private var surahSection: some View {
        IndexGroup(title: "السور") {
            let surahs = sdk.surahs()
            ForEach(surahs, id: \.number) { surah in
                // Open the book at the page this sūrah begins on.
                NavigationLink(value: Route.book(Int(sdk.pageForSurah(surah: surah.number)))) {
                    IndexRow {
                        Text(numeral(Int(surah.number))).foregroundStyle(.secondary).monospacedDigit()
                            .frame(minWidth: 28, alignment: .leading)
                        Text(surah.nameArabic).font(.title3)
                    }
                }
                .buttonStyle(RowPress())
                if surah.number != surahs.last?.number { IndexDivider(inset: 58) }
            }
        }
    }

    #if DEBUG
    /// DEBUG: `-play S:A` starts reciting from that āyah at launch (to test playback without clicks).
    private func debugPlayIfRequested() {
        let args = ProcessInfo.processInfo.arguments
        guard let i = args.firstIndex(of: "-play"), i + 1 < args.count else { return }
        let parts = args[i + 1].split(separator: ":").compactMap { Int32($0) }
        guard parts.count == 2 else { return }
        player.play(from: AyahRef(surah: parts[0], ayah: parts[1]))
    }
    #endif

    #if DEBUG
    /// DEBUG: `-snapshot <path.png>` renders the book (honouring `-openPage` / `-flip` / `-select`)
    /// to a PNG after the pages have loaded — lets the reader be inspected without a visible screen.
    /// `-select 9:5` → that āyah, selected.
    private func debugSelection(_ args: [String]) -> AyahRef? {
        guard let i = args.firstIndex(of: "-select"), i + 1 < args.count else { return nil }
        let p = args[i + 1].split(separator: ":").compactMap { Int32($0) }
        return p.count == 2 ? AyahRef(surah: p[0], ayah: p[1]) : nil
    }

    private func debugSnapshotIfRequested() async {
        let args = ProcessInfo.processInfo.arguments
        guard let i = args.firstIndex(of: "-snapshot"), i + 1 < args.count else { return }
        let out = URL(fileURLWithPath: args[i + 1])
        var start = 1
        if let j = args.firstIndex(of: "-openPage"), j + 1 < args.count, let p = Int(args[j + 1]) { start = p }
        // `-snapshotSize 430x932` renders another window shape (here an iPhone's, a single page).
        var size = CGSize(width: 1400, height: 900)
        if let k = args.firstIndex(of: "-snapshotSize"), k + 1 < args.count {
            let wh = args[k + 1].split(separator: "x").compactMap { Double($0) }
            if wh.count == 2 { size = CGSize(width: wh[0], height: wh[1]) }
        }
        try? await Task.sleep(for: .seconds(8))
        // Rendering doesn't run the page's layout task: lay the page out first.
        let aspect = size.width / (size.height * singlePageFill)
        PageImages.shared.want(start)
        try? await Task.sleep(for: .seconds(2))
        PageImages.shared.layOut(start, aspect: aspect, boxes: sdk.glyphsForPage(page: Int32(start)))
        try? await Task.sleep(for: .seconds(2))
        let dark = args.contains("-dark")                  // `-dark`: render the night page
        if dark {
            let key = PageImages.shared.showing(start, aspect: aspect)
            if let day = PageImages.shared.laid(start, aspect: aspect)?.image ?? PageImages.shared.image(start) {
                PageImages.shared.darken(key, day)
            }
            try? await Task.sleep(for: .seconds(2))
        }
        // A custom size renders just the page, as it sits in a single-page layout of that window.
        if args.contains("-snapshotPlayer") {               // `-snapshotPlayer`: the recitation panel
            for r in player.reciters { ReciterPhotos.shared.want(r) }
            try? await Task.sleep(for: .seconds(4))
        }
        let content: AnyView = args.contains("-snapshotPlayer")
            ? AnyView(VStack(spacing: 0) {
                // The renderer can't draw scroll views, so the reciter row is drawn plainly below.
                RecitationSheet(sdk: sdk, onStartPage: {}).environmentObject(player)
                HStack(spacing: 6) {
                    ForEach(player.reciters, id: \.id) { r in
                        ReciterCard(reciter: r, selected: r.id == player.reciterId, palette: .of(dark ? .dark : .light)) {}
                    }
                }
                .environment(\.layoutDirection, .rightToLeft)
                .padding(12)
            }
            .frame(width: 480)
            .background(dark ? Color(white: 0.11) : Color.white))
            : args.contains("-snapshotSize")
            ? AnyView(MushafPage(sdk: sdk, page: start, size: CGSize(width: size.width, height: size.height * singlePageFill),
                                 selected: .constant(debugSelection(args))))
            : AnyView(BookView(sdk: sdk, startPage: start).debugBook(size: size).environmentObject(player))
        let renderer = ImageRenderer(content: content.environment(\.colorScheme, dark ? .dark : .light))
        renderer.scale = 1
        guard let cg = renderer.cgImage,
              let dest = CGImageDestinationCreateWithURL(out as CFURL, "public.png" as CFString, 1, nil)
        else { return }
        CGImageDestinationAddImage(dest, cg, nil)
        CGImageDestinationFinalize(dest)
    }
    #endif
}

/// The three ways into the book from the index.
enum IndexTab: String, CaseIterable, Identifiable {
    case surahs, ajza, ahzab
    var id: String { rawValue }
    var label: String {
        switch self {
        case .surahs: return "السور"
        case .ajza: return "الأجزاء"
        case .ahzab: return "الأحزاب"
        }
    }
}

enum Route: Hashable {
    case book(Int, AyahRef? = nil)   // page, and optionally an āyah to open selected
    case opening(Int, AyahRef)       // page, and the āyah a ḥizb or juzʾ begins in, lit up a moment
    case ahzab(Int)                  // the aḥzāb, open at this one
    case bookmarks
    case mutun
    case matn(Int32)
    case downloads
    case search
    case settings
}

// MARK: - Book: pages turn like an Arabic book

struct BookView: View {
    let sdk: MushafSdk
    @EnvironmentObject private var player: RecitationPlayer
    @Environment(\.colorScheme) private var scheme
    @AppStorage(ThemeMode.storageKey) private var appearance = ThemeMode.system
    @AppStorage(PanelSide.storageKey) private var panelSide = PanelSide.left
    // Read so the book redraws when they change in the settings.
    @AppStorage(PaperTone.storageKey) private var paperSetting = PaperTone.white.rawValue
    @AppStorage(NightStyle.storageKey) private var nightSetting = NightStyle.bold.rawValue
    #if os(iOS)
    @Environment(\.horizontalSizeClass) private var sizeClass
    #endif
    @State private var page: Int
    @State private var turnDir = 0            // 0 idle · 1 forward · -1 back
    @State private var progress: Double = 0   // 0…1 through the current turn
    @State private var tilt: Double = 0.12    // fold tilt: + top corner leads, − bottom corner leads
    @State private var animating = false
    @State private var selected: AyahRef?
    @State private var bookmarkVersion = 0    // bumped on toggle so the ribbon redraws
    @State private var showPlayer = false     // the recitation panel
    @State private var showSearch = false     // iPhone: search, opened from the bar's menu
    @State private var chrome = true          // iPhone/iPad: bars shown (hidden while reading)
    @State private var following = false      // the reader is on the page being recited
    @State private var containerSize = CGSize(width: 800, height: 600)
    private let glow: AyahRef?                // opened at a ḥizb or juzʾ: the āyah it begins in
    @State private var glowing: Bool
    @State private var place: Division?       // the eighth the page opens in, for the bar
    @State private var crossing: String?      // «بداية الحزب 15», shown a moment after a turn into it
    #if os(macOS)
    @State private var scrollMonitor: Any?
    @State private var scrollTotal: CGFloat = 0
    #endif

    init(sdk: MushafSdk, startPage: Int, select: AyahRef? = nil, glow: AyahRef? = nil) {
        self.sdk = sdk
        self.glow = glow
        _glowing = State(initialValue: glow != nil)
        _page = State(initialValue: min(max(1, startPage), hdPageCount))
        _selected = State(initialValue: select ?? BookView.launchSelection())
        #if DEBUG
        if let flip = BookView.launchFlip() {
            _turnDir = State(initialValue: flip.dir)
            _progress = State(initialValue: flip.progress)
        }
        #endif
    }

    /// DEBUG: `-select S:A` opens with that āyah selected (for testing the side panel without clicks).
    private static func launchSelection() -> AyahRef? {
        #if DEBUG
        let args = ProcessInfo.processInfo.arguments
        if let i = args.firstIndex(of: "-select"), i + 1 < args.count {
            let parts = args[i + 1].split(separator: ":").compactMap { Int32($0) }
            if parts.count == 2 { return AyahRef(surah: parts[0], ayah: parts[1]) }
        }
        #endif
        return nil
    }

    #if DEBUG
    /// DEBUG: `-flip D:P` freezes a turn mid-way (D = 1 forward / -1 back, P = 0…1) to inspect it.
    private static func launchFlip() -> (dir: Int, progress: Double)? {
        let args = ProcessInfo.processInfo.arguments
        guard let i = args.firstIndex(of: "-flip"), i + 1 < args.count else { return nil }
        let parts = args[i + 1].split(separator: ":")
        guard parts.count == 2, let d = Int(parts[0]), let p = Double(parts[1]) else { return nil }
        return (d, p)
    }
    #endif

    // MARK: Spread geometry

    /// Wide windows show a two-page spread, like an open book; narrow ones show one page.
    private func isSpread(_ size: CGSize) -> Bool { size.width >= size.height * 1.1 }
    private var spread: Bool { isSpread(containerSize) }
    private var step: Int { spread ? 2 : 1 }

    /// First page of the unit on screen. In a spread that is the odd (right-hand) page,
    /// paired with the following even page on the left, as in a printed muṣḥaf.
    private var current: Int { spread && page % 2 == 0 ? page - 1 : page }
    private var canGoNext: Bool { current + step <= hdPageCount }
    private var canGoPrev: Bool { current - step >= 1 }

    /// Size of one page in the current layout. A spread shows two pages at their printed shape; a
    /// single page in a space taller than a page takes the full width and nearly all the height
    /// (MushafPage opens up the gaps between its lines to fill it, never stretching the text).
    private func pageSize(_ size: CGSize) -> CGSize {
        if isSpread(size) {
            let w = min(size.width / 2, size.height * pageAspect)
            return CGSize(width: w, height: w / pageAspect)
        }
        let tall = CGSize(width: size.width, height: size.height * singlePageFill)
        if tall.width / tall.height < pageAspect { return tall }
        let w = min(size.width, size.height * pageAspect)
        return CGSize(width: w, height: w / pageAspect)
    }

    private var pageLabel: String {
        if spread, current + 1 <= hdPageCount {
            return "صفحة \(numeral(current))–\(numeral(current + 1)) / \(numeral(hdPageCount))"
        }
        return "صفحة \(numeral(current)) / \(numeral(hdPageCount))"
    }


    /// The toolbar ribbon marks the right-hand (odd) page of a spread, or the single page shown.
    private var pageMarked: Bool {
        _ = bookmarkVersion
        return sdk.isBookmarked(page: Int32(current), surah: 0, ayah: 0)
    }

    private func togglePageBookmark() {
        _ = sdk.toggleBookmark(page: Int32(current), surah: 0, ayah: 0)
        bookmarkVersion += 1
    }

    var body: some View {
        // The āyah panel sits beside the book, on the side chosen in settings — or, on a phone,
        // comes up as a sheet. Laid out left-to-right so "left" means left.
        // Explicit widths: the panel keeps its width and the book takes exactly what's left.
        GeometryReader { outer in
            let panel = showsSidePanel ? min(360, outer.size.width * 0.42) : 0
            HStack(spacing: 0) {
                if showsSidePanel, panelSide == .left { sidePanel.frame(width: panel); Divider() }
                bookCanvas.frame(width: max(0, outer.size.width - panel - (panel > 0 ? 1 : 0)))
                if showsSidePanel, panelSide == .right { Divider(); sidePanel.frame(width: panel) }
            }
        }
        .environment(\.layoutDirection, .leftToRight)
        .animation(.easeInOut(duration: 0.2), value: selected)
        .focusable()
        .focusEffectDisabled()
        .onKeyPress(.leftArrow) { turn(1); return .handled }    // next page lies to the left
        .onKeyPress(.rightArrow) { turn(-1); return .handled }
        .onAppear {
            PageImages.shared.prefetch(around: current)
            place = sdk.divisionOfPage(page: Int32(current))
        }
        .onChange(of: page) { old, _ in
            PageImages.shared.prefetch(around: current)
            ReadingPosition.page = current
            place = sdk.divisionOfPage(page: Int32(current))
            noteCrossing(from: spread && old % 2 == 0 ? old - 1 : old)
        }
        .task {
            guard glowing else { return }
            try? await Task.sleep(for: .seconds(2.2))
            withAnimation(.easeOut(duration: 0.9)) { glowing = false }
        }
        // When the panel narrows a spread to one page, keep the page the selected āyah is on (a
        // spread shows the right-hand page alone otherwise).
        .onChange(of: selected) { _, _ in keepSelectedPageInView() }
        .onChange(of: containerSize) { _, _ in keepSelectedPageInView() }
        .onChange(of: player.playing) { old, now in
            followRecitation(from: old, to: now)
            // …and while reciting, to the āyah being recited.
            if following, showsSidePanel, let now, now.ref.surah != selected?.surah || now.ref.ayah != selected?.ayah {
                selected = AyahRef(surah: now.ref.surah, ayah: now.ref.ayah, page: Int32(now.page))
            }
        }
        .overlay(alignment: .bottom) {
            VStack(spacing: 8) {
                recitationError
                #if os(iOS)
                if sizeClass == .compact {
                    MiniPlayer(sdk: sdk, compact: !chrome,
                               onSettings: { showPlayer = true },
                               onExpand: { withAnimation(.easeInOut(duration: 0.25)) { chrome = true } })
                }
                #endif
            }
            #if os(iOS)
            .padding(.bottom, sizeClass == .compact ? max(screenBottom, 12) : 0)
            #endif
        }
        #if os(macOS)
        .onAppear { installTrackpadSwipe() }
        .onDisappear { removeTrackpadSwipe() }
        #endif
        #if os(iOS)
        .sheet(item: Binding(get: { showsSidePanel ? nil : selected }, set: { selected = $0 })) { ref in
            AyahPanel(sdk: sdk, ref: ref, onClose: { selected = nil })
                .presentationDetents([.medium, .large]).presentationDragIndicator(.visible)
        }
        #endif
        .navigationTitle("مصحف ورش")
        #if os(iOS)
        .navigationBarTitleDisplayMode(.inline)   // a small title: the page gets the room
        // Full-screen reading: the bars hide shortly after opening and with a tap on the page,
        // and the book then takes the whole screen — in landscape, the spread its full height.
        // The bars float over the book, which always fills the screen: showing or hiding them
        // never resizes the page (it used to, and the page jumped on every tap).
        .toolbar(chrome ? .visible : .hidden, for: .navigationBar)
        .toolbarBackground(.hidden, for: .navigationBar)
        .statusBarHidden(!chrome)
        .persistentSystemOverlays(chrome ? .automatic : .hidden)
        .ignoresSafeArea(.container, edges: .all)
        .task {
            try? await Task.sleep(for: .seconds(2.5))
            withAnimation(.easeInOut(duration: 0.25)) { chrome = false }
        }
        .sheet(isPresented: $showPlayer) {
            playerPanel.presentationDetents([.medium, .large]).presentationDragIndicator(.visible)
        }
        #endif
        #if os(iOS)
        .navigationDestination(isPresented: $showSearch) { SearchView(sdk: sdk) }
        #endif
        .toolbar {
            #if os(iOS)
            if sizeClass == .compact { phoneToolbar } else { fullToolbar }
            #else
            fullToolbar
            #endif
        }
    }

    #if os(iOS)
    /// A phone's bar has room for little: the page and where it is, recitation's play, and a menu
    /// with the rest (iOS's own overflow menu can't hold the page arrows and the place, and left
    /// them unresponsive). The pages turn with a swipe.
    @ToolbarContentBuilder
    private var phoneToolbar: some ToolbarContent {
        ToolbarItem(placement: .principal) { pageAndPlace }
        ToolbarItemGroup(placement: .topBarTrailing) {
            // Starts reciting the page; once it plays, the player at the bottom has its controls.
            if player.playing == nil {
                Button { listenToPage() } label: { Image(systemName: "play.fill") }
                    .accessibilityLabel("استمع من أول الصفحة")
            }
            Menu {
                Button { showPlayer = true } label: {
                    Label("إعدادات التلاوة", systemImage: player.isRepeating ? "repeat" : "slider.horizontal.3")
                }
                Button { togglePageBookmark() } label: {
                    Label(pageMarked ? "إزالة علامة الصفحة" : "علامة على هذه الصفحة", systemImage: pageMarked ? "bookmark.fill" : "bookmark")
                }
                Button { showSearch = true } label: { Label("البحث في القرآن", systemImage: "magnifyingglass") }
                Button { appearance = isDark ? .light : .dark } label: {
                    Label(isDark ? "الوضع الفاتح" : "الوضع الداكن", systemImage: isDark ? "sun.max" : "moon")
                }
            } label: {
                Image(systemName: "ellipsis.circle")
            }
            .accessibilityLabel("المزيد")
        }
    }
    #endif

    /// The page, and where it is in the aḥzāb: tap for the aḥzāb, open at this one.
    private var pageAndPlace: some View {
        VStack(spacing: 0) {
            Text(pageLabel).font(.caption).monospacedDigit()
            if let place {
                NavigationLink(value: Route.ahzab(Int(place.hizb))) {
                    Text("\(DivisionNames.shared.juz(n: place.juz)) · \(divisionPlace(place) ?? "")")
                        .font(.caption2).foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
                .help("الأحزاب")
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
    }

    /// The full bar, where there's room (iPad, Mac): recitation, the page arrows either side of the
    /// page, bookmark, search, light/dark.
    @ToolbarContentBuilder
    private var fullToolbar: some ToolbarContent {
            ToolbarItemGroup { recitationControls }
            ToolbarItemGroup {
                // Next page lies to the left: keep ‹ on the left and › on the right.
                HStack {
                    Button { turn(1) } label: { Image(systemName: "chevron.left") }.disabled(!canGoNext)
                        .help("الصفحة التالية")
                    pageAndPlace
                    Button { turn(-1) } label: { Image(systemName: "chevron.right") }.disabled(!canGoPrev)
                        .help("الصفحة السابقة")
                }
                .environment(\.layoutDirection, .leftToRight)
                Button { togglePageBookmark() } label: {
                    Image(systemName: pageMarked ? "bookmark.fill" : "bookmark")
                }
                .help(pageMarked ? "إزالة علامة الصفحة" : "علامة على هذه الصفحة")
                NavigationLink(value: Route.search) { Image(systemName: "magnifyingglass") }
                    .help("البحث في القرآن")
                Button { appearance = isDark ? .light : .dark } label: {
                    Image(systemName: isDark ? "sun.max" : "moon")
                }
                .help(isDark ? "الوضع الفاتح" : "الوضع الداكن")
            }
    }

    /// Whether the book is dark now, from the setting itself: on the Mac a toolbar's colour scheme
    /// can lag behind the app's appearance, and a switch judged by it would only work once.
    private var isDark: Bool {
        switch appearance {
        case .dark: return true
        case .light: return false
        case .system:
            #if os(macOS)
            return NSApp.effectiveAppearance.bestMatch(from: [.darkAqua, .aqua]) == .darkAqua
            #else
            return scheme == .dark
            #endif
        }
    }

    /// A turn from [before] into a new quarter or ḥizb says so for a moment (opening the book, or
    /// jumping further, doesn't).
    private func noteCrossing(from before: Int) {
        guard before != current, abs(current - before) <= step else { return }
        let shown = spread ? current...current + 1 : current...current
        let begun = sdk.divisions().filter { shown.contains(Int($0.page)) && $0.startsQuarter }
        guard let d = current > before ? begun.first : begun.last else { return }
        let names = DivisionNames.shared
        let note = d.startsHizb && d.hizb % 2 == 1 ? "بداية \(names.juz(n: d.juz)) · \(names.hizb(n: d.hizb))"
            : d.startsHizb ? "بداية \(names.hizb(n: d.hizb))"
            : names.place(d: d)
        withAnimation(.spring(response: 0.55, dampingFraction: 0.72)) { crossing = note }
        Task {
            try? await Task.sleep(for: .seconds(2.6))
            if crossing == note { withAnimation(.spring(response: 0.45, dampingFraction: 0.9)) { crossing = nil } }
        }
    }

    /// How much of the screen's bottom the home indicator takes (the book is drawn under it).
    private var screenBottom: CGFloat {
        #if os(iOS)
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        return scene?.keyWindow?.safeAreaInsets.bottom ?? 0
        #else
        return 0
        #endif
    }

    /// Where the ḥizb note starts from and goes back to: inside the Dynamic Island's outline (it
    /// runs from about 11 to 48 points down), or the screen's top elsewhere.
    private var islandTop: CGFloat { screenTop > 50 ? 16 : 0 }

    /// How far down the screen's top is taken by the Dynamic Island, camera or status bar (the book
    /// is drawn under them).
    private var screenTop: CGFloat {
        #if os(iOS)
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        return scene?.keyWindow?.safeAreaInsets.top ?? 0
        #else
        return 0
        #endif
    }

    @ViewBuilder
    private var crossingNote: some View {
        if let crossing {
            // Under the bar while it shows; otherwise on the page's top edge — half in the margin
            // above where there is one, over the border's ornament, clear of the sūrah's frame and
            // the text — and always a little below the Dynamic Island or the camera.
            let top = chrome ? screenTop + 64
                             : max((containerSize.height - pageSize(containerSize).height) / 2 - 18, screenTop + 8)
            Text(crossing)
                .font(.headline)
                .foregroundStyle(Color.mushafGold)
                .padding(.horizontal, 16).padding(.vertical, 8)
                .background(Color.mushafGreen.opacity(0.94), in: Capsule())
                .shadow(color: .black.opacity(0.18), radius: 4, y: 2)
                // It comes out of the Dynamic Island (the top of the screen elsewhere) and goes back in.
                .transition(.modifier(active: FromIsland(shown: 0, rise: top - islandTop),
                                      identity: FromIsland(shown: 1, rise: top - islandTop)))
                .padding(.top, top)
                .allowsHitTesting(false)
        }
    }

    private func keepSelectedPageInView() {
        guard let sel = selected, sel.page > 0, !animating, turnDir == 0, !isSpread(containerSize) else { return }
        if Int(sel.page) != current { page = Int(sel.page) }
    }

    /// The selected āyah's panel, beside the book.
    @ViewBuilder
    private var sidePanel: some View {
        if let ref = selected {
            AyahPanel(sdk: sdk, ref: ref, onClose: { selected = nil })
                .background(.background)
                .clipped()
                .transition(.move(edge: panelSide == .left ? .leading : .trailing))
        }
    }

    /// A side panel where there's room (Mac, iPad); a sheet on a phone.
    private var showsSidePanel: Bool {
        guard selected != nil else { return false }
        #if os(iOS)
        return sizeClass != .compact
        #else
        return true
        #endif
    }

    /// The pages themselves, drawn and turned left-to-right whatever the app's direction.
    private var bookCanvas: some View {
        GeometryReader { geo in
            book(in: geo.size)
                .frame(width: geo.size.width, height: geo.size.height)
                // The book draws and turns its own pages: left-to-right coordinates, whatever the
                // app's direction, so drags and curls read the same everywhere.
                .environment(\.layoutDirection, .leftToRight)
                .contentShape(Rectangle())
                .gesture(
                    DragGesture(minimumDistance: 10)
                        .onChanged { v in follow(v.translation.width, grabY: v.startLocation.y) }
                        .onEnded { _ in release() }
                )
                .onAppear { containerSize = geo.size }
                .onChange(of: geo.size) { _, new in containerSize = new }
        }
        // Around the page: light grey by day, pure black at night (an OLED screen switches it off).
        .background(scheme == .dark ? Color.black : Color(white: 0.93))
        .overlay(alignment: .top) { crossingNote }
        .clipped()
    }

    // MARK: Recitation

    @ViewBuilder
    private var recitationControls: some View {
        if player.playing != nil {
            // Playback controls keep their left-to-right order in an Arabic app too (as Apple's own
            // do): ⏮ ⏸ ⏭, the next āyah on the right.
            HStack {
                Button { player.previous() } label: { Image(systemName: "backward.end.fill") }
                    .help("الآية السابقة")
                Button { player.togglePause() } label: {
                    Image(systemName: player.isPaused ? "play.fill" : "pause.fill")
                }
                Button { player.next() } label: { Image(systemName: "forward.end.fill") }
                    .help("الآية التالية")
                Button { player.stop() } label: { Image(systemName: "stop.fill") }
                    .help("إيقاف التلاوة")
            }
            .environment(\.layoutDirection, .leftToRight)
        } else {
            Button { listenToPage() } label: { Image(systemName: "play.fill") }
                .help("استمع من أول الصفحة")
        }
        Button { showPlayer = true } label: {
            Image(systemName: player.isRepeating ? "repeat.circle.fill" : "slider.horizontal.3")
        }
        .help("إعدادات التلاوة: القارئ والمدى والتكرار")
        #if os(macOS)
        .popover(isPresented: $showPlayer, arrowEdge: .bottom) { playerPanel.frame(width: 400) }
        #endif
    }

    private var playerPanel: some View {
        RecitationSheet(sdk: sdk, onStartPage: listenToPage).environmentObject(player)
    }

    @ViewBuilder
    private var recitationError: some View {
        if let message = player.error {
            Text(message)
                .font(.callout)
                .padding(.horizontal, 14).padding(.vertical, 8)
                .background(.regularMaterial, in: Capsule())
                .padding(.bottom, 16)
                .onTapGesture { player.clearError() }
        }
    }

    /// Recite from the first āyah of the page on screen (the right-hand page of a spread).
    private func listenToPage() {
        guard let first = sdk.ayahsByPage(page: Int32(current)).first else { return }
        player.play(from: AyahRef(surah: first.surah, ayah: first.number, page: first.page))
    }

    /// Keep the recited āyah in view: turn the page (with the curl) when the recitation moves on,
    /// or jump there if it is further away.
    /// Keep the recited āyah in view — turn the page when recitation moves on, or jump if further —
    /// but only while the reader is with it: the page it was reciting was on screen. Opening the
    /// book elsewhere while it plays leaves the reader there.
    private func followRecitation(from old: RecitationPlayer.Playing?, to now: RecitationPlayer.Playing?) {
        guard let p = now?.page else { following = false; return }
        if let before = old?.page, before != p {
            following = onScreen(before) || onScreen(p)
        } else if old == nil {
            following = onScreen(p)
        }
        guard following, !onScreen(p), !animating, turnDir == 0 else { return }
        let nextUnit = spread ? (p == current + 2 || p == current + 3) : p == current + 1
        if nextUnit { turn(1) } else { page = p }
    }

    private func onScreen(_ p: Int) -> Bool { spread ? (p == current || p == current + 1) : p == current }

    // MARK: Rendering

    @ViewBuilder
    private func pageView(_ n: Int, _ size: CGSize) -> some View {
        if BookView.testPattern {
            TestCard(n: n, size: size)
        } else if n >= 1 && n <= hdPageCount {
            MushafPage(sdk: sdk, page: n, size: size, selected: $selected, playing: player.playing?.ref,
                       glow: glowing ? glow : nil,
                       onTap: { withAnimation(.easeInOut(duration: 0.25)) { chrome.toggle() } })
        } else {
            (scheme == .dark ? Night.paper : PaperTone.current.paper(0.97)).frame(width: size.width, height: size.height) // blank paper
        }
    }

    @ViewBuilder
    private func book(in size: CGSize) -> some View {
        let ps = pageSize(size)
        if isSpread(size) {
            // Screen slots: left = even page, right = odd page. During a turn the slot the
            // leaf lifts off already shows what lies underneath.
            let left = turnDir == 1 ? current + 3 : current + 1
            let right = turnDir == -1 ? current - 2 : current
            ZStack {
                HStack(spacing: 0) {
                    pageView(left, ps)
                    pageView(right, ps)
                }
                .overlay(spineShade(height: ps.height))
                if turnDir == 1 {
                    // Forward: the left page curls up and over the spine onto the right.
                    CurlingLeaf(progress: progress, tilt: tilt, pageSize: ps,
                                front: pageView(current + 1, ps), back: pageView(current + 2, ps))
                } else if turnDir == -1 {
                    // Back: the right page curls over the spine onto the left — the forward
                    // curl seen in a mirror, with the pages pre-mirrored so they read correctly.
                    CurlingLeaf(progress: progress, tilt: tilt, pageSize: ps,
                                front: pageView(current, ps).scaleEffect(x: -1, y: 1),
                                back: pageView(current - 1, ps).scaleEffect(x: -1, y: 1))
                        .scaleEffect(x: -1, y: 1)
                }
            }
            .environment(\.layoutDirection, .leftToRight) // even page stays on the left
            .frame(width: size.width, height: size.height)
        } else {
            // Single page, bound on its right edge like an Arabic book.
            ZStack {
                pageView(turnDir == 1 ? current + 1 : current, ps)
                if turnDir == 1 {
                    // The page's left edge lifts and curls away over its right-hand binding.
                    CurlingLeaf(progress: progress, tilt: tilt, pageSize: ps,
                                front: pageView(current, ps), back: paper(ps))
                        .offset(x: ps.width / 2)
                } else if turnDir == -1 {
                    // The previous page curls back down onto this one.
                    CurlingLeaf(progress: 1 - progress, tilt: tilt, pageSize: ps,
                                front: pageView(current - 1, ps), back: paper(ps))
                        .offset(x: ps.width / 2)
                }
            }
            .frame(width: size.width, height: size.height)
        }
    }

    /// DEBUG: `-testPattern` draws numbered cards instead of page images, to check the turn's geometry.
    static let testPattern: Bool = {
        #if DEBUG
        return ProcessInfo.processInfo.arguments.contains("-testPattern")
        #else
        return false
        #endif
    }()

    #if DEBUG
    /// DEBUG: the bare page drawing, without focus, toolbar or inspector, so it renders offscreen.
    func debugBook(size: CGSize) -> some View {
        book(in: size).frame(width: size.width, height: size.height)
    }
    #endif

    private func paper(_ size: CGSize) -> some View {
        (scheme == .dark ? Night.paper : PaperTone.current.paper(0.96)).frame(width: size.width, height: size.height)
    }

    /// Soft shadow in the gutter where the two pages meet.
    private func spineShade(height: CGFloat) -> some View {
        LinearGradient(stops: [.init(color: .clear, location: 0),
                               .init(color: .black.opacity(0.14), location: 0.5),
                               .init(color: .clear, location: 1)],
                       startPoint: .leading, endPoint: .trailing)
            .frame(width: 40, height: height)
            .allowsHitTesting(false)
    }

    // MARK: Turning

    /// Horizontal finger travel for a full turn.
    private var travel: CGFloat { pageSize(containerSize).width * (spread ? 1.6 : 1.0) }

    /// Track the finger. Arabic book: moving right turns forward, moving left turns back.
    private func follow(_ dx: CGFloat, grabY: CGFloat? = nil) {
        guard !animating else { return }
        let dir = dx > 0 ? 1 : (dx < 0 ? -1 : 0)
        guard dir != 0, dir == 1 ? canGoNext : canGoPrev else {
            turnDir = 0; progress = 0
            return
        }
        if turnDir != dir {
            turnDir = dir
            if !showsSidePanel { selected = nil }   // a side panel stays, and follows the page
            // Grab near the top and the top corner leads; near the bottom, the bottom corner does.
            if let y = grabY, containerSize.height > 0 {
                tilt = Double(0.5 - min(max(y / containerSize.height, 0), 1)) * 0.3
            } else {
                tilt = 0.12
            }
        }
        progress = min(1, Double(abs(dx) / travel))
    }

    /// Let go: finish the turn if it is past a third of the way, otherwise let the page fall back.
    private func release() {
        guard !animating, turnDir != 0 else { return }
        finish(to: progress > 0.33 ? 1 : 0)
    }

    private func turn(_ delta: Int) {
        guard !animating, delta > 0 ? canGoNext : canGoPrev else { return }
        if !showsSidePanel { selected = nil }
        tilt = 0.12
        turnDir = delta
        progress = 0
        // Start on the next runloop so the new leaf exists before it animates.
        DispatchQueue.main.async { finish(to: 1) }
    }

    private func finish(to target: Double) {
        animating = true
        withAnimation(.spring(response: 0.55, dampingFraction: 0.86)) {
            progress = target
        } completion: {
            if target == 1 {
                page = current + turnDir * step
                // Reading with the side panel open: it moves on to the new page's first āyah.
                if showsSidePanel, let first = sdk.ayahsByPage(page: Int32(current)).first {
                    selected = AyahRef(surah: first.surah, ayah: first.number, page: Int32(current))
                }
            }
            turnDir = 0
            progress = 0
            animating = false
        }
    }

    #if os(macOS)
    /// A two-finger trackpad swipe arrives as scroll-wheel events, not a drag. Feed its horizontal
    /// movement into the same turn, and finish it when the fingers lift.
    private func installTrackpadSwipe() {
        guard scrollMonitor == nil else { return }
        scrollMonitor = NSEvent.addLocalMonitorForEvents(matching: .scrollWheel) { event in
            guard event.momentumPhase.isEmpty, !animating else { return event } // ignore inertia
            if event.phase.contains(.began) { scrollTotal = 0 }
            if event.phase.contains(.began) || event.phase.contains(.changed) {
                guard abs(event.scrollingDeltaX) >= abs(event.scrollingDeltaY) || scrollTotal != 0 else { return event }
                scrollTotal += event.scrollingDeltaX
                follow(scrollTotal)
                return nil
            }
            if event.phase.contains(.ended) || event.phase.contains(.cancelled), scrollTotal != 0 {
                release()
                scrollTotal = 0
                return nil
            }
            return event
        }
    }

    private func removeTrackpadSwipe() {
        if let m = scrollMonitor { NSEvent.removeMonitor(m) }
        scrollMonitor = nil
    }
    #endif
}

/// DEBUG stand-in for a page: its number on a colour of its own, with each edge labelled.
struct TestCard: View {
    let n: Int
    let size: CGSize
    var body: some View {
        ZStack {
            Color(hue: Double((n * 37) % 100) / 100, saturation: 0.45, brightness: 0.95)
            Text("\(n)").font(.system(size: size.height * 0.3, weight: .bold))
            VStack {
                HStack { Text("L").font(.largeTitle.bold()); Spacer(); Text("R").font(.largeTitle.bold()) }
                Spacer()
            }
            .padding(12)
        }
        .environment(\.layoutDirection, .leftToRight)
        .frame(width: size.width, height: size.height)
        .border(Color.black, width: 2)
    }
}

/// A page curling over its binding like paper, drawn by the `pageCurl` Metal shader.
/// The view is two pages wide — front on the left, back on the right — so the curled-over part
/// can land on the neighbouring page. Animatable, so the shader gets a fresh `progress` each frame.
struct CurlingLeaf<Front: View, Back: View>: View, Animatable {
    var progress: Double
    let tilt: Double
    let pageSize: CGSize
    let front: Front
    let back: Back

    var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }

    var body: some View {
        HStack(spacing: 0) {
            front
            back
        }
        .environment(\.layoutDirection, .leftToRight)
        .frame(width: pageSize.width * 2, height: pageSize.height)
        .layerEffect(
            ShaderLibrary.pageCurl(.float(progress), .float(pageSize.width),
                                   .float(pageSize.height), .float(tilt)),
            maxSampleOffset: CGSize(width: pageSize.width * 2, height: 0)
        )
        .allowsHitTesting(false)
    }
}

// MARK: - Page images

/// Downloads, downsamples and keeps nearby page images in memory so a turn never shows a
/// spinner under the lifting page. Bounded to a few pages either side of where you're reading.
@MainActor
final class PageImages: ObservableObject {
    static let shared = PageImages()

    private init() {
        // Pages an earlier build downloaded aren't needed once they come with the app.
        if Storage.pagesShipped {
            Task.detached { try? FileManager.default.removeItem(at: Storage.root.appendingPathComponent("pages")) }
        }
    }

    @Published private var images: [Int: CGImage] = [:]
    @Published private var laidPages: [String: LaidImage] = [:]   // "page@aspect" → laid out
    @Published private var nights: [String: CGImage] = [:]        // night copies, same keys as below
    @Published private var unlaid: Set<String> = []                // tried, and kept their printed shape
    private var inFlight: Set<Int> = []
    private var laying: Set<String> = []
    private var downloads: [Int: Task<Void, Never>] = [:]
    private var focus = 1
    /// The way the reader is going (1 on, -1 back): the pages that way are made ready further.
    private var heading = 1
    private let keep = 16
    /// How many pages (on, then back) are kept downloaded around the reader: files, not memory.
    private let fetchOn = 12
    private let fetchBack = 4
    private let maxPixel = 2200 // plenty for a page on screen; ~11 MB decoded instead of ~39 MB

    func image(_ page: Int) -> CGImage? { images[page] }

    func laid(_ page: Int, aspect: CGFloat) -> LaidImage? { laidPages[Self.key(page, aspect)] }

    /// Lay [page] out to a box [aspect] (width / height) wide, in the background, once its image is
    /// here — only when that box is taller than a printed page.
    func layOut(_ page: Int, aspect: CGFloat, boxes: [GlyphBox]) {
        let key = Self.key(page, aspect)
        guard aspect.isFinite, aspect > 0, aspect < pageAspect - 0.005, laidPages[key] == nil, !laying.contains(key),
              let image = images[page] else { return }
        laying.insert(key)
        Task {
            let laid = await Task.detached(priority: .userInitiated) {
                LaidImage.make(image, boxes: boxes, aspect: aspect)
            }.value
            laying.remove(key)
            if let laid { laidPages[key] = laid } else { unlaid.insert(key) }
        }
    }

    /// Whether [page] is still to be laid out to this box (shown as printed until then would jump).
    func awaitsLayout(_ page: Int, aspect: CGFloat) -> Bool {
        let key = Self.key(page, aspect)
        return aspect.isFinite && aspect > 0 && aspect < pageAspect - 0.005 && laidPages[key] == nil && !unlaid.contains(key)
    }

    /// A box with no size yet (the first layout pass on iPhone/iPad) has no shape: keyed as 0.
    private static func key(_ page: Int, _ aspect: CGFloat) -> String {
        "\(page)@\(aspect.isFinite ? Int(aspect * 10_000) : 0)"
    }

    /// The key of what a page view shows: its laid-out version for this box, or the printed page.
    func showing(_ page: Int, aspect: CGFloat) -> String {
        laid(page, aspect: aspect) != nil ? Self.key(page, aspect) : "\(page)"
    }

    /// The night copy of what a page view shows ([showing]), once made.
    /// A page's night copy is kept per night style: changing it makes new ones.
    private static func nightKey(_ key: String) -> String { key + "#" + NightStyle.current.rawValue }

    func night(_ key: String) -> CGImage? { nights[Self.nightKey(key)] }

    /// Make the night copy of [image] (shown under [key]) in the background: the chosen night tone,
    /// with the ink's strokes weighted so they don't thin out on dark paper.
    func darken(_ key: String, _ image: CGImage) {
        let key = Self.nightKey(key)
        guard nights[key] == nil, !laying.contains("night " + key) else { return }
        laying.insert("night " + key)
        let tone = Night.tone
        Task {
            let night = await Task.detached(priority: .userInitiated) { () -> CGImage? in
                guard let pixels = PageBuffers.pixels(of: image) else { return nil }
                let dark = PagePixels.shared.darken(data: pixels, tone: tone)
                return PageBuffers.image(from: dark, width: image.width, height: image.height)
            }.value
            laying.remove("night " + key)
            if let night { nights[key] = night }
        }
    }

    /// Warm the pages a turn in either direction will reveal.
    func prefetch(around page: Int) {
        // A turn or two back means reading back; anything else (on, or a jump) means reading on.
        if page != focus { heading = page < focus && focus - page <= 2 ? -1 : 1 }
        focus = page
        for d in 0...5 { want(page + heading * d) }
        for d in 1...2 { want(page - heading * d) }
        trim()
        // Keep the pages around the reader on the device, so a turn never waits on the network.
        guard !Storage.pagesShipped else { return }
        let around = (1...fetchOn).map { page + heading * $0 } + (1...fetchBack).map { page - heading * $0 }
        for p in around where p >= 1 && p <= hdPageCount && images[p] == nil {
            Task { _ = await onDevice(p) }
        }
    }

    func want(_ page: Int) {
        guard page >= 1, page <= hdPageCount, images[page] == nil, !inFlight.contains(page) else { return }
        inFlight.insert(page)
        let maxPixel = maxPixel
        Task {
            let file = if let shipped = Storage.shippedPage(page) { shipped } else { await onDevice(page) }
            let cg = await Self.decode(file, maxPixel: maxPixel)
            inFlight.remove(page)
            if let cg {
                images[page] = cg
                trim()
            }
        }
    }

    private func trim() {
        guard images.count > keep else { return }
        let far = images.keys.sorted { abs($0 - focus) > abs($1 - focus) }
        for p in far.prefix(images.count - keep) {
            images[p] = nil
            for key in laidPages.keys where key.hasPrefix("\(p)@") { laidPages[key] = nil }
            for key in nights.keys where key == "\(p)" || key.hasPrefix("\(p)@") { nights[key] = nil }
        }
    }

    /// The page's file on the device: fetched and kept there (Storage) the first time, once however
    /// many ask for it at once.
    private func onDevice(_ page: Int) async -> URL {
        let file = Storage.page(page)
        if Storage.exists(file) { return file }
        if let running = downloads[page] {
            await running.value
            return file
        }
        let download = Task {
            if let url = URL(string: "\(hdPageBase)/\(page).jpg") { try? await Storage.fetch(url, to: file) }
        }
        downloads[page] = download
        await download.value
        downloads[page] = nil
        return file
    }

    /// A page image from its file, at most [maxPixel] on its longer side.
    nonisolated private static func decode(_ file: URL, maxPixel: Int) async -> CGImage? {
        guard let source = CGImageSourceCreateWithURL(file as CFURL, nil) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixel,
            kCGImageSourceCreateThumbnailWithTransform: true,
        ]
        return CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
    }
}

/// Side panel for the tapped āyah: its text and place in the muṣḥaf.
struct AyahPanel: View {
    let sdk: MushafSdk
    @EnvironmentObject private var player: RecitationPlayer
    let ref: AyahRef
    var onClose: (() -> Void)? = nil
    @State private var marked = false

    var body: some View {
        let surahName = sdk.surahs().first { $0.number == ref.surah }?.nameArabic ?? ""
        let text = sdk.ayahs(surah: ref.surah).first { $0.number == ref.ayah }?.text ?? ""
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Text("سورة \(surahName)").font(.title2.bold())
                    Spacer()
                    if let onClose {
                        Button(action: onClose) { Image(systemName: "xmark.circle.fill").font(.title2) }
                            .buttonStyle(.plain).foregroundStyle(.secondary)
                            .help("إغلاق")
                    }
                }
                Text("الآية \(numeral(Int(ref.ayah)))").foregroundStyle(.secondary)
                Divider()
                Text(text)
                    .font(WarshFont.postScriptName.map { .custom($0, size: 26) } ?? .system(size: 24))
                    .lineSpacing(10)
                    .textSelection(.enabled)
                Button {
                    player.play(from: AyahRef(surah: ref.surah, ayah: ref.ayah, page: page))
                } label: {
                    Label("استمع من هنا", systemImage: "play.fill")
                }
                .buttonStyle(.borderedProminent)
                HStack(spacing: 12) {
                    Button { marked = sdk.toggleBookmark(page: page, surah: ref.surah, ayah: ref.ayah) } label: {
                        Label(marked ? "إزالة العلامة" : "حفظ علامة",
                              systemImage: marked ? "bookmark.fill" : "bookmark")
                    }
                    Button { copy(text) } label: { Label("نسخ الآية", systemImage: "doc.on.doc") }
                }
                Divider()
                TafsirSection(sdk: sdk, ref: ref)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding()
        }
        .environment(\.layoutDirection, .rightToLeft)
        .onAppear { refreshMark() }
        .onChange(of: ref) { _, _ in refreshMark() }
    }

    /// The page this āyah sits on: where it was tapped, or looked up when opened another way.
    private var page: Int32 {
        if ref.page != 0 { return ref.page }
        return sdk.ayahs(surah: ref.surah).first { $0.number == ref.ayah }?.page ?? 0
    }

    private func refreshMark() {
        marked = sdk.isBookmarked(page: page, surah: ref.surah, ayah: ref.ayah)
    }

    private func copy(_ s: String) {
        #if os(macOS)
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(s, forType: .string)
        #else
        UIPasteboard.general.string = s
        #endif
    }
}

/// One mushaf page: HD image fitted to the viewport + tap-to-select āyah overlay.
struct MushafPage: View {
    let sdk: MushafSdk
    let page: Int
    let size: CGSize
    @Binding var selected: AyahRef?
    var playing: AyahRef? = nil
    /// Where the book was opened (a ḥizb, a juzʾ), lit up for a moment.
    var glow: AyahRef? = nil
    /// iPhone/iPad: a tap shows or hides the reading controls (a long press selects an āyah).
    var onTap: (() -> Void)? = nil
    @ObservedObject private var images = PageImages.shared
    @Environment(\.colorScheme) private var scheme
    /// Long enough on this page to show what's there rather than wait for better.
    @State private var waited = false
    // Read so the page redraws when they change in the settings.
    @AppStorage(PaperTone.storageKey) private var paperSetting = PaperTone.white.rawValue
    @AppStorage(NightStyle.storageKey) private var nightSetting = NightStyle.bold.rawValue

    private var boxes: [GlyphBox] { sdk.glyphsForPage(page: Int32(page)) }
    private var night: Bool { scheme == .dark }

    /// The page laid out to this box's shape, when the box is taller than a printed page.
    private var laid: LaidImage? { images.laid(page, aspect: size.width / size.height) }

    /// Where the page image sits inside `size`, and its scale in points per glyph unit: a laid-out
    /// page fills the width and is centred down; a printed one is fitted and centred.
    private var fit: (w: CGFloat, h: CGFloat, ox: CGFloat, oy: CGFloat, s: CGFloat) {
        if let laid {
            let s = size.width / CGFloat(GlyphBox.companion.REF_WIDTH)
            let h = laid.unitsHigh * s
            return (size.width, h, 0, (size.height - h) / 2, s)
        }
        let containerAspect = size.width / size.height
        let w: CGFloat, h: CGFloat
        if containerAspect < pageAspect { // width-constrained
            w = size.width; h = w / pageAspect
        } else {                          // height-constrained
            h = size.height; w = h * pageAspect
        }
        return (w, h, (size.width - w) / 2, (size.height - h) / 2, w / CGFloat(GlyphBox.companion.REF_WIDTH))
    }

    /// An āyah's glyph box on screen — moved down with its line on a laid-out page, never stretched.
    private func rect(_ b: GlyphBox) -> CGRect {
        let f = fit
        let moved = CGFloat(laid?.shifts.at(centreY: Float(b.minY + b.maxY) / 2) ?? 0)
        return CGRect(
            x: f.ox + (CGFloat(b.minX) - CGFloat(GlyphBox.companion.REF_MIN_X)) * f.s,
            y: f.oy + (CGFloat(b.minY) + moved) * f.s,
            width: CGFloat(b.maxX - b.minX) * f.s,
            height: CGFloat(b.maxY - b.minY) * f.s
        )
    }

    var body: some View {
        let f = fit
        let pageBoxes = boxes
        let showing = images.showing(page, aspect: size.width / size.height)
        let day = laid?.image ?? images.image(page)
        let nightCopy = night ? images.night(showing) : nil
        // Until it's laid out, a page shows plain paper rather than its printed shape (whose lines
        // would then jump apart) — unless that takes a while.
        let ready = day != nil && (waited || !images.awaitsLayout(page, aspect: size.width / size.height))
        let paperTone = PaperTone(rawValue: paperSetting) ?? .white
        ZStack(alignment: .topLeading) {
            night ? Night.paper : paperTone.paper(0.98)
            if ready, let cg = nightCopy ?? day {
                Image(decorative: cg, scale: 1)
                    .resizable()
                    .interpolation(.high)
                    // Until its night copy is made, a night page is the day page inverted with its
                    // hues turned back round — close, just without the heavier strokes.
                    .colorInvert(night && nightCopy == nil)
                    // By day on sepia paper: the page multiplied by the paper's colour.
                    .colorMultiply(night ? .white : paperTone.multiply)
                    .frame(width: f.w, height: f.h)
                    .offset(x: f.ox, y: f.oy)
                    .task(id: night ? showing + nightSetting : "") {
                        if night, nightCopy == nil, let day { images.darken(showing, day) }
                    }
                    .transition(.opacity)
            } else if waited, day == nil {
                // Only a long wait (a page still downloading on a slow connection) says so.
                ProgressView()
                    .frame(width: f.w, height: f.h)
                    .offset(x: f.ox, y: f.oy)
            }
            if let at = glow {
                ForEach(Array(pageBoxes.enumerated()), id: \.offset) { _, b in
                    if b.surah == at.surah, b.ayah == at.ayah {
                        let r = rect(b)
                        Rectangle().fill(Color.mushafGold.opacity(0.4))
                            .frame(width: r.width, height: r.height)
                            .offset(x: r.minX, y: r.minY)
                            .transition(.opacity)
                    }
                }
            }
            if let now = playing {
                ForEach(Array(pageBoxes.enumerated()), id: \.offset) { _, b in
                    if b.surah == now.surah, b.ayah == now.ayah {
                        let r = rect(b)
                        Rectangle().fill(Color.green.opacity(0.22))
                            .frame(width: r.width, height: r.height)
                            .offset(x: r.minX, y: r.minY)
                    }
                }
            }
            if let sel = selected {
                ForEach(Array(pageBoxes.enumerated()), id: \.offset) { _, b in
                    if b.surah == sel.surah, b.ayah == sel.ayah {
                        let r = rect(b)
                        Rectangle().fill(Color.yellow.opacity(0.28))
                            .frame(width: r.width, height: r.height)
                            .offset(x: r.minX, y: r.minY)
                    }
                }
            }
        }
        .frame(width: size.width, height: size.height)
        #if os(iOS)
        // A long press selects the āyah under the finger as soon as the press is long enough, and
        // sliding on picks the āyah it reaches. UIKit's long press says where the finger is, held
        // still or not (SwiftUI's doesn't: a still finger selected nothing on a real iPhone).
        .background(LongPressProbe(minimumDuration: 0.35) { point in select(at: point, in: pageBoxes) })
        #endif
        .animation(.easeOut(duration: 0.18), value: ready)
        .task(id: page) {
            waited = false
            images.want(page)
            try? await Task.sleep(for: .milliseconds(600))
            waited = true
        }
        .environment(\.layoutDirection, .leftToRight) // keep tap/overlay coords stable
        .task(id: LayoutKey(page: page, aspect: size.width / size.height, ready: images.image(page) != nil)) {
            images.layOut(page, aspect: size.width / size.height, boxes: pageBoxes)
        }
        #if os(iOS)
        // As on Android: a tap shows or hides the controls; a long press (above) selects an āyah.
        .onTapGesture { onTap?() }
        .sensoryFeedback(.impact, trigger: selected)
        #else
        .highPriorityGesture(
            SpatialTapGesture().onEnded { ev in select(at: ev.location, in: pageBoxes) }
        )
        #endif
    }

    private func select(at point: CGPoint, in boxes: [GlyphBox]) {
        selected = boxes.first { rect($0).contains(point) }
            .map { AyahRef(surah: $0.surah, ayah: $0.ayah, page: Int32(page)) }
    }
}

extension View {
    /// Inverted with hues turned back round (the night look without stroke weighting), if [on].
    @ViewBuilder func colorInvert(_ on: Bool) -> some View {
        if on { self.colorInvert().hueRotation(.degrees(180)) } else { self }
    }
}

/// At the top of the index: while a recitation plays, what's being recited — pause, and back to
/// its page; otherwise the page last read, to carry on from.
struct ContinueCard: View {
    let sdk: MushafSdk
    @EnvironmentObject private var player: RecitationPlayer
    @State private var lastPage = ReadingPosition.page   // re-read on coming back to the index

    var body: some View {
        let now = player.playing
        let page = now?.page ?? lastPage
        HStack(spacing: 12) {
            NavigationLink(value: Route.book(page)) {
                HStack(spacing: 12) {
                    if let now, let reciter = player.reciter {
                        ReciterAvatar(reciter: reciter, size: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            let surah = sdk.surahs().first { $0.number == now.ref.surah }?.nameArabic ?? ""
                            Text("سورة \(surah) · الآية \(numeral(Int(now.ref.ayah)))").font(.headline).foregroundStyle(.white)
                                .contentTransition(.numericText())
                            Text(["العودة إلى المصحف · صفحة \(numeral(now.page))",
                                  divisionPlace(sdk.divisionAt(surah: now.ref.surah, ayah: now.ref.ayah))]
                                    .compactMap { $0 }.joined(separator: " · "))
                                .font(.caption).foregroundStyle(Color.mushafGold).lineLimit(1)
                        }
                    } else {
                        Image(systemName: "book.fill").foregroundStyle(Color.mushafGold)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("متابعة القراءة").font(.headline).foregroundStyle(.white)
                            Text(["صفحة \(numeral(page))", divisionPlace(sdk.divisionOfPage(page: Int32(page)))]
                                    .compactMap { $0 }.joined(separator: " · "))
                                .font(.caption).foregroundStyle(Color.mushafGold)
                        }
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(PressScale(scale: 0.98))
            if now != nil {
                Button { player.togglePause() } label: {
                    Image(systemName: player.isPaused ? "play.fill" : "pause.fill").font(.title3).foregroundStyle(Color.mushafGold)
                        .contentTransition(.symbolEffect(.replace))
                        .frame(width: 32, height: 32)
                }
                .buttonStyle(PressScale())
                .help(player.isPaused ? "استمرار" : "إيقاف مؤقت")
                Button { player.stop() } label: {
                    Image(systemName: "xmark").font(.system(size: 14, weight: .bold)).foregroundStyle(.white)
                        .frame(width: 32, height: 32)
                        .background(Color.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 9))
                }
                .buttonStyle(PressScale())
                .help("إيقاف التلاوة")
            }
        }
        .padding(.horizontal, 16).padding(.vertical, 12)
        .background(Color.mushafGreen, in: RoundedRectangle(cornerRadius: 14))
        // Starting or stopping a recitation turns the card over to the other face.
        .animation(.spring(response: 0.4, dampingFraction: 0.85), value: now == nil)
        .onAppear { lastPage = ReadingPosition.page }
    }
}

/// What a page's layout depends on: redone when the page, its box's shape, or its image changes.
private struct LayoutKey: Equatable {
    let page: Int
    let aspect: CGFloat
    let ready: Bool
}

// MARK: - Bookmarks

/// Saved āyāt and pages, newest first. Tap to open the book there; swipe or right-click to remove.
struct BookmarksView: View {
    let sdk: MushafSdk
    @State private var items: [Bookmark] = []
    @State private var surahNames: [Int32: String] = [:]

    var body: some View {
        List {
            if items.isEmpty {
                Text("لا توجد علامات بعد. اضغط على آية ثم «حفظ علامة»، أو على الشريط في أعلى المصحف لحفظ الصفحة.")
                    .foregroundStyle(.secondary)
            }
            ForEach(items, id: \.id) { b in
                NavigationLink(value: Route.book(Int(b.page), b.isPage ? nil
                                                 : AyahRef(surah: b.surah, ayah: b.ayah, page: b.page))) {
                    row(b)
                }
                .swipeActions { deleteButton(b) }
                .contextMenu { deleteButton(b) }
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        .navigationTitle("العلامات")
        .onAppear { reload() }
    }

    @ViewBuilder
    private func row(_ b: Bookmark) -> some View {
        HStack(spacing: 10) {
            Image(systemName: b.isPage ? "bookmark.fill" : "text.quote").foregroundStyle(.secondary)
            VStack(alignment: .leading, spacing: 2) {
                if b.isPage {
                    Text("صفحة \(numeral(Int(b.page)))")
                    if let place = divisionPlace(sdk.divisionOfPage(page: b.page)) {
                        Text(place).font(.caption).foregroundStyle(.secondary)
                    }
                } else {
                    Text("سورة \(surahNames[b.surah] ?? "") · الآية \(numeral(Int(b.ayah)))")
                    Text(["صفحة \(numeral(Int(b.page)))", divisionPlace(sdk.divisionAt(surah: b.surah, ayah: b.ayah))]
                            .compactMap { $0 }.joined(separator: " · "))
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }

    private func deleteButton(_ b: Bookmark) -> some View {
        Button(role: .destructive) {
            sdk.removeBookmark(page: b.page, surah: b.surah, ayah: b.ayah)
            reload()
        } label: {
            Label("حذف", systemImage: "trash")
        }
    }

    private func reload() {
        items = sdk.bookmarks()
        if surahNames.isEmpty {
            surahNames = Dictionary(uniqueKeysWithValues: sdk.surahs().map { ($0.number, $0.nameArabic) })
        }
    }
}

// MARK: - Tajwīd / qirāʾāt mutūn

struct MutunListView: View {
    let sdk: MushafSdk
    var body: some View {
        List(sdk.mutun(), id: \.category) { matn in
            NavigationLink(value: Route.matn(matn.category)) {
                HStack {
                    Text(matn.title).font(.title3)
                    Spacer()
                    Text("\(numeral(Int(matn.abyatCount))) بيت").foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle("المتون")
    }
}

struct MatnView: View {
    let sdk: MushafSdk
    let category: Int32
    var body: some View {
        List(sdk.abyat(category: category), id: \.number) { bayt in
            HStack(alignment: .firstTextBaseline, spacing: 16) {
                Text(bayt.first).frame(maxWidth: .infinity, alignment: .trailing)
                Text(bayt.second).frame(maxWidth: .infinity, alignment: .trailing)
            }
            .font(.system(size: 22))
            .environment(\.layoutDirection, .rightToLeft)
        }
        .navigationTitle(sdk.mutun().first { $0.category == category }?.title ?? "المتن")
    }
}

#if os(iOS)
/**
 A long press, as UIKit sees it: [onPress] gets the finger's place in this view when the press has
 lasted [minimumDuration], and again as it slides. The recognizer sits on the window and only watches
 (alongside SwiftUI's own gestures), so taps and swipes go on working; once it fires, the touch is
 the long press's alone — no tap after it, no page turned by the slide.
 */
struct LongPressProbe: UIViewRepresentable {
    var minimumDuration: TimeInterval
    var onPress: (CGPoint) -> Void

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> Probe {
        let probe = Probe()
        probe.isUserInteractionEnabled = false
        probe.coordinator = context.coordinator
        context.coordinator.probe = probe
        return probe
    }

    func updateUIView(_ probe: Probe, context: Context) {
        context.coordinator.onPress = onPress
        context.coordinator.recognizer.minimumPressDuration = minimumDuration
    }

    static func dismantleUIView(_ probe: Probe, coordinator: Coordinator) {
        coordinator.recognizer.view?.removeGestureRecognizer(coordinator.recognizer)
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var onPress: (CGPoint) -> Void = { _ in }
        weak var probe: UIView?
        lazy var recognizer: UILongPressGestureRecognizer = {
            let r = UILongPressGestureRecognizer(target: self, action: #selector(pressed))
            r.allowableMovement = 12
            r.delegate = self
            return r
        }()

        @objc func pressed(_ r: UILongPressGestureRecognizer) {
            guard let probe, r.state == .began || r.state == .changed else { return }
            let p = r.location(in: probe)
            if probe.bounds.contains(p) { onPress(p) }
        }

        /// Each page has its own; only the one under the finger takes the press.
        func gestureRecognizerShouldBegin(_ r: UIGestureRecognizer) -> Bool {
            guard let probe, probe.window != nil, !probe.isHidden else { return false }
            return probe.bounds.contains(r.location(in: probe))
        }

        func gestureRecognizer(_ g: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }
    }

    final class Probe: UIView {
        weak var coordinator: Coordinator?
        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard let r = coordinator?.recognizer else { return }
            r.view?.removeGestureRecognizer(r)
            window?.addGestureRecognizer(r)
        }
    }
}
#endif

/**
 The ḥizb note coming out of the Dynamic Island: at [shown] 0 it is a small black pill up at the island
 ([rise] above its place), at 1 the green note in its place — growing from the top as it drops, its
 black giving way to green, its words coming last. A spring between the two makes it fluid.
 */
struct FromIsland: ViewModifier, Animatable {
    var shown: CGFloat
    var rise: CGFloat
    var animatableData: CGFloat {
        get { shown }
        set { shown = newValue }
    }

    func body(content: Content) -> some View {
        let p = max(0, min(shown, 1.1))          // a spring may overshoot a little: let it, gently
        content
            .opacity(Double(min(1, p * 1.6)))     // the words come in as it opens
            .overlay(Capsule().fill(.black).opacity(Double(max(0, 1 - p * 1.8))))
            // At 0 it is smaller than the island and inside it, so it is out of sight there.
            .scaleEffect(x: 0.3 + 0.7 * p, y: 0.5 + 0.5 * p, anchor: .top)
            .blur(radius: (1 - min(p, 1)) * 2)
            .offset(y: -rise * (1 - p))
            .opacity(Double(min(1, p * 8)))       // the last sliver goes with it, not lingering

    }
}

#if os(iOS)
/**
 On a phone, while a recitation plays: the player at the bottom, in reach of the thumb — the reciter,
 the sūrah and āyah, ⏮ ⏸ ⏭ and stop, and its settings. While reading (the bars hidden) it is a small
 pill — the reciter and pause — out of the page's way; a tap on it brings the bars and the player back.
 */
struct MiniPlayer: View {
    let sdk: MushafSdk
    let compact: Bool
    let onSettings: () -> Void
    let onExpand: () -> Void
    @EnvironmentObject private var player: RecitationPlayer
    @Namespace private var shape

    var body: some View {
        ZStack {
            if let now = player.playing {
                if compact { pill } else { full(now) }
            }
        }
        .animation(.spring(response: 0.42, dampingFraction: 0.82), value: compact)
        .animation(.spring(response: 0.42, dampingFraction: 0.82), value: player.playing == nil)
    }

    private var pill: some View {
        HStack(spacing: 8) {
            if let r = player.reciter { ReciterAvatar(reciter: r, size: 30) }
            Button { player.togglePause() } label: {
                Image(systemName: player.isPaused ? "play.fill" : "pause.fill")
                    .font(.system(size: 15, weight: .semibold))
                    .contentTransition(.symbolEffect(.replace))
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(PressScale())
            .accessibilityLabel(player.isPaused ? "استمرار" : "إيقاف مؤقت")
        }
        .foregroundStyle(Color.mushafGold)
        .padding(5).padding(.trailing, 4)
        .background { Capsule().fill(Color.mushafGreen).matchedGeometryEffect(id: "player", in: shape) }
        .shadow(color: .black.opacity(0.22), radius: 8, y: 3)
        .contentShape(Capsule())
        .onTapGesture(perform: onExpand)
        .transition(.move(edge: .bottom).combined(with: .opacity))
    }

    private func full(_ now: RecitationPlayer.Playing) -> some View {
        let surah = sdk.surahs().first { $0.number == now.ref.surah }?.nameArabic ?? ""
        return HStack(spacing: 10) {
            if let r = player.reciter { ReciterAvatar(reciter: r, size: 40) }
            VStack(alignment: .leading, spacing: 2) {
                // The āyah's number first in mind: the sūrah's name gives way before it does.
                Text("\(surah) · الآية \(numeral(Int(now.ref.ayah)))")
                    .font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                    .lineLimit(1).minimumScaleFactor(0.75).truncationMode(.head)
                    .contentTransition(.numericText())
                Text(player.reciter?.nameArabic ?? "")
                    .font(.caption2).foregroundStyle(Color.mushafGold).lineLimit(1)
            }
            Spacer(minLength: 4)
            // Playback keeps its left-to-right order in an Arabic app too, as Apple's own does.
            HStack(spacing: 0) {
                control("backward.end.fill", "الآية السابقة") { player.previous() }
                control(player.isPaused ? "play.fill" : "pause.fill", player.isPaused ? "استمرار" : "إيقاف مؤقت", big: true) {
                    player.togglePause()
                }
                control("forward.end.fill", "الآية التالية") { player.next() }
            }
            .environment(\.layoutDirection, .leftToRight)
            control("stop.fill", "إيقاف التلاوة") { player.stop() }
            control(player.isRepeating ? "repeat" : "slider.horizontal.3", "إعدادات التلاوة", action: onSettings)
        }
        .padding(.leading, 10).padding(.trailing, 4).padding(.vertical, 8)
        .background {
            RoundedRectangle(cornerRadius: 22, style: .continuous).fill(Color.mushafGreen)
                .matchedGeometryEffect(id: "player", in: shape)
        }
        .shadow(color: .black.opacity(0.22), radius: 10, y: 4)
        .padding(.horizontal, 12)
        .transition(.move(edge: .bottom).combined(with: .opacity))
    }

    private func control(_ symbol: String, _ label: String, big: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: big ? 22 : 16, weight: .semibold))
                .contentTransition(.symbolEffect(.replace))
                .foregroundStyle(big ? Color.mushafGold : .white)
                .frame(width: big ? 44 : 36, height: 44)
        }
        .buttonStyle(PressScale())
        .accessibilityLabel(label)
    }
}
#endif
