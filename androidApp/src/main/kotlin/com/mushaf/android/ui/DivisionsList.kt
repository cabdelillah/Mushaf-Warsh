package com.mushaf.android.ui

import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.mushaf.android.audio.RecitationController
import com.mushaf.shared.domain.PlayScope
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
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
    // Made once and kept: back in the index, the ajzāʾ and aḥzāb are there from the first frame, so the
    // list can return to where it was — built afresh, it came back empty and fell to the top.
    val data by produceState(divisionsMade, sdk) {
        if (value != null) return@produceState
        val names = withContext(Dispatchers.Default) { sdk.surahs().associate { it.number to it.nameArabic } }
        value = DivisionsData(sdk.divisions(), Openings.of(sdk), names).also { divisionsMade = it }
    }
    return data
}

private var divisionsMade: DivisionsData? = null

/** Opening the book at an eighth: its page, the āyah it begins in glowing for a moment. */
fun Division.screen(): Screen = Screen.Book(page, glow = AyahRef(surah, ayah, page))

/** Reciting from an eighth to the end of its eighth, quarter, ḥizb or juzʾ. */
typealias Listen = (Division, PlayScope) -> Unit

/** Reciting a part: it starts, and the book opens there to follow it. */
fun RecitationController.listen(open: (Screen) -> Unit): Listen = { d, scope ->
    play(d.surah, d.ayah, scope)
    open(d.screen())
}

/**
 * The eighth (0–479) the reader is in: while reciting, that of the āyah being recited — following
 * it as it goes; otherwise that of the page last read.
 */
@Composable
fun rememberCurrentEighth(sdk: MushafSdk, recitation: RecitationController): Int? {
    val context = LocalContext.current
    val playing by recitation.playing.collectAsState()
    val now = playing
    return remember(now?.surah, now?.ayah) {
        if (now != null) sdk.divisionAt(now.surah, now.ayah)?.number
        else sdk.divisionOfPage(ReadingPosition.page(context))?.number
    }
}

/**
 * «الأحزاب»: the 60 aḥzāb under their 30 ajzāʾ, each a card listing its 8 eighths like the contents
 * of a printed muṣḥaf — each with the words it begins with and its page, the quarters marked as the
 * margin marks them (◔ ◑ ◕). Tap a row to open the book there. A card shows only the ḥizb's own
 * row until opened ([expanded] holds the open aḥzāb). The ḥizb being read has a gold border, and the
 * eighth the reader is in is lit.
 */
fun LazyListScope.ahzabItems(
    data: DivisionsData, current: Int?, expanded: SnapshotStateList<Int>, open: (Screen) -> Unit, listen: Listen,
) {
    for (juz in 1..30) {
        item(key = "juz-$juz") { JuzHeading(juz, Modifier.animateItem()) }
        for (hizb in juz * 2 - 1..juz * 2) {
            item(key = "hizb-$hizb") {
                val first = (hizb - 1) * 8
                DivisionCard(data, DivisionNames.hizb(hizb), (first until first + 8).toList(), current, open, listen,
                    whole = PlayScope.HIZB, expanded = hizb in expanded, onToggle = { expanded.toggle(hizb) },
                    modifier = Modifier.animateItem())
            }
        }
    }
}

/**
 * «الأجزاء»: the 30 ajzāʾ as cards, opening onto their 8 quarters — the two aḥzāb named where they
 * begin. [expanded] holds the open ajzāʾ.
 */
fun LazyListScope.ajzaItems(
    data: DivisionsData, current: Int?, expanded: SnapshotStateList<Int>, open: (Screen) -> Unit, listen: Listen,
) {
    for (juz in 1..30) {
        item(key = "juz-$juz") {
            val first = (juz - 1) * 16
            DivisionCard(data, DivisionNames.juz(juz), (first until first + 16 step 2).toList(), current, open, listen,
                whole = PlayScope.JUZ, expanded = juz in expanded, onToggle = { expanded.toggle(juz) }, nameAhzab = true,
                modifier = Modifier.animateItem())
        }
    }
}

