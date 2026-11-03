package com.mushaf.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mushaf.android.data.ReadingPosition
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

/** The eighth (0–479) the reader is in: that of the page last read. */
@Composable
fun rememberCurrentEighth(sdk: MushafSdk): Int? {
    val context = LocalContext.current
    return remember { sdk.divisionOfPage(ReadingPosition.page(context))?.number }
}

/**
 * «الأحزاب»: the 60 aḥzāb under their 30 ajzāʾ, each a card — its opening words, sūrah and page —
 * with a strip of its 8 eighths to open the book at any of them. The ḥizb being read stands out,
 * its strip filled up to the eighth the reader is in.
 */
fun LazyListScope.ahzabItems(data: DivisionsData, current: Int?, open: (Screen) -> Unit) {
    for (juz in 1..30) {
        item(key = "juz-$juz") { JuzHeading(juz) }
        for (hizb in juz * 2 - 1..juz * 2) {
            item(key = "hizb-$hizb") {
                val first = (hizb - 1) * 8
                DivisionCard(data, DivisionNames.hizb(hizb), first until first + 8, current, open)
            }
        }
    }
}

/** «الأجزاء»: the 30 ajzāʾ as cards, each with a strip of its 16 eighths — its two aḥzāb side by side. */
fun LazyListScope.ajzaItems(data: DivisionsData, current: Int?, open: (Screen) -> Unit) {
    for (juz in 1..30) {
        item(key = "juz-$juz") {
            val first = (juz - 1) * 16
            DivisionCard(data, DivisionNames.juz(juz), first until first + 16, current, open)
        }
    }
}

/** The aḥzāb on their own, opened from the reading bar at the ḥizb being read. */
@Composable
fun AhzabScreen(sdk: MushafSdk, hizb: Int, open: (Screen) -> Unit, onBack: () -> Unit) {
    val data = rememberDivisions(sdk)
    val current = rememberCurrentEighth(sdk)
    // At the heading of the ḥizb's juzʾ: a heading and two aḥzāb for each juzʾ above.
    val state = rememberLazyListState(initialFirstVisibleItemIndex = 3 * ((hizb - 1) / 2))
    Rtl {
        Scaffold(topBar = { Bar("الأحزاب", onBack) }) { padding ->
            LazyColumn(state = state, contentPadding = padding) {
                if (data != null) ahzabItems(data, current, open)
            }
        }
    }
}

@Composable
private fun JuzHeading(juz: Int) {
    Text(
        DivisionNames.juz(juz), color = Palette.muted, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 2.dp),
    )
}

/**
 * A ḥizb or a juzʾ: its name, sūrah and page, and opening words — tap to open the book there — over a
 * strip of its [eighths], one cell each, to open the book at any of them. Quarters (and the half)
 * are the darker cells; the cells already read in the ḥizb being read are filled, its current one gold.
 */
@Composable
private fun DivisionCard(data: DivisionsData, title: String, eighths: IntRange, current: Int?, open: (Screen) -> Unit) {
    val warsh = rememberWarshFont()
    val start = data.all[eighths.first]
    val here = current != null && current in eighths
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(shape)
            .background(if (here) Gold.copy(alpha = 0.12f) else Palette.tint.copy(alpha = 0.35f))
            .border(if (here) 1.5.dp else 0.5.dp, if (here) Gold else Palette.muted.copy(alpha = 0.25f), shape)
            .clickable { open(start.screen()) }
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Palette.accent, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            if (here) {
                Text("  ·  أنت هنا", color = Gold, style = MaterialTheme.typography.labelMedium)
            }
            Text(
                "سورة ${data.surahNames[start.surah] ?: ""} · صفحة ${numeral(start.page)}",
                color = Palette.muted, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
        }
        Text(
            data.openings.getOrNull(start.number).orEmpty(),
            fontFamily = warsh, fontSize = 19.sp, color = Palette.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
        )
        EighthStrip(data, eighths, current, open)
    }
}

/**
 * One cell per eighth, right to left as the muṣḥaf runs, with the quarter names under the cells
 * they begin at (a juzʾ's strip names its two aḥzāb instead).
 */
@Composable
private fun EighthStrip(data: DivisionsData, eighths: IntRange, current: Int?, open: (Screen) -> Unit) {
    val gap = if (eighths.count() > 8) 2.dp else 3.dp
    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        for (n in eighths) {
            val d = data.all[n]
            val color = when {
                current == null || current !in eighths -> Palette.accent.copy(alpha = if (d.startsQuarter) 0.30f else 0.14f)
                n < current -> Palette.accent.copy(alpha = if (d.startsQuarter) 1f else 0.7f)
                n == current -> Gold
                else -> Palette.accent.copy(alpha = if (d.startsQuarter) 0.30f else 0.14f)
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(color)
                    .clickable { open(d.screen()) }
                    .semantics { contentDescription = "${DivisionNames.place(d)} · صفحة ${d.page}" },
            )
        }
    }
    Row(Modifier.padding(top = 4.dp)) {
        if (eighths.count() > 8) {
            for (h in listOf(eighths.first / 8 + 1, eighths.first / 8 + 2)) {
                Text(DivisionNames.hizb(h), color = Palette.muted, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f))
            }
        } else {
            for (e in listOf(1, 3, 5, 7)) {
                Text(if (e == 7) "ثلاثة أرباع" else DivisionNames.eighth(e), color = Palette.muted,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.weight(1f))
            }
        }
    }
}
