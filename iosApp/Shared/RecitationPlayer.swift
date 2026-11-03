import AVFoundation
import Foundation
import MediaPlayer
import Shared

/// Plays a recitation āyah by āyah. The shared core decides *what* to play (`MushafSdk.playlist`);
/// this streams it and publishes which āyah is being recited so the reader can follow along.
///
/// Two kinds of reciter:
///  - **one file per āyah:** `AVQueuePlayer`, always keeping the next āyah loaded so there's no gap;
///  - **one file per sūrah + timings** (e.g. al-Qazābrī): plays the sūrah file and moves to the
///    next āyah when playback passes the current one's end time.
///
/// Repeat settings (how far, each āyah ×N, the whole passage ×N or nonstop) are remembered, and it
/// reports itself to Now Playing so media keys, Control Center and the lock screen control it.
@MainActor
final class RecitationPlayer: ObservableObject {
    struct Playing: Equatable {
        let ref: AyahRef
        let page: Int
        var repeatIndex = 1      // which time through this āyah (1…repeatEach)
        var round = 1            // which pass of the whole passage
    }

    @Published private(set) var playing: Playing?
    @Published private(set) var isPaused = false
    @Published private(set) var error: String?
    @Published private(set) var reciterId: String
    @Published private(set) var scopeIndex: Int      // index into `scopes`
    @Published private(set) var repeatEach: Int      // each āyah N times
    @Published private(set) var rounds: Int          // whole passage N times; 0 = nonstop

    let reciters: [Reciter]
    /// How far a recitation runs: to the end of the Qur'an, the sūrah, the page, or the juzʾ,
    /// ḥizb, quarter or eighth (saved by position).
    static let scopes: [PlayScope] = [.continuous, .surah, .page, .juz, .hizb, .quarter, .eighth]
    var isRepeating: Bool { repeatEach > 1 || rounds != 1 }

    private let sdk: MushafSdk
    private let player = AVQueuePlayer()
    private var items: [RecitationItem] = []
    private var index = 0
    private var active: Reciter?                       // reciter of the current playlist
    private var startToken = 0                         // invalidates stale async starts
    private var loops = 0                              // nonstop: passes already completed
    private var passageStart: AyahRef?                 // where the current passage begins
    private var restart: Task<Void, Never>?            // a settings change waiting to apply

    // One file per āyah
    private var queued: [ObjectIdentifier: Int] = [:]  // player item → playlist index

    // One file per sūrah + timings
    private struct Span { let start: Int; let end: Int }          // milliseconds into the file
    private struct TimingRow: Decodable { let ayah: Int; let start_time: Int; let end_time: Int }
    private var timings: [String: [Int32: Span]] = [:]           // "reciter/surah" → āyah → span
    private var loadedSurah: Int32?
    private var timedItem: AVPlayerItem?
    private var seeking = false   // while jumping, the clock still reads the old position

    private var observers: [NSObjectProtocol] = []
    private var statusObservation: NSKeyValueObservation?
    private var timeObserver: Any?

    private var surahNames: [Int32: String] = [:]

    private static let reciterKey = "reciterId"
    private static let scopeKey = "recitationScope"
    private static let repeatEachKey = "recitationRepeatEach"
    private static let roundsKey = "recitationRounds"