/** The aḥzāb on their own, opened from the reading bar at the ḥizb being read. */
@Composable
fun AhzabScreen(sdk: MushafSdk, recitation: RecitationController, hizb: Int, open: (Screen) -> Unit, onBack: () -> Unit) {
    val data = rememberDivisions(sdk)
    val current = rememberCurrentEighth(sdk, recitation)
    val expanded = remember { mutableStateListOf(hizb) }
    // At the heading of the ḥizb's juzʾ: a heading and two aḥzāb for each juzʾ above.
    val state = rememberLazyListState(initialFirstVisibleItemIndex = 3 * ((hizb - 1) / 2))
    Rtl {
        Scaffold(topBar = { Bar("الأحزاب", onBack) }) { padding ->
            LazyColumn(state = state, contentPadding = padding) {
                if (data != null) ahzabItems(data, current, expanded, open, recitation.listen(open))
            }
        }
    }
}

@Composable
private fun JuzHeading(juz: Int, modifier: Modifier = Modifier) {
    Text(
        DivisionNames.juz(juz), color = Palette.muted, style = MaterialTheme.typography.labelLarge,
        modifier = modifier.padding(start = 20.dp, top = 14.dp, bottom = 2.dp),
    )
}

private fun SnapshotStateList<Int>.toggle(n: Int) { if (n in this) remove(n) else add(n) }

/**
 * The open cards: the ḥizb or juzʾ the reader is in opens of itself (and the next as a recitation
 * moves on), leaving open any the reader opened.
 */
@Composable
fun rememberOpenCards(current: Int?, perCard: Int): SnapshotStateList<Int> {
    // Kept with the index while the book is open, so the cards opened are still open coming back.
    val open = rememberSaveable(saver = listSaver({ it.toList() }, { it.toMutableStateList() })) { mutableStateListOf<Int>() }
    LaunchedEffect(current) { current?.let { it / perCard + 1 }?.let { if (it !in open) open.add(it) } }
    return open
}

/**
 * A ḥizb or a juzʾ: its name and sūrah over one row for each of [rows] (eighths, by number) — only
 * the first until [expanded]; the heading opens and closes it ([onToggle]), and its play button
 * recites it all ([whole]). The row the reader is in — the last one at or before [current] — is lit;
 * with [nameAhzab], rows where a ḥizb begins say which.
 */
@Composable
private fun DivisionCard(
    data: DivisionsData,
    title: String,
    rows: List<Int>,
    current: Int?,
    open: (Screen) -> Unit,
    listen: Listen,
    whole: PlayScope,
    expanded: Boolean,
    onToggle: () -> Unit,
    nameAhzab: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val start = data.all[rows.first()]
    val here = current != null && current in rows.first()..rows.last() + (if (nameAhzab) 1 else 0)
    val lit = if (here) rows.last { it <= current!! } else null
    val shape = RoundedCornerShape(14.dp)
    // "You are here" moving on (with a recitation) shades the card over rather than snapping.
    val fill by animateColorAsState(if (here) Gold.copy(alpha = 0.10f) else Palette.tint.copy(alpha = 0.35f), tween(300), label = "fill")
    val edge by animateColorAsState(if (here) Gold else Palette.muted.copy(alpha = 0.25f), tween(300), label = "edge")
    val turn by animateFloatAsState(if (expanded) 180f else 0f, Motion.spring(), label = "chevron")
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(shape)
            .background(fill)
            .border(if (here) 1.5.dp else 0.5.dp, edge, shape)
            .padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggle).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = Palette.accent, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            if (here) Text("  ·  أنت هنا", color = Gold, style = MaterialTheme.typography.labelMedium)
            Text(
                "سورة ${data.surahNames[start.surah] ?: ""}", color = Palette.muted,
                style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { listen(start, whole) }, modifier = Modifier.padding(start = 2.dp).size(36.dp)) {
                Icon(Icons.Filled.PlayCircle, "استمع إلى $title", tint = Palette.accent, modifier = Modifier.size(24.dp))
            }
            Icon(Icons.Filled.ExpandMore,
                if (expanded) "إخفاء الأثمان" else "إظهار الأثمان", tint = Palette.muted,
                modifier = Modifier.padding(start = 6.dp).size(22.dp).graphicsLayer { rotationZ = turn })
        }
        @Composable
        fun row(n: Int) {
            val d = data.all[n]
            ContentsRow(data, d, lit = n == lit, tag = if (nameAhzab && d.startsHizb) DivisionNames.hizb(d.hizb) else null, open, listen)
        }
        row(rows.first())
        // The card grows with a spring as its rows come in one after another, sliding from under
        // the row above; closing, they fade together as it shrinks.
        AnimatedVisibility(
            expanded,
            enter = expandVertically(Motion.spring(), expandFrom = Alignment.Top),
            exit = shrinkVertically(Motion.spring(), shrinkTowards = Alignment.Top) + fadeOut(tween(140)),
        ) {
            Column {
                rows.drop(1).forEachIndexed { i, n ->
                    Box(Modifier.animateEnterExit(
                        enter = fadeIn(tween(220, delayMillis = 20 * i)) + slideInVertically(Motion.spring()) { -it / 3 },
                        exit = ExitTransition.None,
                    )) { row(n) }
                }
            }
        }
    }
}

