import SwiftUI
import Shared

/// Everything about listening, in one compact panel: what's playing (with its controls and how far
/// through the repeats it is), who recites, how far it runs, and how many times each āyah and the
/// whole passage repeat. Changes apply as you make them — while reciting, it carries on from the
/// same āyah once the settings settle.
struct RecitationSheet: View {
    let sdk: MushafSdk
    /// Start reciting from the first āyah of the page on screen.
    let onStartPage: () -> Void
    @EnvironmentObject private var player: RecitationPlayer
    @Environment(\.colorScheme) private var scheme
    @Environment(\.dismiss) private var dismiss

    private var palette: Palette { .of(scheme) }
    /// The labels of `RecitationPlayer.scopes`, in order.
    private static let scopeLabels = ["المصحف", "السورة", "الصفحة", "الجزء", "الحزب", "الربع", "الثمن"]

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 2) {
                Text("التلاوة").font(.title2.bold()).foregroundStyle(palette.ink)
                Text(summary).font(.footnote).foregroundStyle(palette.muted)
            }
            .padding(.horizontal, 20)

            if let now = player.playing { nowPlaying(now).padding(.horizontal, 16) }

            // Three sections, each under a small heading: who, how far, how many times.
            section("القارئ") {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .top, spacing: 6) {
                        ForEach(player.reciters, id: \.id) { r in
                            ReciterCard(reciter: r, selected: r.id == player.reciterId, palette: palette) {
                                player.setReciter(r.id)
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                }
            }

            section("حتى نهاية") {
                ScopeBar(labels: Self.scopeLabels, selected: player.scopeIndex, palette: palette,
                         onSelect: player.setScope)
                    .padding(.horizontal, 20)
            }

            section("التكرار") {
                VStack(spacing: 0) {
                    Counter(title: "كل آية", value: player.repeatEach, palette: palette,
                            onChange: player.setRepeatEach)
                    Divider().padding(.horizontal, 14)
                    Counter(title: "المقطع كاملًا", value: player.rounds, endless: player.rounds == 0, palette: palette,
                            onChange: player.setRounds) {
                        EndlessToggle(on: player.rounds == 0, palette: palette) {
                            player.setRounds(player.rounds == 0 ? 1 : 0)
                        }
                    }
                }
                .background(palette.tint.opacity(0.6), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .padding(.horizontal, 20)
            }

            if player.playing == nil {
                Button {
                    onStartPage()
                    dismiss()
                } label: {
                    Label("استمع من أول الصفحة", systemImage: "play.fill")
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent)
                .tint(.mushafGreen)
                .padding(.horizontal, 20)
            }
        }
        .padding(.vertical, 16)
        .environment(\.layoutDirection, .rightToLeft)
    }

    private func section<Content: View>(_ title: String, @ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.footnote.weight(.semibold)).foregroundStyle(palette.muted)
                .padding(.horizontal, 22)
            content()
        }
    }

    /// "Each āyah 3 times, the passage twice, to the end of the sūrah."
    private var summary: String {
        let each = player.repeatEach == 1 ? "كل آية مرة واحدة" : "كل آية \(timesLabel(player.repeatEach))"
        let passage: String? = switch player.rounds {
        case 0: "ويُعاد المقطع بلا توقف"
        case 1: nil
        default: "ويُعاد المقطع \(timesLabel(player.rounds))"
        }
        return [each, passage, "حتى نهاية \(Self.scopeLabels[player.scopeIndex])"].compactMap { $0 }.joined(separator: "، ")
    }

    /// What's reciting now, in one slim strip: the āyah, the reciter, the repeats, and the controls.
    private func nowPlaying(_ now: RecitationPlayer.Playing) -> some View {
        let surah = sdk.surahs().first { $0.number == now.ref.surah }?.nameArabic ?? ""
        let progress = [
            player.repeatEach > 1 ? "التكرار \(numeral(now.repeatIndex))/\(numeral(player.repeatEach))" : nil,
            player.rounds == 0 ? "الدورة \(numeral(now.round)) · ∞"
                : player.rounds > 1 ? "الدورة \(numeral(now.round))/\(numeral(player.rounds))" : nil,
        ].compactMap { $0 }.joined(separator: " · ")
        return HStack(spacing: 10) {
            if let r = player.reciter { ReciterAvatar(reciter: r, size: 38) }
            VStack(alignment: .leading, spacing: 1) {
                Text("سورة \(surah) · \(numeral(Int(now.ref.ayah)))")
                    .font(.subheadline.weight(.semibold)).foregroundStyle(.white).lineLimit(1)
                Text(progress.isEmpty ? (player.reciter?.nameArabic ?? "") : progress)
                    .font(.caption2).foregroundStyle(progress.isEmpty ? .white.opacity(0.7) : .mushafGold).lineLimit(1)
            }
            Spacer(minLength: 4)
            HStack(spacing: 2) {
                stripButton("stop.fill", "إيقاف التلاوة") { player.stop() }
                stripButton("backward.end.fill", "الآية السابقة") { player.previous() }
                Button { player.togglePause() } label: {
                    Image(systemName: player.isPaused ? "play.fill" : "pause.fill")
                        .font(.title3).foregroundStyle(Color.mushafGreen)
                        .frame(width: 42, height: 42)
                        .background(Color.mushafGold, in: Circle())
                }
                .buttonStyle(.plain)
                .help(player.isPaused ? "استمرار" : "إيقاف مؤقت")
                stripButton("forward.end.fill", "الآية التالية") { player.next() }
            }
            .environment(\.layoutDirection, .leftToRight)
        }
        .padding(.leading, 10).padding(.trailing, 6).padding(.vertical, 8)
        .background(
            LinearGradient(colors: [Color(red: 0x0E / 255, green: 0x5A / 255, blue: 0x44 / 255), .mushafGreen],
                           startPoint: .topLeading, endPoint: .bottomTrailing),
            in: RoundedRectangle(cornerRadius: 18)
        )
    }

    private func stripButton(_ symbol: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).foregroundStyle(.white).frame(width: 34, height: 34).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .help(label)
        .accessibilityLabel(label)
    }
}

