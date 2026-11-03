import SwiftUI
import Shared

/// Every setting, by what it's for: how the app and its pages look, reading, recitation and tafsīr.
/// Each also sits where it's used — the reciter in the recitation sheet, the tafsīr in the āyah
/// panel — and both places stay in step (the same stored values).
struct SettingsView: View {
    let sdk: MushafSdk
    @EnvironmentObject private var player: RecitationPlayer
    @ObservedObject private var center = DownloadCenter.shared
    @AppStorage(ThemeMode.storageKey) private var appearance = ThemeMode.system
    @AppStorage(PaperTone.storageKey) private var paper = PaperTone.white
    @AppStorage(NightStyle.storageKey) private var nightStyle = NightStyle.bold
    @AppStorage(arabicDigitsKey) private var arabicDigits = false
    @AppStorage(PanelSide.storageKey) private var panelSide = PanelSide.left
    @AppStorage("tafsirSource") private var tafsir = "muyassar"
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let palette = Palette.of(scheme)
        Form {
            Section("المظهر") {
                choice("الوضع", nil, $appearance, ThemeMode.allCases) { $0.label }
                choice("الورق نهاراً", "العاجي أهدأ للعين في الضوء الساطع", $paper, PaperTone.allCases) { $0.label }
                choice("الصفحات ليلاً", "في الوضع الداكن", $nightStyle, NightStyle.allCases) { $0.label }
            }
            Section("القراءة") {
                choice("الأرقام", "أرقام الصفحات والآيات والأجزاء", $arabicDigits, [false, true]) { $0 ? "١٢٣" : "123" }
                choice("موضع لوحة الآية والتفسير", "بجانب المصحف، على الماك والآيباد", $panelSide, PanelSide.allCases) { $0.label }
            }
            Section {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(player.reciters, id: \.id) { r in
                            ReciterCard(reciter: r, selected: r.id == player.reciterId, palette: palette) {
                                player.setReciter(r.id)
                            }
                        }
                    }
                }
            } header: {
                Text("التلاوة")
            } footer: {
                Text("المدى والتكرار في لوحة التلاوة، من شريط القراءة.")
            }
            Section {
                let available = sdk.tafsirSources().filter { center.installedTafsirs.contains($0.id) }
                Picker("التفسير", selection: $tafsir) {
                    ForEach(available, id: \.id) { Text($0.nameArabic).tag($0.id) }
                }
            } header: {
                Text("التفسير")
            } footer: {
                Text("تفاسير أخرى في التنزيلات.")
            }
        }
        .formStyle(.grouped)
        .onAppear { center.refresh(sdk: sdk) }
        .environment(\.layoutDirection, .rightToLeft)
        .navigationTitle("الإعدادات")
    }

    /// One setting: its name, what it touches, and its choices side by side.
    private func choice<T: Hashable>(_ title: String, _ detail: String?, _ value: Binding<T>, _ options: [T],
                                     label: @escaping (T) -> String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
            if let detail { Text(detail).font(.caption).foregroundStyle(.secondary) }
            Picker(title, selection: value) {
                ForEach(options, id: \.self) { Text(label($0)).tag($0) }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
        }
        .padding(.vertical, 2)
    }
}