/**
 * One eighth: its mark, the words it begins with — quarters stronger, the eighths between quieter —
 * and its page. [tag] names a ḥizb beginning there. Tap to open the book there; long-press to
 * recite from it to the end of its eighth, quarter, ḥizb or juzʾ.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContentsRow(data: DivisionsData, d: Division, lit: Boolean, tag: String?, open: (Screen) -> Unit, listen: Listen) {
    val warsh = rememberWarshFont()
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (lit) Gold.copy(alpha = 0.28f) else Color.Transparent)
            .combinedClickable(
                onLongClickLabel = "تلاوة",
                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
            ) { open(d.screen()) }
            .semantics { contentDescription = "${DivisionNames.place(d)} · صفحة ${d.page}" }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) { QuarterMark(d, if (lit) Gold else Palette.accent) }
        Text(
            data.openings.getOrNull(d.number).orEmpty(),
            fontFamily = warsh, fontSize = if (d.startsQuarter) 18.sp else 17.sp,
            fontWeight = if (d.startsQuarter) FontWeight.Medium else FontWeight.Normal,
            color = if (d.startsQuarter) Palette.ink else Palette.muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 6.dp),
        )
        if (tag != null) {
            Text(tag, color = Palette.accent, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 6.dp))
        }
        Text(numeral(d.page), color = Palette.muted, style = MaterialTheme.typography.labelMedium)
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            for ((scope, part) in ListenTo) DropdownMenuItem(
                text = { Text("استمع إلى نهاية $part") },
                leadingIcon = { Icon(Icons.Filled.PlayArrow, null, tint = Palette.accent) },
                onClick = { menu = false; listen(d, scope) },
            )
        }
    }
}

private val ListenTo = listOf(
    PlayScope.EIGHTH to "الثمن", PlayScope.QUARTER to "الربع", PlayScope.HIZB to "الحزب", PlayScope.JUZ to "الجزء",
)

/**
 * How the margin marks an eighth: a full disc where a ḥizb begins, a disc a quarter, half or three
 * quarters filled where a quarter does, a small dot for the eighths between.
 */
@Composable
private fun QuarterMark(d: Division, color: Color, size: Dp = 14.dp) {
    if (!d.startsQuarter) {
        Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.45f)))
        return
    }
    val filled = if (d.startsHizb) 1f else (d.quarter - 1) / 4f
    Canvas(Modifier.size(size)) {
        val stroke = 1.2.dp.toPx()
        drawCircle(color.copy(alpha = 0.18f))
        // From the top, clockwise — ◔ ◑ ◕.
        drawArc(color, startAngle = -90f, sweepAngle = 360f * filled, useCenter = true,
            topLeft = Offset.Zero, size = Size(this.size.width, this.size.height))
        drawCircle(color, style = Stroke(stroke), radius = this.size.minDimension / 2 - stroke / 2)
    }
}
