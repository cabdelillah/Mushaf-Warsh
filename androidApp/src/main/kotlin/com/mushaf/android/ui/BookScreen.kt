package com.mushaf.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mushaf.android.audio.RecitationController
import com.mushaf.android.data.PageImages
import com.mushaf.shared.MushafSdk
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/** A forward or backward turn frozen part-way, for checking the curl (debug launches only). */
data class DebugFlip(val dir: Int, val progress: Float)

/**
 * The muṣḥaf as a book: one page in portrait, an open two-page spread when the screen is wide.
 * Pages turn like an Arabic book — drag right to go forward — and curl like paper as they turn.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookScreen(
    sdk: MushafSdk,
    recitation: RecitationController,
    startPage: Int,
    startSelection: AyahRef?,
    onBack: () -> Unit,
    debugFlip: DebugFlip? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val pageCount = PageImages.PAGE_COUNT

    var page by rememberSaveable { mutableIntStateOf(startPage.coerceIn(1, pageCount)) }
    var turnDir by remember { mutableIntStateOf(debugFlip?.dir ?: 0) }   // 0 idle · 1 forward · -1 back
    val progress = remember { Animatable(debugFlip?.progress ?: 0f) }    // 0…1 through the turn
    var tilt by remember { mutableFloatStateOf(0.12f) }                  // + top corner leads
    var animating by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(startSelection) }
    var bookmarkVersion by remember { mutableIntStateOf(0) }
    var container by remember { mutableStateOf(IntSize(1080, 1920)) }

    val playing by recitation.playing.collectAsState()
    val paused by recitation.isPaused.collectAsState()
    val error by recitation.error.collectAsState()

    // Wide screens show a two-page spread: the odd page on the right, the even page on the left.
    val spread = container.width >= container.height * 1.1f
    val step = if (spread) 2 else 1
    val current = if (spread && page % 2 == 0) page - 1 else page
    val canNext = current + step <= pageCount
    val canPrev = current - step >= 1

    val pageWidthPx = if (spread) min(container.width / 2f, container.height * PAGE_ASPECT)
    else min(container.width.toFloat(), container.height * PAGE_ASPECT)
    val pageSize = with(density) { DpSize(pageWidthPx.toDp(), (pageWidthPx / PAGE_ASPECT).toDp()) }
    val travel = pageWidthPx * (if (spread) 1.6f else 1f)   // finger travel for a full turn

    fun finish(target: Float) {
        if (turnDir == 0) return
        animating = true
        val dir = turnDir
        val from = current
        val by = step
        scope.launch {
            progress.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 150f))
            if (target == 1f) page = from + dir * by
            turnDir = 0
            progress.snapTo(0f)
            animating = false
        }
    }

    /** Track the finger. Arabic book: moving right turns forward, moving left turns back. */
    fun follow(dx: Float, grabY: Float) {
        if (animating) return
        val dir = if (dx > 0) 1 else if (dx < 0) -1 else 0
        if (dir == 0 || !(if (dir == 1) canNext else canPrev)) {
            turnDir = 0
            scope.launch { progress.snapTo(0f) }
            return
        }
        if (turnDir != dir) {
            turnDir = dir
            selected = null
            // Grab near the top and the top corner leads; near the bottom, the bottom corner does.
            tilt = (0.5f - (grabY / container.height).coerceIn(0f, 1f)) * 0.3f
        }
        scope.launch { progress.snapTo((abs(dx) / travel).coerceIn(0f, 1f)) }
    }

    /** Let go: finish the turn past a third of the way, otherwise let the page fall back. */
    fun release() {
        if (!animating && turnDir != 0) finish(if (progress.value > 0.33f) 1f else 0f)
    }

    fun turn(delta: Int) {
        if (animating || !(if (delta > 0) canNext else canPrev)) return
        selected = null
        tilt = 0.12f
        turnDir = delta
        scope.launch {
            progress.snapTo(0f)
            finish(1f)
        }
    }

    val followNow by rememberUpdatedState(::follow)
    val releaseNow by rememberUpdatedState(::release)

    // Keep the recited āyah in view: turn the page when recitation moves on, or jump if further.
    LaunchedEffect(playing?.page) {
        val p = playing?.page ?: return@LaunchedEffect
        if (animating || turnDir != 0) return@LaunchedEffect
        val visible = if (spread) p == current || p == current + 1 else p == current
        if (visible) return@LaunchedEffect
        val nextUnit = if (spread) p == current + 2 || p == current + 3 else p == current + 1
        if (nextUnit) turn(1) else page = p
    }
    LaunchedEffect(current) { PageImages.prefetch(context, current) }

    val pageMarked = remember(current, bookmarkVersion) { sdk.isBookmarked(current, 0, 0) }
    val pageLabel = if (spread && current + 1 <= pageCount) {
        "صفحة ${arabicIndic(current)}–${arabicIndic(current + 1)}"
    } else {
        "صفحة ${arabicIndic(current)}"
    }

    @Composable
    fun pageOrPaper(n: Int) {
        if (n in 1..pageCount) {
            MushafPage(
                sdk, n, pageSize, selected,
                playing?.let { AyahRef(it.surah, it.ayah, it.page) },
                onSelect = { selected = it },
            )
        } else {
            Box(Modifier.requiredSize(pageSize).background(Color(0xFFF5F5F5)))
        }
    }

    @Composable
    fun mirrored(content: @Composable () -> Unit) =
        Box(Modifier.graphicsLayer { scaleX = -1f }) { content() }

    Rtl {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(pageLabel, style = MaterialTheme.typography.titleMedium) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                    },
                    actions = {
                        if (playing == null) {
                            IconButton(onClick = {
                                sdk.ayahsByPage(current).firstOrNull()?.let { recitation.play(it.surah, it.number) }
                            }) { Icon(Icons.Filled.PlayArrow, "استمع من أول الصفحة") }
                        }
                        IconButton(onClick = { sdk.toggleBookmark(current, 0, 0); bookmarkVersion++ }) {
                            Icon(if (pageMarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, "علامة الصفحة")
                        }
                        RecitationMenu(recitation)
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                )
            },
            bottomBar = {
                if (playing != null) MiniPlayer(sdk, recitation, paused)
            },
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .background(Color(0xFFF2EFE6))
                    .clipToBounds()
                    .onSizeChanged { container = it }
                    .pointerInput(Unit) {
                        var dx = 0f
                        var grabY = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dx = 0f; grabY = it.y },
                            onDragEnd = { releaseNow() },
                            onDragCancel = { releaseNow() },
                        ) { change, amount ->
                            change.consume()
                            dx += amount
                            followNow(dx, grabY)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Ltr {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val p = progress.value
                        if (spread) {
                            // During a turn, the slot the leaf lifts off already shows what lies beneath.
                            val left = if (turnDir == 1) current + 3 else current + 1
                            val right = if (turnDir == -1) current - 2 else current
                            Row {
                                pageOrPaper(left)
                                pageOrPaper(right)
                            }
                            Box(
                                Modifier
                                    .requiredSize(40.dp, pageSize.height)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.14f), Color.Transparent),
                                        ),
                                    ),
                            )
                            if (turnDir == 1) {
                                // Forward: the left page curls up and over the spine onto the right.
                                CurlingLeaf(p, tilt, pageSize, front = { pageOrPaper(current + 1) }, back = { pageOrPaper(current + 2) })
                            } else if (turnDir == -1) {
                                // Back: the right page curls over the spine onto the left — the forward
                                // curl in a mirror, with the pages pre-mirrored so they read correctly.
                                CurlingLeaf(
                                    p, tilt, pageSize,
                                    front = { mirrored { pageOrPaper(current) } },
                                    back = { mirrored { pageOrPaper(current - 1) } },
                                    modifier = Modifier.graphicsLayer { scaleX = -1f },
                                )
                            }
                        } else {
                            // One page, bound on its right edge like an Arabic book.
                            pageOrPaper(if (turnDir == 1) current + 1 else current)
                            if (turnDir == 1) {
                                CurlingLeaf(p, tilt, pageSize, front = { pageOrPaper(current) }, back = {
                                    Box(Modifier.requiredSize(pageSize).background(Color(0xFFF5F5F5)))
                                }, modifier = Modifier.offset(x = pageSize.width / 2))
                            } else if (turnDir == -1) {
                                CurlingLeaf(1f - p, tilt, pageSize, front = { pageOrPaper(current - 1) }, back = {
                                    Box(Modifier.requiredSize(pageSize).background(Color(0xFFF5F5F5)))
                                }, modifier = Modifier.offset(x = pageSize.width / 2))
                            }
                        }
                    }
                }
                error?.let { message ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        tonalElevation = 4.dp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).clickable { recitation.clearError() },
                    ) { Text(message, Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
                }
            }
        }

        selected?.let { ref ->
            AyahSheet(sdk, recitation, ref, onDismiss = { selected = null })
        }
    }
}