/// "مرة واحدة", "مرتان", "3 مرات".
func timesLabel(_ n: Int) -> String {
    switch n {
    case 1: return "مرة واحدة"
    case 2: return "مرتان"
    default: return "\(numeral(n)) مرات"
    }
}

/// A reciter to pick: their portrait, ringed when chosen, and their name.
struct ReciterCard: View {
    let reciter: Reciter
    let selected: Bool
    let palette: Palette
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                ZStack(alignment: .bottomTrailing) {
                    ReciterAvatar(reciter: reciter, size: 46)
                        .padding(3)
                        .overlay(Circle().stroke(selected ? palette.accent : .clear, lineWidth: 2.5))
                    if selected {
                        Image(systemName: "checkmark")
                            .font(.system(size: 10, weight: .bold)).foregroundStyle(Color.mushafGreen)
                            .frame(width: 20, height: 20)
                            .background(Color.mushafGold, in: Circle())
                            .overlay(Circle().stroke(.background, lineWidth: 2))
                            .offset(x: 2, y: 2)
                    }
                }
                .scaleEffect(selected ? 1 : 0.9)
                .animation(.spring(response: 0.3, dampingFraction: 0.55), value: selected)
                Text(reciter.nameArabic)
                    .font(.caption2.weight(selected ? .semibold : .regular))
                    .foregroundStyle(selected ? palette.ink : palette.muted)
                    .multilineTextAlignment(.center)
                    .lineLimit(2, reservesSpace: true)
                    .frame(width: 72, alignment: .top)
            }
        }
        .buttonStyle(.plain)
    }
}

/// A reciter's portrait in a circle, centred on the face — or their initial (from the family name,
/// without its "al-") on their own colours until it loads, or if there is none.
struct ReciterAvatar: View {
    let reciter: Reciter
    let size: CGFloat
    @ObservedObject private var photos = ReciterPhotos.shared

    private static let colours: [[Color]] = [
        [Color(red: 0.12, green: 0.48, blue: 0.36), Color(red: 0.04, green: 0.29, blue: 0.22)],
        [Color(red: 0.79, green: 0.63, blue: 0.29), Color(red: 0.55, green: 0.42, blue: 0.13)],
        [Color(red: 0.18, green: 0.43, blue: 0.56), Color(red: 0.09, green: 0.25, blue: 0.33)],
        [Color(red: 0.56, green: 0.29, blue: 0.35), Color(red: 0.35, green: 0.15, blue: 0.20)],
        [Color(red: 0.36, green: 0.43, blue: 0.18), Color(red: 0.20, green: 0.26, blue: 0.10)],
        [Color(red: 0.42, green: 0.30, blue: 0.58), Color(red: 0.24, green: 0.16, blue: 0.36)],
    ]