    init(sdk: MushafSdk) {
        self.sdk = sdk
        reciters = sdk.reciters()
        let saved = UserDefaults.standard.string(forKey: Self.reciterKey)
        reciterId = reciters.contains { $0.id == saved } ? saved! : (reciters.first?.id ?? "")
        let defaults = UserDefaults.standard
        scopeIndex = min(max(defaults.integer(forKey: Self.scopeKey), 0), Self.scopes.count - 1)
        repeatEach = max(defaults.integer(forKey: Self.repeatEachKey), 1)
        rounds = defaults.object(forKey: Self.roundsKey) == nil ? 1 : max(defaults.integer(forKey: Self.roundsKey), 0)
        surahNames = Dictionary(sdk.surahs().map { ($0.number, $0.nameArabic) }, uniquingKeysWith: { a, _ in a })

        #if os(iOS)
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        #endif

        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: nil, queue: .main) { [weak self] note in
            MainActor.assumeIsolated { self?.finished(note.object as? AVPlayerItem) }
        })
        observers.append(center.addObserver(forName: .AVPlayerItemFailedToPlayToEndTime, object: nil, queue: .main) { [weak self] note in
            MainActor.assumeIsolated { self?.failed(note.object as? AVPlayerItem) }
        })
        // A file that can't load (offline, missing) fails before it ever plays.
        statusObservation = player.observe(\.currentItem?.status, options: [.new]) { [weak self] p, _ in
            guard p.currentItem?.status == .failed else { return }
            let item = p.currentItem
            Task { @MainActor in self?.failed(item) }
        }
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 10), queue: .main) { [weak self] time in
            MainActor.assumeIsolated { self?.tick(time) }
        }
        installRemoteCommands()
    }

    var reciter: Reciter? { reciters.first { $0.id == reciterId } }

    // MARK: Control

    /// Start reciting at `ref`, using the current repeat settings.
    func play(from ref: AyahRef) {
        restart?.cancel()
        loops = 0
        passageStart = ref
        active = reciter
        // A nonstop loop needs only one round in the list; the end wraps back to the start.
        items = sdk.playlist(surah: ref.surah, ayah: ref.ayah, scope: Self.scopes[scopeIndex],
                             reciterId: reciterId, repeatEach: Int32(repeatEach),
                             rounds: Int32(max(rounds, 1)))
        index = 0
        error = nil
        startAtIndex()
    }

    func pause() {
        guard playing != nil, !isPaused else { return }
        player.pause()
        isPaused = true
        updateNowPlaying()
    }

    func resume() {
        guard playing != nil, isPaused else { return }
        player.play()
        isPaused = false
        updateNowPlaying()
    }

    func togglePause() {
        if isPaused { resume() } else { pause() }
    }

    func setScope(_ i: Int) { update(&scopeIndex, to: min(max(i, 0), Self.scopes.count - 1), key: Self.scopeKey) }

    /// Recite from `ref` to the end of `scope` — a ḥizb, say — which becomes the setting.
    func play(from ref: AyahRef, scope: PlayScope) {
        setScope(Self.scopes.firstIndex(of: scope) ?? scopeIndex)
        play(from: ref)
    }
    func setRepeatEach(_ n: Int) { update(&repeatEach, to: max(n, 1), key: Self.repeatEachKey) }
    func setRounds(_ n: Int) { update(&rounds, to: max(n, 0), key: Self.roundsKey) }

    /// Save a repeat setting; if reciting, carry on from the same āyah with the new setting.
    private func update(_ value: inout Int, to new: Int, key: String) {
        guard value != new else { return }
        value = new
        UserDefaults.standard.set(new, forKey: key)
        applySoon(restartAyah: false)
    }

    /// Apply new settings once they've stopped changing for a moment. The āyah being recited
    /// carries on undisturbed — only what follows it is replanned — unless `restartAyah` (a new
    /// reciter: start the āyah again in the new voice).
    private func applySoon(restartAyah: Bool) {
        guard playing != nil else { return }
        restart?.cancel()
        restart = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(400))
            guard !Task.isCancelled, let self, let now = self.playing else { return }
            if restartAyah { self.play(from: now.ref) } else { self.replan(now) }
        }
    }

    /// New repeat or range settings mid-recitation: keep the āyah playing, and take what follows
    /// from the same place in the new plan — its next repeat, the same pass. If the āyah isn't in
    /// the new passage (the range shrank past it), the passage starts here.
    private func replan(_ now: Playing) {
        guard let reciter = active else { return }
        let from = passageStart ?? now.ref
        let passes = max(rounds, 1)
        var list = sdk.playlist(surah: from.surah, ayah: from.ayah, scope: Self.scopes[scopeIndex],
                                reciterId: reciter.id, repeatEach: Int32(repeatEach), rounds: Int32(passes))
        var at = Int(sdk.playlistPosition(items: list, surah: now.ref.surah, ayah: now.ref.ayah,
                                          repeat: Int32(now.repeatIndex), round: Int32(now.round - loops),
                                          repeatEach: Int32(repeatEach), rounds: Int32(passes)))
        if at < 0 {
            list = sdk.playlist(surah: now.ref.surah, ayah: now.ref.ayah, scope: Self.scopes[scopeIndex],
                                reciterId: reciter.id, repeatEach: Int32(repeatEach), rounds: Int32(passes))
            at = min(max(now.repeatIndex, 1), repeatEach) - 1
            passageStart = now.ref
            loops = 0
        }
        items = list
        index = at
        if !reciter.isTimed, let current = player.currentItem {
            // Keep the item playing; swap the preloaded next āyah for the new plan's.
            for item in player.items() where item !== current { player.remove(item) }
            queued = [ObjectIdentifier(current): index]
            enqueue(index + 1)
        }
        // A sūrah file plays on; `tick` now moves along the new plan.
        publish()
    }

    func next() {
        guard index + 1 < items.count else { return }
        index += 1
        startAtIndex()
    }

    func previous() {
        guard !items.isEmpty else { return }
        index = max(0, index - 1)
        startAtIndex()
    }

    func clearError() { error = nil }

    func stop() {
        restart?.cancel()
        seeking = false
        #if DEBUG
        if playing != nil { NSLog("[recitation] stop") }
        #endif
        startToken += 1
        player.removeAllItems()
        items = []
        queued = [:]
        loadedSurah = nil
        timedItem = nil
        index = 0
        playing = nil
        isPaused = false
        updateNowPlaying()
    }

    /// Switch reciter; if something is playing, carry on from the same āyah in the new voice.
    func setReciter(_ id: String) {
        guard id != reciterId else { return }
        reciterId = id
        UserDefaults.standard.set(id, forKey: Self.reciterKey)
        applySoon(restartAyah: true)
    }

    // MARK: Starting

    private func startAtIndex() {
        startToken += 1
        guard index < items.count, let reciter = active else { stop(); return }
        if reciter.isTimed { startTimed(reciter, token: startToken) } else { startPerAyah() }
    }

    private func startPerAyah() {
        player.removeAllItems()
        queued = [:]
        loadedSurah = nil
        timedItem = nil
        enqueue(index)
        enqueue(index + 1)   // preload the next āyah
        player.play()
        isPaused = false
        publish()
    }

    private func startTimed(_ reciter: Reciter, token: Int) {
        let it = items[index]
        seeking = true
        Task {
            defer { if token == startToken { seeking = false } }
            let span = await self.span(reciter, surah: it.surah, ayah: it.ayah)
            guard token == startToken else { return }          // superseded by a newer start
            guard let span else { fail(); return }
            if loadedSurah != it.surah {
                player.removeAllItems()
                queued = [:]
                guard let url = Self.playable(reciter.id, reciter.surahUrl(surah: it.surah)) else { fail(); return }
                let item = AVPlayerItem(url: url)
                timedItem = item
                loadedSurah = it.surah
                player.insert(item, after: nil)
            }
            // Starting a sūrah at its first āyah keeps the opening istiʿādha / Basmala.
            let from = it.ayah == 1 ? 0 : span.start
            await player.seek(to: CMTime(value: CMTimeValue(from), timescale: 1000),
                              toleranceBefore: .zero, toleranceAfter: .zero)
            guard token == startToken else { return }
            player.play()
            isPaused = false
            publish()
        }
    }

    /// Where to play a reciter's file from: the downloaded copy if there is one.
    private static func playable(_ reciterId: String, _ url: String) -> URL? {
        DownloadCenter.localAudio(reciterId, url) ?? URL(string: url)
    }

    // MARK: One file per āyah

    private func enqueue(_ i: Int) {
        guard i < items.count, let reciter = active, let url = Self.playable(reciter.id, items[i].url) else { return }
        let item = AVPlayerItem(url: url)
        queued[ObjectIdentifier(item)] = i
        player.insert(item, after: nil)
    }

    private func finished(_ item: AVPlayerItem?) {
        guard let item else { return }
        if item === timedItem { surahFileEnded(); return }
        guard let i = queued.removeValue(forKey: ObjectIdentifier(item)), i == index else { return }
        index += 1
        guard index < items.count else { reachedEnd(); return }
        enqueue(index + 1)   // AVQueuePlayer has already moved on; keep one āyah ahead
        publish()
    }

    // MARK: One file per sūrah + timings

    private func key(_ reciter: Reciter, _ surah: Int32) -> String { "\(reciter.id)/\(surah)" }

    /// Where an āyah sits in its sūrah file, fetched once per sūrah from the reciter's timing feed.
    private func span(_ reciter: Reciter, surah: Int32, ayah: Int32) async -> Span? {
        let k = key(reciter, surah)
        if timings[k] == nil, let url = URL(string: reciter.timingUrl(surah: surah)) {
            // Kept on the device after the first fetch.
            let file = Storage.timings(reciter.id, surah)
            if !Storage.exists(file) { try? await Storage.fetch(url, to: file) }
            guard let data = try? Data(contentsOf: file),
                  let rows = try? JSONDecoder().decode([TimingRow].self, from: data) else { return nil }
            timings[k] = Dictionary(rows.map { (Int32($0.ayah), Span(start: $0.start_time, end: $0.end_time)) },
                                    uniquingKeysWith: { first, _ in first })
        }
        return timings[k]?[ayah]
    }

    /// Move on once playback passes the current āyah's end time.
    private func tick(_ time: CMTime) {
        guard let reciter = active, reciter.isTimed, !isPaused, !seeking, playing != nil,
              index < items.count, let surah = loadedSurah else { return }
        let it = items[index]
        guard it.surah == surah, let span = timings[key(reciter, surah)]?[it.ayah],
              Int(time.seconds * 1000) >= span.end else { return }
        let finished = it
        index += 1
        guard index < items.count else { reachedEnd(); return }
        let next = items[index]
        if next.surah == finished.surah && next.ayah == finished.ayah + 1 {
            publish()          // the recitation simply carries on in the same file
        } else {
            startAtIndex()     // a repeat, a gap or a new sūrah: jump there
        }
    }

    /// The sūrah file ran out: continue with the next sūrah in the playlist, or stop.
    private func surahFileEnded() {
        guard let surah = loadedSurah, index < items.count else { stop(); return }
        guard let n = items[index...].firstIndex(where: { $0.surah != surah }) else { reachedEnd(); return }
        index = n
        startAtIndex()
    }

    /// The passage is over: go round again if repeating nonstop, otherwise stop.
    private func reachedEnd() {
        if rounds == 0, !items.isEmpty {
            loops += 1
            index = 0
            startAtIndex()
        } else {
            stop()
        }
    }

    // MARK: Shared

    private func failed(_ item: AVPlayerItem?) {
        guard let item, item === timedItem || queued[ObjectIdentifier(item)] != nil else { return }
        fail()
    }

    private func fail() {
        error = "تعذّر تشغيل التلاوة — تحقّق من الاتصال بالإنترنت."
        stop()
    }

    private func publish() {
        let it = items[index]
        // How far through the repeats: the run of this āyah so far, and the pass of the passage
        // (the playlist holds every pass, one after another; nonstop loops a single one).
        var repeatIndex = 1
        var j = index
        while j > 0, items[j - 1].surah == it.surah, items[j - 1].ayah == it.ayah { repeatIndex += 1; j -= 1 }
        let passes = max(rounds, 1)
        let round = index / max(items.count / passes, 1) + 1 + loops
        playing = Playing(ref: AyahRef(surah: it.surah, ayah: it.ayah, page: it.page), page: Int(it.page),
                          repeatIndex: repeatIndex, round: round)
        updateNowPlaying()
        #if DEBUG
        NSLog("[recitation] %@", "\(it.surah):\(it.ayah) p\(it.page) \(it.url)")
        #endif
    }

    // MARK: Now Playing and media keys

    /// Tell the system what's playing, so Control Center / the lock screen show it and the media
    /// keys (play-pause, next, previous) route here.
    private func updateNowPlaying() {
        let center = MPNowPlayingInfoCenter.default()
        guard let now = playing else {
            center.nowPlayingInfo = nil
            #if os(macOS)
            center.playbackState = .stopped
            #endif
            return
        }
        center.nowPlayingInfo = [
            MPMediaItemPropertyTitle: "سورة \(surahNames[now.ref.surah] ?? "") — الآية \(numeral(Int(now.ref.ayah)))",
            MPMediaItemPropertyArtist: reciter?.nameArabic ?? "",
            MPMediaItemPropertyAlbumTitle: "مصحف ورش",
            MPNowPlayingInfoPropertyPlaybackRate: isPaused ? 0.0 : 1.0,
        ]
        #if os(macOS)
        center.playbackState = isPaused ? .paused : .playing
        #endif
    }

    private func installRemoteCommands() {
        let commands = MPRemoteCommandCenter.shared()
        func on(_ command: MPRemoteCommand, _ action: @escaping @MainActor (RecitationPlayer) -> Void) {
            command.isEnabled = true
            command.addTarget { [weak self] _ in
                guard let self else { return .commandFailed }
                Task { @MainActor in action(self) }
                return .success
            }
        }
        on(commands.playCommand) { $0.resume() }
        on(commands.pauseCommand) { $0.pause() }
        on(commands.togglePlayPauseCommand) { $0.togglePause() }
        on(commands.nextTrackCommand) { $0.next() }
        on(commands.previousTrackCommand) { $0.previous() }
        on(commands.stopCommand) { $0.stop() }
    }
}
