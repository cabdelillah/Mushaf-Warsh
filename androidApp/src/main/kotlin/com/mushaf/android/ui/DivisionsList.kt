package com.mushaf.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.domain.Division
import com.mushaf.shared.domain.DivisionNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The opening words of every eighth, worked out once (reading every āyah) off the main thread. */
private object Openings {
    @Volatile private var cached: List<String>? = null

    suspend fun of(sdk: MushafSdk): List<String> =
        cached ?: withContext(Dispatchers.Default) { sdk.divisionOpenings(WORDS) }.also { cached = it }

    const val WORDS = 4
}

/** What the ajzāʾ and aḥzāb lists show: the eighths, their opening words and the sūrah names. */
class DivisionsData(val all: List<Division>, val openings: List<String>, val surahNames: Map<Int, String>)

@Composable
fun rememberDivisions(sdk: MushafSdk): DivisionsData? {
    val data by produceState<DivisionsData?>(null, sdk) {
        val names = withContext(Dispatchers.Default) { sdk.surahs().associate { it.number to it.nameArabic } }
        value = DivisionsData(sdk.divisions(), Openings.of(sdk), names)
    }
    return data
}

/** Opening the book at an eighth: its page, the āyah it begins in glowing for a moment. */
fun Division.screen(): Screen = Screen.Book(page, glow = AyahRef(surah, ayah, page))

/**
 * «الأحزاب»: the 60 aḥzāb under their 30 ajzāʾ, each ḥizb opening onto its eighths — quarters and
 * halves in the accent colour, the eighths between them quieter. [expanded] holds the open aḥzāb.
 */
fun LazyListScope.ahzabItems(data: DivisionsData, expanded: SnapshotStateList<Int>, open: (Screen) -> Unit) {
    for (juz in 1..30) {
        item(key = "juz-$juz") { JuzHeading(juz) }
        for (hizb in juz * 2 - 1..juz * 2) {
            val first = (hizb - 1) * 8
            item(key = "hizb-$hizb") {
                val isOpen = hizb in expanded
                DivisionRow(data, data.all[first], DivisionNames.hizb(hizb), open, expanded = isOpen) {
                    if (isOpen) expanded.remove(hizb) else expanded.add(hizb)
                }
            }
            if (hizb in expanded) {
                items(data.all.subList(first + 1, first + 8), key = { "eighth-${it.number}" }) { d ->
                    DivisionRow(data, d, DivisionNames.eighth(d.eighth), open, nested = true)
                }
            }
        }
    }
}

/** «الأجزاء»: the 30 ajzāʾ, each opening onto its two aḥzāb. */
fun LazyListScope.ajzaItems(data: DivisionsData, expanded: SnapshotStateList<Int>, open: (Screen) -> Unit) {
    for (juz in 1..30) {
        item(key = "juz-$juz") {
            val isOpen = juz in expanded
            DivisionRow(data, data.all[(juz - 1) * 16], DivisionNames.juz(juz), open, expanded = isOpen) {
                if (isOpen) expanded.remove(juz) else expanded.add(juz)
            }
        }
        if (juz in expanded) {
            item(key = "juz-$juz-second") {
                // The juzʾ opens with its first ḥizb; its second is the one to show beneath it.
                DivisionRow(data, data.all[(juz - 1) * 16 + 8], DivisionNames.hizb(juz * 2), open, nested = true)
            }
        }
    }
}

/** The aḥzāb on their own, opened from the reading bar at the ḥizb being read. */
@Composable
fun AhzabScreen(sdk: MushafSdk, hizb: Int, open: (Screen) -> Unit, onBack: () -> Unit) {
    val data = rememberDivisions(sdk)
    val expanded = remember { mutableStateListOf(hizb) }
    // At the heading of the ḥizb's juzʾ: a heading and two aḥzāb for each juzʾ above (all closed).
    val state = rememberLazyListState(initialFirstVisibleItemIndex = 3 * ((hizb - 1) / 2))
    Rtl {
        Scaffold(topBar = { Bar("الأحزاب", onBack) }) { padding ->
            LazyColumn(state = state, contentPadding = padding) {
                if (data != null) ahzabItems(data, expanded, open)
            }
        }
    }
}

@Composable
private fun JuzHeading(juz: Int) {
    Text(
        DivisionNames.juz(juz), color = Palette.accent, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/**
 * One place to open the book at: its name, the words it begins with, the sūrah and page. Aḥzāb and
 * ajzāʾ have a toggle for what lies within them ([onToggle]); a row [nested] under one is indented.
 */
@Composable
private fun DivisionRow(
    data: DivisionsData,
    d: Division,
    title: String,
    open: (Screen) -> Unit,
    nested: Boolean = false,
    expanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
) {
    val warsh = rememberWarshFont()
    // Within a ḥizb, the quarters and the half stand out; the eighths between are quieter.
    val strong = !nested || d.startsQuarter
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { open(d.screen()) }
            .padding(start = if (nested) 40.dp else 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    color = if (strong) Palette.accent else Palette.muted,
                    fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
                    style = if (nested) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "سورة ${data.surahNames[d.surah] ?: ""} · صفحة ${numeral(d.page)}",
                    color = Palette.muted, style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                data.openings.getOrNull(d.number).orEmpty(),
                fontFamily = warsh, fontSize = if (nested) 17.sp else 19.sp, color = Palette.ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onToggle != null) {
            IconButton(onClick = onToggle) {
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (expanded) "إخفاء" else "التفاصيل",
                    tint = Palette.muted)
            }
        }
    }
    HorizontalDivider()
}