    var body: some View {
        ZStack {
            LinearGradient(colors: Self.colours[abs(reciter.id.hashValueStable) % Self.colours.count],
                           startPoint: .topLeading, endPoint: .bottomTrailing)
            if let photo = photos.photo(reciter) {
                if photo.height > photo.width {
                    // A tall photo fills the width; slide it up or down to centre the face, never
                    // past the photo's own edges.
                    let h = size * CGFloat(photo.height) / CGFloat(photo.width)
                    let faceY = CGFloat(reciter.photo?.faceY ?? 0.4)
                    let slack = (h - size) / 2
                    Image(decorative: photo, scale: 1)
                        .resizable()
                        .frame(width: size, height: h)
                        .offset(y: min(slack, max(-slack, h / 2 - faceY * h)))
                } else {
                    Image(decorative: photo, scale: 1).resizable().scaledToFill().frame(width: size, height: size)
                }
            } else {
                Text(String(reciter.nameArabic.split(separator: " ").last.map { $0.hasPrefix("ال") ? $0.dropFirst(2) : $0 }?.prefix(1) ?? ""))
                    .font(.system(size: size * 0.42, weight: .bold))
                    .foregroundStyle(.white)
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
        .task(id: reciter.id) { photos.want(reciter) }
        .accessibilityLabel(reciter.nameArabic)
    }
}

private extension String {
    /// A hash that's the same on every launch (Swift's `hashValue` isn't), for picking colours.
    var hashValueStable: Int { unicodeScalars.reduce(5381) { ($0 &* 33) &+ Int($1.value) } }
}

/// Reciter portraits: a photo shipped in the app as `reciters/<id>.jpg` if there is one, else the
/// reciter's [Reciter.photo] downloaded once and kept in Application Support.
@MainActor
final class ReciterPhotos: ObservableObject {
    static let shared = ReciterPhotos()
    @Published private var photos: [String: CGImage] = [:]
    private var tried: Set<String> = []

    func photo(_ reciter: Reciter) -> CGImage? { photos[reciter.id] }

    func want(_ reciter: Reciter) {
        if photos[reciter.id] == nil, let shipped = Bundle.main.url(forResource: reciter.id, withExtension: "jpg", subdirectory: "reciters"),
           let source = CGImageSourceCreateWithURL(shipped as CFURL, nil),
           let image = CGImageSourceCreateImageAtIndex(source, 0, nil) {
            photos[reciter.id] = image
            return
        }
        guard let url = reciter.photo.flatMap({ URL(string: $0.url) }), !tried.contains(reciter.id) else { return }
        tried.insert(reciter.id)
        let id = reciter.id
        Task {
            if let image = await Self.load(id: id, from: url) {
                photos[id] = image
            } else {
                tried.remove(id)   // offline, say: try again next time
            }
        }
    }

    nonisolated private static func load(id: String, from url: URL) async -> CGImage? {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Mushaf/reciters", isDirectory: true)
        let file = dir.appendingPathComponent(id)
        if !FileManager.default.fileExists(atPath: file.path) {
            var request = URLRequest(url: url)
            // Wikimedia turns away requests without a descriptive User-Agent.
            request.setValue("Mushaf/0.1 (Apple; personal dev build)", forHTTPHeaderField: "User-Agent")
            guard let (data, response) = try? await URLSession.shared.data(for: request),
                  (response as? HTTPURLResponse)?.statusCode == 200 else { return nil }
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            try? data.write(to: file, options: .atomic)
        }
        guard let source = CGImageSourceCreateWithURL(file as CFURL, nil) else { return nil }
        return CGImageSourceCreateImageAtIndex(source, 0, nil)
    }
}

/// A count from 1 to 50: its title, then − / the number, rolling as it changes / +. Holding − or +
/// keeps counting, faster the longer it's held. `endless` shows ∞ (+ then starts again from one).
private struct Counter<Extra: View>: View {
    let title: String
    let value: Int
    var endless = false
    let palette: Palette
    let onChange: (Int) -> Void
    @ViewBuilder var extra: () -> Extra

    init(title: String, value: Int, endless: Bool = false, palette: Palette,
         onChange: @escaping (Int) -> Void, @ViewBuilder extra: @escaping () -> Extra = { EmptyView() }) {
        self.title = title
        self.value = value
        self.endless = endless
        self.palette = palette
        self.onChange = onChange
        self.extra = extra
    }

    private let range = 1...50

    var body: some View {
        HStack(spacing: 10) {
            Text(title).font(.subheadline.weight(.medium)).foregroundStyle(palette.ink)
            Spacer(minLength: 4)
            extra()
            HStack(spacing: 0) {
                Step(symbol: "minus", label: "أقل", enabled: !endless && value > range.lowerBound, palette: palette) {
                    onChange(max(range.lowerBound, value - 1))
                }
                Text(endless ? "∞" : numeral(value))
                    .font(.system(size: 20, weight: .bold)).foregroundStyle(palette.accent)
                    .contentTransition(.numericText(value: Double(endless ? 0 : value)))
                    .animation(.snappy, value: value)
                    .frame(width: 40)
                Step(symbol: "plus", label: "أكثر", enabled: endless || value < range.upperBound, palette: palette) {
                    onChange(endless ? range.lowerBound : min(range.upperBound, value + 1))
                }
            }
        }
        .padding(.leading, 16).padding(.trailing, 8).padding(.vertical, 8)
    }
}

/**
 How far a recitation runs, in one even bar: all seven choices the same width, and the chosen one
 on a green capsule that slides to it.
 */
private struct ScopeBar: View {
    let labels: [String]
    let selected: Int
    let palette: Palette
    let onSelect: (Int) -> Void
    @Namespace private var glide

    var body: some View {
        HStack(spacing: 0) {
            ForEach(labels.indices, id: \.self) { i in
                let on = i == selected
                Button { onSelect(i) } label: {
                    Text(labels[i])
                        .font(.footnote.weight(on ? .bold : .medium))
                        .lineLimit(1).minimumScaleFactor(0.7)
                        .foregroundStyle(on ? Color.mushafGold : palette.ink)
                        .frame(maxWidth: .infinity, minHeight: 38)
                        .background {
                            if on { Capsule().fill(Color.mushafGreen).matchedGeometryEffect(id: "chosen", in: glide) }
                        }
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .padding(3)
        .background(palette.tint.opacity(0.6), in: Capsule())
        .animation(.spring(response: 0.34, dampingFraction: 0.8), value: selected)
    }
}

/// − or + in a [Counter]: one step per tap, repeating while held.
private struct Step: View {
    let symbol: String
    let label: String
    let enabled: Bool
    let palette: Palette
    let action: () -> Void
    @State private var holding: Task<Void, Never>?

    var body: some View {
        Image(systemName: symbol)
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(palette.accent)
            .frame(width: 36, height: 36)
            .background(palette.raised, in: Circle())
            .opacity(enabled ? 1 : 0.35)
            .contentShape(Circle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { _ in
                        guard enabled, holding == nil else { return }
                        holding = Task { @MainActor in
                            action()
                            try? await Task.sleep(for: .milliseconds(420))
                            var pause = 140
                            while !Task.isCancelled {
                                action()
                                try? await Task.sleep(for: .milliseconds(pause))
                                pause = max(45, pause - 15)
                            }
                        }
                    }
                    .onEnded { _ in
                        holding?.cancel()
                        holding = nil
                    }
            )
            .accessibilityLabel(label)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { if enabled { action() } }
    }
}

/// ∞: repeat the passage without stopping.
private struct EndlessToggle: View {
    let on: Bool
    let palette: Palette
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "infinity")
                .font(.system(size: 14, weight: .bold))
                .foregroundStyle(on ? Color.mushafGold : palette.accent)
                .frame(width: 36, height: 36)
                .background(on ? Color.mushafGreen : palette.raised, in: Circle())
                .animation(.snappy, value: on)
        }
        .buttonStyle(.plain)
        .help("بلا توقف")
        .accessibilityLabel("بلا توقف")
    }
}