/** Playback controls along the bottom while reciting. */
@Composable
private fun MiniPlayer(sdk: MushafSdk, recitation: RecitationController, paused: Boolean) {
    val playing by recitation.playing.collectAsState()
    val now = playing ?: return
    val surahName = remember(now.surah) { sdk.surahs().firstOrNull { it.number == now.surah }?.nameArabic ?: "" }
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text("سورة $surahName · الآية ${arabicIndic(now.ayah)}", style = MaterialTheme.typography.bodyMedium)
                Text(recitation.reciter.nameArabic, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }
            Ltr {
                Row {
                    IconButton(onClick = recitation::previous) { Icon(Icons.Filled.SkipPrevious, "الآية السابقة") }
                    IconButton(onClick = recitation::togglePause) {
                        Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (paused) "استمرار" else "إيقاف مؤقت")
                    }
                    IconButton(onClick = recitation::next) { Icon(Icons.Filled.SkipNext, "الآية التالية") }
                    IconButton(onClick = recitation::stop) { Icon(Icons.Filled.Stop, "إيقاف التلاوة") }
                }
            }
        }
    }
}

/** Reciter and repeat settings. */
@Composable
private fun RecitationMenu(recitation: RecitationController) {
    var open by remember { mutableStateOf(false) }
    val reciterId by recitation.reciterId.collectAsState()
    val scopeIndex by recitation.scopeIndex.collectAsState()
    val repeatEach by recitation.repeatEach.collectAsState()
    val rounds by recitation.rounds.collectAsState()

    @Composable
    fun header(text: String) = Text(
        text, style = MaterialTheme.typography.labelMedium, color = Green,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )

    @Composable
    fun option(text: String, checked: Boolean, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(text) },
        onClick = { onClick(); open = false },
        trailingIcon = { if (checked) Icon(Icons.Filled.Check, null) },
    )

    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "القارئ والتكرار") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            header("القارئ")
            recitation.reciters.forEach { r -> option(r.nameArabic, r.id == reciterId) { recitation.setReciter(r.id) } }
            HorizontalDivider()
            header("المدى")
            listOf("حتى نهاية المصحف", "السورة فقط", "الصفحة فقط").forEachIndexed { i, label ->
                option(label, i == scopeIndex) { recitation.setScope(i) }
            }
            HorizontalDivider()
            header("تكرار كل آية")
            listOf(1, 2, 3, 5, 7, 10).forEach { n -> option(timesLabel(n), n == repeatEach) { recitation.setRepeatEach(n) } }
            HorizontalDivider()
            header("تكرار المقطع")
            listOf(1, 2, 3, 5, 0).forEach { n ->
                option(if (n == 0) "بلا توقف" else timesLabel(n), n == rounds) { recitation.setRounds(n) }
            }
        }
    }
}

