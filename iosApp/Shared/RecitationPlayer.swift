import AVFoundation
import Foundation
import Shared

/// Plays a recitation āyah by āyah. The shared core decides *what* to play (`MushafSdk.playlist`);
/// this streams it and publishes which āyah is being recited so the reader can follow along.
///
/// Two kinds of reciter:
///  - **one file per āyah:** `AVQueuePlayer`, always keeping the next āyah loaded so there's no gap;
///  - **one file per sūrah + timings** (e.g. al-Qazābrī): plays the sūrah file and moves to the
///    next āyah when playback passes the current one's end time.
@MainActor
final class RecitationPlayer: ObservableObject {
    struct Playing: Equatable {
        let ref: AyahRef
        let page: Int
    }

    @Published private(set) var playing: Playing?
    @Published private(set) var isPaused = false
    @Published private(set) var error: String?
    @Published private(set) var reciterId: String

    let reciters: [Reciter]

    private let sdk: MushafSdk
    private let player = AVQueuePlayer()
    private var items: [RecitationItem] = []
    private var index = 0
    private var active: Reciter?                       // reciter of the current playlist
    private var startToken = 0                         // invalidates stale async starts

    // One file per āyah
    private var queued: [ObjectIdentifier: Int] = [:]  // player item → playlist index

    // One file per sūrah + timings
    private struct Span { let start: Int; let end: Int }          // milliseconds into the file
    private struct TimingRow: Decodable { let ayah: Int; let start_time: Int; let end_time: Int }
    private var timings: [String: [Int32: Span]] = [:]           // "reciter/surah" → āyah → span
    private var loadedSurah: Int32?
    private var timedItem: AVPlayerItem?

    private var observers: [NSObjectProtocol] = []
    private var statusObservation: NSKeyValueObservation?
    private var timeObserver: Any?

    private static let reciterKey = "reciterId"

    init(sdk: MushafSdk) {
        self.sdk = sdk
        reciters = sdk.reciters()
        let saved = UserDefaults.standard.string(forKey: Self.reciterKey)
        reciterId = reciters.contains { $0.id == saved } ? saved! : (reciters.first?.id ?? "")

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
    }

    var reciter: Reciter? { reciters.first { $0.id == reciterId } }

    // MARK: Control

    /// Start reciting at `ref` and carry on per `scope` (default: to the end of the Qur'an).
    func play(from ref: AyahRef, scope: PlayScope = .continuous, repeatEach: Int = 1) {
        active = reciter
        items = sdk.playlist(surah: ref.surah, ayah: ref.ayah, scope: scope,
                             reciterId: reciterId, repeatEach: Int32(repeatEach))
        index = 0
        error = nil
        startAtIndex()
    }

    func togglePause() {
        guard playing != nil else { return }
        if isPaused { player.play() } else { player.pause() }
        isPaused.toggle()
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
        startToken += 1
        player.removeAllItems()
        items = []
        queued = [:]
        loadedSurah = nil
        timedItem = nil
        index = 0
        playing = nil
        isPaused = false
    }

    /// Switch reciter; if something is playing, carry on from the same āyah in the new voice.
    func setReciter(_ id: String) {
        guard id != reciterId else { return }
        reciterId = id
        UserDefaults.standard.set(id, forKey: Self.reciterKey)
        if let current = playing { play(from: current.ref) }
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
        Task {
            let span = await self.span(reciter, surah: it.surah, ayah: it.ayah)
            guard token == startToken else { return }          // superseded by a newer start
            guard let span else { fail(); return }
            if loadedSurah != it.surah {
                player.removeAllItems()
                queued = [:]
                guard let url = URL(string: reciter.surahUrl(surah: it.surah)) else { fail(); return }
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

    // MARK: One file per āyah

    private func enqueue(_ i: Int) {
        guard i < items.count, let url = URL(string: items[i].url) else { return }
        let item = AVPlayerItem(url: url)
        queued[ObjectIdentifier(item)] = i
        player.insert(item, after: nil)
    }

    private func finished(_ item: AVPlayerItem?) {
        guard let item else { return }
        if item === timedItem { surahFileEnded(); return }
        guard let i = queued.removeValue(forKey: ObjectIdentifier(item)), i == index else { return }
        index += 1
        guard index < items.count else { stop(); return }
        enqueue(index + 1)   // AVQueuePlayer has already moved on; keep one āyah ahead
        publish()
    }

    // MARK: One file per sūrah + timings

    private func key(_ reciter: Reciter, _ surah: Int32) -> String { "\(reciter.id)/\(surah)" }

    /// Where an āyah sits in its sūrah file, fetched once per sūrah from the reciter's timing feed.
    private func span(_ reciter: Reciter, surah: Int32, ayah: Int32) async -> Span? {
        let k = key(reciter, surah)
        if timings[k] == nil, let url = URL(string: reciter.timingUrl(surah: surah)) {
            guard let (data, _) = try? await URLSession.shared.data(from: url),
                  let rows = try? JSONDecoder().decode([TimingRow].self, from: data) else { return nil }
            timings[k] = Dictionary(rows.map { (Int32($0.ayah), Span(start: $0.start_time, end: $0.end_time)) },
                                    uniquingKeysWith: { first, _ in first })
        }
        return timings[k]?[ayah]
    }

    /// Move on once playback passes the current āyah's end time.
    private func tick(_ time: CMTime) {
        guard let reciter = active, reciter.isTimed, !isPaused, playing != nil,
              index < items.count, let surah = loadedSurah else { return }
        let it = items[index]
        guard it.surah == surah, let span = timings[key(reciter, surah)]?[it.ayah],
              Int(time.seconds * 1000) >= span.end else { return }
        let finished = it
        index += 1
        guard index < items.count else { stop(); return }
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
        guard let n = items[index...].firstIndex(where: { $0.surah != surah }) else { stop(); return }
        index = n
        startAtIndex()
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
        playing = Playing(ref: AyahRef(surah: it.surah, ayah: it.ayah, page: it.page), page: Int(it.page))
        #if DEBUG
        NSLog("[recitation] %@", "\(it.surah):\(it.ayah) p\(it.page) \(it.url)")
        #endif
    }
}
