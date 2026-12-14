package com.mushaf.desktop.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mushaf.desktop.audio.RecitationController
import com.mushaf.desktop.data.Appearance
import com.mushaf.desktop.data.NightStyle
import com.mushaf.desktop.data.PaperTone
import com.mushaf.desktop.data.TafsirChoice
import com.mushaf.desktop.data.ThemeMode
import com.mushaf.shared.MushafSdk

/**
 * Every setting, by what it's for: how the app and its pages look, reading, recitation and tafsīr.
 * Each also sits where it's used — the reciter in the recitation sheet, the tafsīr in the āyah
 * panel — and both places stay in step.
 */
@Composable
fun SettingsScreen(sdk: MushafSdk, recitation: RecitationController, onBack: () -> Unit) {
    val mode by Appearance.mode.collectAsState()
    val paper by Appearance.paper.collectAsState()
    val night by Appearance.night.collectAsState()
    val reciterId by recitation.reciterId.collectAsState()
    val installed = remember { sdk.installedTafsirs() }
    val tafsir by TafsirChoice.id.collectAsState()
    val tafasir = remember(installed) { sdk.tafsirSources().filter { it.id in installed } }

    Rtl {
        Scaffold(topBar = { Bar("الإعدادات", onBack) }) { padding ->
            LazyColumn(contentPadding = padding) {
                item { Heading("المظهر") }
                item {
                    Choice("الوضع", null, listOf(ThemeMode.SYSTEM to "تلقائي", ThemeMode.LIGHT to "فاتح", ThemeMode.DARK to "داكن"), mode) {
                        Appearance.set(it)
                    }
                }
                item {
                    Choice("الورق نهاراً", "العاجي أهدأ للعين في الضوء الساطع",
                        listOf(PaperTone.WHITE to "أبيض", PaperTone.SEPIA to "عاجي"), paper) { Appearance.setPaper(it) }
                }
                item {
                    Choice("الصفحات ليلاً", "في الوضع الداكن",
                        listOf(NightStyle.BOLD to "خط عريض", NightStyle.SOFT to "هادئ", NightStyle.CONTRAST to "تباين عالٍ"), night) {
                        Appearance.setNight(it)
                    }
                }

                item { Heading("القراءة") }
                item {
                    Choice("الأرقام", "أرقام الصفحات والآيات والأجزاء",
                        listOf(false to "123", true to "١٢٣"), Appearance.arabicDigits) { Appearance.setArabicDigits(it) }
                }
                item { Heading("التلاوة") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(recitation.reciters, key = { it.id }) { r ->
                            ReciterCard(r, r.id == reciterId) { recitation.setReciter(r.id) }
                        }
                    }
                }
                item { Note("المدى والتكرار في لوحة التلاوة، من شريط القراءة.") }

                item { Heading("التفسير") }
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tafasir.forEach { t ->
                            FilterChip(selected = t.id == tafsir, onClick = { TafsirChoice.set(t.id) }, label = { Text(t.nameArabic) })
                        }
                    }
                }
                
            }
        }
    }
}

@Composable
private fun Heading(title: String) = Text(
    title, color = Palette.accent, style = MaterialTheme.typography.labelLarge,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
)

@Composable
private fun Note(text: String) = Text(
    text, color = Palette.muted, style = MaterialTheme.typography.bodySmall,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
)

/** One setting: its name, what it touches, and its choices side by side. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(title: String, detail: String?, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = {
            Column {
                detail?.let { Text(it, color = Palette.muted) }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    options.forEachIndexed { i, (value, label) ->
                        SegmentedButton(
                            selected = selected == value,
                            onClick = { onSelect(value) },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                            icon = {},
                        ) { Text(label) }
                    }
                }
            }
        },
    )
}