/** The tapped āyah: its text, and listen / bookmark / copy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AyahSheet(sdk: MushafSdk, recitation: RecitationController, ref: AyahRef, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val warsh = rememberWarshFont()
    val surahName = remember(ref.surah) { sdk.surahs().firstOrNull { it.number == ref.surah }?.nameArabic ?: "" }
    val ayah = remember(ref) { sdk.ayahs(ref.surah).firstOrNull { it.number == ref.ayah } }
    val page = if (ref.page != 0) ref.page else ayah?.page ?: 0
    var marked by remember(ref) { mutableStateOf(sdk.isBookmarked(page, ref.surah, ref.ayah)) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("سورة $surahName", style = MaterialTheme.typography.titleLarge)
            Text("الآية ${arabicIndic(ref.ayah)}", color = Color.Gray)
            HorizontalDivider()
            Text(
                ayah?.text ?: "",
                fontFamily = warsh,
                fontSize = 26.sp,
                lineHeight = 46.sp,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { recitation.play(ref.surah, ref.ayah); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text("استمع من هنا")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { marked = sdk.toggleBookmark(page, ref.surah, ref.ayah) }, modifier = Modifier.weight(1f)) {
                    Icon(if (marked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (marked) "إزالة العلامة" else "حفظ علامة")
                }
                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(ayah?.text ?: "")) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.ContentCopy, null)
                    Spacer(Modifier.width(8.dp))
                    Text("نسخ الآية")
                }
            }
            Text("التفسير — قريبًا", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
    }
}
