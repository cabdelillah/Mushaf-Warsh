package com.mushaf.android.ui

import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.displayCutout
import kotlin.math.floor

import com.mushaf.shared.domain.GlyphBox

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import com.mushaf.shared.domain.DivisionNames
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import android.app.Activity
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledIconButton
import com.mushaf.android.data.PanelSide
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalConfiguration
import com.mushaf.shared.data.Tafsirs
import com.mushaf.android.data.TafsirDownloads
import com.mushaf.android.data.TafsirChoice
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Download
import androidx.compose.foundation.horizontalScroll
import android.content.Context
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.mushaf.android.audio.RecitationController
import com.mushaf.android.data.PageImages
import com.mushaf.android.data.Appearance
import com.mushaf.android.data.ReadingPosition
import com.mushaf.android.data.ThemeMode
import com.mushaf.shared.MushafSdk
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A forward or backward turn frozen part-way, for checking the curl (debug launches only). */
data class DebugFlip(val dir: Int, val progress: Float)

/**
 * The muṣḥaf as a book, full screen: one page in portrait, an open two-page spread when the screen
 * is wide. Pages turn like an Arabic book — drag right to go forward — and curl like paper. A tap
 * shows or hides the controls; a long press selects an āyah.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookScreen(
    sdk: MushafSdk,
    recitation: RecitationController,
    startPage: Int,
    startSelection: AyahRef?,
    onBack: () -> Unit,
    open: (Screen) -> Unit,
    debugFlip: DebugFlip? = null,
    glow: AyahRef? = null,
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
    // While the finger is down (and until the finishing animation takes over) the page follows
    // this value directly; the Animatable only runs the finish, so the two can never race.
    var manual by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var selected by remember { mutableStateOf(startSelection) }
    var bookmarkVersion by remember { mutableIntStateOf(0) }
    var container by remember { mutableStateOf(IntSize(1080, 1920)) }
    // Pages wait for the real size: one guessed would be laid out for nothing, ahead of the real one.
    var measured by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }                      // bars and controls shown
    var playerSettings by remember { mutableStateOf(false) }
    val paper by PageImages.paper.collectAsState()
    val night = Palette.isDark
    val nightStyle by Appearance.night.collectAsState()
    val paperTone by Appearance.paper.collectAsState()
    val paperColor = Color(if (night) nightStyle.tone.apply(paper) else paperTone.apply(paper))
    // Around the page — above, below, and under the system bars: paper by day, pure black at night
    // (an OLED screen switches those pixels off).
    val screenColor = if (night) Color.Black else paperColor

    val playing by recitation.playing.collectAsState()
    val paused by recitation.isPaused.collectAsState()
    val error by recitation.error.collectAsState()

    // Wide screens show a two-page spread: the odd page on the right, the even page on the left.
    val spread = container.width >= container.height * 1.1f
    val step = if (spread) 2 else 1
    val current = if (spread && page % 2 == 0) page - 1 else page
    val canNext = current + step <= pageCount
    val canPrev = current - step >= 1

    // A spread shows two pages at their own shape; a single page takes nearly the whole screen, a
    // little paper left above and below (MushafPage opens up the gaps between its lines to fill it
    // rather than stretching any text).
    val pageWidthPx = if (spread) min(container.width / 2f, container.height * PAGE_ASPECT) else container.width.toFloat()
    val pageHeightPx = if (spread) pageWidthPx / PAGE_ASPECT else max(container.height * SINGLE_PAGE_FILL, pageWidthPx / PAGE_ASPECT)
    val pageSize = with(density) { DpSize(pageWidthPx.toDp(), pageHeightPx.toDp()) }
    val travel = pageWidthPx * (if (spread) 1.6f else 1f)   // finger travel for a full turn
    val exclusionBandPx = with(density) { 100.dp.toPx() }

    // The turn handlers below can outlive the composition that made them (the compiler caches
    // function references), so they read the book's position through this live holder — never
    // the values above directly — or every turn would start from the page the book opened on.
    // Where there's room (landscape, a tablet), the āyah and its tafsīr open in a panel beside the
    // book; it stays open as the pages turn, following the reading.
    val roomForPanel = LocalConfiguration.current.screenWidthDp >= 700
    val live by rememberUpdatedState(Spot(current, step, canNext, canPrev, travel, sidePanel = roomForPanel))

    /** Animate the turn from [from] to [target] (1 = done, 0 = fall back), then settle the page. */
    fun finish(target: Float, from: Float) {
        if (turnDir == 0) return
        animating = true
        val dir = turnDir
        val start = live.current
        val by = live.step
        scope.launch {
            progress.snapTo(from)
            manual = false
            progress.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 150f))
            if (target == 1f) {
                page = start + dir * by
                // Reading with the side panel open: it moves on to the new page's first āyah.
                if (live.sidePanel && selected != null) {
                    val shown = start + dir * by
                    sdk.ayahsByPage(shown).firstOrNull()?.let { selected = AyahRef(it.surah, it.number, shown) }
                }
            }
            Log.d("MushafTurn", if (target == 1f) "turned $start -> $page" else "fell back on $start")
            turnDir = 0
            progress.snapTo(0f)
            animating = false
        }
    }

    /** Track the finger. Arabic book: moving right turns forward, moving left turns back. */
    fun follow(dx: Float, grabY: Float) {
        if (animating) return
        val dir = if (dx > 0) 1 else if (dx < 0) -1 else 0
        if (dir == 0 || !(if (dir == 1) live.canNext else live.canPrev)) {
            turnDir = 0
            dragProgress = 0f
            return
        }
        if (turnDir != dir) {
            Log.d("MushafTurn", "drag ${if (dir == 1) "forward" else "back"} from ${live.current} (grabY=${grabY.toInt()})")
            turnDir = dir
            if (!live.sidePanel) selected = null       // a side panel stays, and follows the page
            // Grab near the top and the top corner leads; near the bottom, the bottom corner does.
            tilt = (0.5f - (grabY / container.height).coerceIn(0f, 1f)) * 0.3f
        }
        manual = true
        dragProgress = (abs(dx) / live.travel).coerceIn(0f, 1f)
    }

    /**
     * Let go: finish the turn if it's a third of the way over, or if it was flicked in the turn's
     * direction (velocity in px/s); otherwise let the page fall back.
     */
    fun release(velocityX: Float) {
        if (animating || turnDir == 0) { manual = false; return }
        val flicked = velocityX * turnDir > 900f
        Log.d("MushafTurn", "release at ${"%.2f".format(dragProgress)} velocity=${velocityX.toInt()} flicked=$flicked")
        finish(if (dragProgress > 0.33f || flicked) 1f else 0f, dragProgress)
    }

    fun turn(delta: Int) {
        if (animating || !(if (delta > 0) live.canNext else live.canPrev)) return
        if (!live.sidePanel) selected = null
        tilt = 0.12f
        turnDir = delta
        finish(1f, 0f)
    }

    val followNow by rememberUpdatedState(::follow)
    val releaseNow by rememberUpdatedState(::release)

    // Keep the recited āyah in view — turn the page when recitation moves on, or jump if further —
    // but only while the reader is with it: the page it was reciting was on screen. Opening the
    // book elsewhere while it plays leaves the reader there.
    fun onScreen(p: Int) = if (spread) p == current || p == current + 1 else p == current
    var recitedPage by remember { mutableStateOf<Int?>(null) }
    var following by remember { mutableStateOf(false) }
    LaunchedEffect(playing?.page) {
        val p = playing?.page
        val before = recitedPage
        recitedPage = p
        if (p == null) { following = false; return@LaunchedEffect }
        following = if (before == null) onScreen(p) else onScreen(before) || onScreen(p)
        if (!following || onScreen(p) || animating || turnDir != 0) return@LaunchedEffect
        val nextUnit = if (spread) p == current + 2 || p == current + 3 else p == current + 1
        if (nextUnit) turn(1) else page = p
    }
    // When the panel narrows a spread to one page, keep the page the selected āyah is on (a spread
    // shows the right-hand page alone otherwise).
    LaunchedEffect(selected, spread) {
        val sel = selected ?: return@LaunchedEffect
        if (!spread && sel.page > 0 && sel.page != current && !animating && turnDir == 0) page = sel.page
    }
    // With the side panel open while reciting, it follows the āyah being recited.
    LaunchedEffect(playing?.surah, playing?.ayah) {
        val now = playing ?: return@LaunchedEffect
        if (following && roomForPanel && selected != null && (selected?.surah != now.surah || selected?.ayah != now.ayah)) {
            selected = AyahRef(now.surah, now.ayah, now.page)
        }
    }
    LaunchedEffect(current, night, nightStyle) {
        PageImages.prefetch(context, current, night)
        ReadingPosition.save(context, current)
    }

    // Opened at a ḥizb or juzʾ: the āyah it begins in lights up, then fades.
    var glowing by remember { mutableStateOf(glow != null) }
    val glowAlpha by animateFloatAsState(if (glowing) 1f else 0f, tween(900), label = "glow")
    LaunchedEffect(Unit) { if (glowing) { delay(2200); glowing = false } }

    // Where the page stands in the aḥzāb, for the bar; and a turn into a new quarter or ḥizb says so.
    val place = remember(current) { sdk.divisionOfPage(current) }
    var crossing by remember { mutableStateOf<String?>(null) }
    var lastShown by remember { mutableIntStateOf(current) }
    LaunchedEffect(current) {
        // Whatever happens to this turn's note — shown its time, cut short by another turn, or none
        // to show — it goes: a turn on before it had gone used to leave it on the page for good.
        try {
            val before = lastShown
            lastShown = current
            if (before == current || abs(current - before) > step) return@LaunchedEffect   // opened, or a jump
            val shown = if (spread) current..current + 1 else current..current
            val begun = sdk.divisions().filter { it.page in shown && it.startsQuarter }
            val d = (if (current > before) begun.firstOrNull() else begun.lastOrNull()) ?: return@LaunchedEffect
            crossing = when {
                d.startsHizb && d.hizb % 2 == 1 -> "بداية ${DivisionNames.juz(d.juz)} · ${DivisionNames.hizb(d.hizb)}"
                d.startsHizb -> "بداية ${DivisionNames.hizb(d.hizb)}"
                else -> DivisionNames.place(d)
            }
            delay(2600)
        } finally {
            crossing = null
        }
    }

    val pageMarked = remember(current, bookmarkVersion) { sdk.isBookmarked(current, 0, 0) }
    val pageLabel = if (spread && current + 1 <= pageCount) {
        "صفحة ${numeral(current)}–${numeral(current + 1)}"
    } else {
        "صفحة ${numeral(current)}"
    }

    @Composable
    fun pageOrPaper(n: Int) {
        if (n in 1..pageCount) {
            MushafPage(
                sdk, n, pageSize, selected,
                playing?.let { AyahRef(it.surah, it.ayah, it.page) },
                onSelect = { selected = it },
                onTap = { chrome = !chrome },
                glow = glow, glowAlpha = glowAlpha,
            )
        } else {
            Box(Modifier.requiredSize(pageSize).background(paperColor))
        }
    }

    @Composable
    fun mirrored(content: @Composable () -> Unit) =
        Box(Modifier.graphicsLayer { scaleX = -1f }) { content() }

    // Full-screen reading: the system bars hide with the controls; swiping from an edge or tapping
    // the page brings them back.
    val view = LocalView.current
    DisposableEffect(chrome, night) {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                isAppearanceLightStatusBars = !night
                if (chrome) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {}
    }
    DisposableEffect(Unit) {
        onDispose {
            (view.context as? Activity)?.window?.let {
                WindowCompat.getInsetsController(it, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    LaunchedEffect(Unit) {
        delay(2500)        // show the controls briefly on opening, then give the page the screen
        chrome = false
    }

    // The panel goes on the side chosen in settings; on a phone held upright, a sheet from the bottom.
    val panelSide by Appearance.panelSide.collectAsState()
    val sideRef = selected?.takeIf { roomForPanel }
    val panelWidth = 360.dp
    Ltr {
        Box(Modifier.fillMaxSize().background(screenColor)) {
            // The book takes exactly the room beside the panel.
            val left = if (sideRef != null && panelSide == PanelSide.LEFT) panelWidth else 0.dp
            val right = if (sideRef != null && panelSide == PanelSide.RIGHT) panelWidth else 0.dp
            Box(Modifier.fillMaxSize().padding(start = left, end = right)) {
                Rtl {
                Box(Modifier.fillMaxSize().background(screenColor)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .onSizeChanged { container = it; measured = true }
                            // Keep Android's edge back-gesture off the middle of each side, where a page is
                            // usually grabbed (the system honours up to 200dp per edge).
                            .systemGestureExclusion { coords ->
                                val band = exclusionBandPx
                                val mid = coords.size.height / 2f
                                androidx.compose.ui.geometry.Rect(0f, mid - band, coords.size.width.toFloat(), mid + band)
                            }
                            .pointerInput(Unit) {
                                var dx = 0f
                                var grabY = 0f
                                val velocity = VelocityTracker()
                                detectHorizontalDragGestures(
                                    onDragStart = { dx = 0f; grabY = it.y; velocity.resetTracking() },
                                    onDragEnd = { releaseNow(velocity.calculateVelocity().x) },
                                    onDragCancel = { Log.d("MushafTurn", "drag cancelled"); releaseNow(0f) },
                                ) { change, amount ->
                                    change.consume()
                                    velocity.addPosition(change.uptimeMillis, change.position)
                                    dx += amount
                                    followNow(dx, grabY)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (measured) Ltr {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                val p = if (manual) dragProgress else progress.value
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
                                            Box(Modifier.requiredSize(pageSize).background(paperColor))
                                        }, modifier = Modifier.offset(x = pageSize.width / 2))
                                    } else if (turnDir == -1) {
                                        CurlingLeaf(1f - p, tilt, pageSize, front = { pageOrPaper(current - 1) }, back = {
                                            Box(Modifier.requiredSize(pageSize).background(paperColor))
                                        }, modifier = Modifier.offset(x = pageSize.width / 2))
                                    }
                                }
                            }
                        }
                    }
        
                    // Controls float over the page, so showing them never resizes it.
                    AnimatedVisibility(chrome, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                        TopAppBar(
                            // Clear of the status bar, a camera cutout and rounded corners — also while bars are hidden.
                            windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                            // The page and where it is in the aḥzāb; tap for the aḥzāb, open at this one.
                            title = {
                                Column(Modifier.clickable(enabled = place != null) { place?.let { open(Screen.Ahzab(it.hizb)) } }) {
                                    Text(pageLabel, style = MaterialTheme.typography.titleMedium)
                                    place?.let {
                                        Text("${DivisionNames.juz(it.juz)} · ${DivisionNames.place(it)}",
                                            style = MaterialTheme.typography.labelMedium, color = Palette.muted,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            },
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
                                IconButton(onClick = { open(Screen.Search) }) { Icon(Icons.Filled.Search, "البحث في القرآن") }
                                IconButton(onClick = { Appearance.set(context, if (night) ThemeMode.LIGHT else ThemeMode.DARK) }) {
                                    Icon(if (night) Icons.Filled.LightMode else Icons.Filled.DarkMode, if (night) "الوضع الفاتح" else "الوضع الداكن")
                                }
                                IconButton(onClick = { playerSettings = true }) { Icon(Icons.Filled.Tune, "إعدادات التلاوة") }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.bar),
                        )
                    }
                    // At the top centre: under the bar while it shows; otherwise on the page's top
                    // edge — half in the margin above where there is one, over the border's ornament
                    // and clear of the sūrah's frame and the text — and never under a camera cutout.
                    val cutout = WindowInsets.displayCutout.getTop(density)
                    val noteTop = with(density) {
                        if (chrome) WindowInsets.safeDrawing.getTop(this).toDp() + 72.dp
                        else max((container.height - pageHeightPx) / 2f - 20.dp.toPx(), cutout + 4.dp.toPx()).toDp()
                    }
                    AnimatedVisibility(
                        crossing != null, Modifier.align(Alignment.TopCenter),
                        // Drops in from above, and lifts away.
                        enter = fadeIn(tween(200)) + slideInVertically(Motion.spring()) { -it } + scaleIn(Motion.spring(), initialScale = 0.9f),
                        exit = fadeOut(tween(260)) + slideOutVertically(tween(260)) { -it / 2 },
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50), color = Green.copy(alpha = 0.94f), shadowElevation = 4.dp,
                            modifier = Modifier.padding(top = noteTop),
                        ) {
                            Text(crossing ?: "", color = Gold, style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp))
                        }
                    }
                    AnimatedVisibility(
                        chrome && playing != null, Modifier.align(Alignment.BottomCenter),
                        // Rises from the bottom edge, and sinks back.
                        enter = slideInVertically(Motion.spring()) { it } + fadeIn(tween(160)),
                        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
                    ) {
                        MiniPlayer(sdk, recitation, paused, onOpen = { playerSettings = true })
                    }
                    // While reading (the bars hidden), the player shrinks to a small pill: the reciter
                    // and pause, out of the page's way. A tap on it brings the bars and the player back.
                    AnimatedVisibility(
                        !chrome && playing != null, Modifier.align(Alignment.BottomCenter),
                        enter = scaleIn(Motion.spring(), initialScale = 0.6f, transformOrigin = TransformOrigin(0.5f, 1f)) +
                            fadeIn(tween(160)),
                        exit = scaleOut(tween(180), targetScale = 0.6f, transformOrigin = TransformOrigin(0.5f, 1f)) +
                            fadeOut(tween(160)),
                    ) {
                        MiniPill(recitation, paused, onExpand = { chrome = true })
                    }
                    error?.let { message ->
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            tonalElevation = 4.dp,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).navigationBarsPadding()
                                .clickable { recitation.clearError() },
                        ) { Text(message, Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
                    }
                }
        
                if (playerSettings) {
                    RecitationSheet(
                        sdk, recitation,
                        onStartPage = { sdk.ayahsByPage(current).firstOrNull()?.let { recitation.play(it.surah, it.number) } },
                        onDismiss = { playerSettings = false },
                    )
                }
                }
            }
            if (sideRef != null) {
                SidePanel(
                    sdk, recitation, sideRef, { selected = null }, { selected = null; open(Screen.Downloads) },
                    Modifier.width(panelWidth).fillMaxHeight()
                        .align(if (panelSide == PanelSide.LEFT) Alignment.CenterStart else Alignment.CenterEnd),
                )
            }
        }
    }
    Rtl {
        if (!roomForPanel) {
            selected?.let { ref ->
                AyahSheet(sdk, recitation, ref, onDismiss = { selected = null }, onMoreTafsir = {
                    selected = null
                    open(Screen.Downloads)
                })
            }
        }
    }
}

/** How much of the screen's height a single page takes. */
private const val SINGLE_PAGE_FILL = 0.94f

/**
 * How tall (glyph units) [MushafPage] lays pages out in a book [w]×[h] px — as printed for a spread —
 * worked out ahead, so a first launch can make its page ready before the book is measured.
 */
fun pageUnitsHigh(w: Float, h: Float): Int {
    if (w >= h * 1.1f) return GlyphBox.REF_HEIGHT.toInt()
    val pageHeight = max(h * SINGLE_PAGE_FILL, w / PAGE_ASPECT)
    return floor(GlyphBox.REF_WIDTH * pageHeight / w).toInt().let { if (it < GlyphBox.REF_HEIGHT + 8) GlyphBox.REF_HEIGHT.toInt() else it }
}

/** Where the book stands, as the turn handlers need it. */
private data class Spot(
    val current: Int, val step: Int, val canNext: Boolean, val canPrev: Boolean, val travel: Float,
    val sidePanel: Boolean,
)

/** A small rounded-square control (the player's stop and settings). */
@Composable
internal fun SquareButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    background: Color = Palette.tint,
    tint: Color = Palette.accent,
) {
    Box(
        Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)) }
}

/** The player made small while reading: the reciter and pause, in a green pill; tap it to show the bars. */
@Composable
private fun MiniPill(recitation: RecitationController, paused: Boolean, onExpand: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Green,
        shadowElevation = 6.dp,
        modifier = Modifier.padding(bottom = 18.dp).navigationBarsPadding()
            .clip(RoundedCornerShape(50)).clickable(onClick = onExpand),
    ) {
        Row(Modifier.padding(start = 5.dp, end = 6.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            ReciterAvatar(recitation.shownReciter(), 32.dp)
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = recitation::togglePause, modifier = Modifier.size(34.dp)) {
                Icon(
                    if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    if (paused) "استمرار" else "إيقاف مؤقت", tint = Gold,
                )
            }
        }
    }
}

/** Playback controls along the bottom while reciting; tap it for the recitation settings. */
@Composable
private fun MiniPlayer(sdk: MushafSdk, recitation: RecitationController, paused: Boolean, onOpen: () -> Unit) {
    val playing by recitation.playing.collectAsState()
    val repeatEach by recitation.repeatEach.collectAsState()
    val now = playing ?: return
    val surahName = remember(now.surah) { sdk.surahs().firstOrNull { it.number == now.surah }?.nameArabic ?: "" }
    val reciter = recitation.shownReciter()
    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
    ) {
        Row(
            Modifier.navigationBarsPadding().padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReciterAvatar(reciter, 36.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "سورة $surahName · ${numeral(now.ayah)}", style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    if (repeatEach > 1) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${numeral(now.repeat)}/${numeral(repeatEach)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.accent,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Gold.copy(alpha = 0.35f))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    reciter.nameArabic, style = MaterialTheme.typography.bodySmall, color = Palette.muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            // Two groups: playback (play/pause in a solid circle), then settings and stop as squares.
            Ltr {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SquareButton(Icons.Filled.Close, "إيقاف التلاوة", onClick = recitation::stop)
                    Spacer(Modifier.width(6.dp))
                    SquareButton(Icons.Filled.Tune, "إعدادات التلاوة", onClick = onOpen)
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = recitation::previous, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Filled.SkipPrevious, "الآية السابقة", tint = Palette.ink)
                    }
                    FilledIconButton(
                        onClick = recitation::togglePause,
                        modifier = Modifier.size(42.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Palette.accent,
                            contentColor = if (Palette.isDark) Color(0xFF0F2A20) else Color.White,
                        ),
                    ) {
                        Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (paused) "استمرار" else "إيقاف مؤقت")
                    }
                    IconButton(onClick = recitation::next, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Filled.SkipNext, "الآية التالية", tint = Palette.ink)
                    }
                }
            }
        }
    }
}

/** The tapped āyah: its text, and listen / bookmark / copy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AyahSheet(
    sdk: MushafSdk,
    recitation: RecitationController,
    ref: AyahRef,
    onDismiss: () -> Unit,
    onMoreTafsir: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        AyahDetails(sdk, recitation, ref, onDismiss, onMoreTafsir, Modifier.padding(bottom = 24.dp))
    }
}

/** The āyah and its tafsīr in a panel beside the book (landscape, tablets). */
@Composable
private fun SidePanel(
    sdk: MushafSdk,
    recitation: RecitationController,
    ref: AyahRef,
    onClose: () -> Unit,
    onMoreTafsir: () -> Unit,
    modifier: Modifier,
) {
    Surface(modifier, tonalElevation = 2.dp) {
        Rtl {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "إغلاق") }
                }
                AyahDetails(sdk, recitation, ref, onClose, onMoreTafsir, Modifier.navigationBarsPadding().padding(bottom = 16.dp))
            }
        }
    }
}

/** What's shown for a selected āyah: its text, listen / bookmark / copy, and its tafsīr. */
@Composable
private fun AyahDetails(
    sdk: MushafSdk,
    recitation: RecitationController,
    ref: AyahRef,
    onDismiss: () -> Unit,
    onMoreTafsir: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val warsh = rememberWarshFont()
    val surahName = remember(ref.surah) { sdk.surahs().firstOrNull { it.number == ref.surah }?.nameArabic ?: "" }
    val ayah = remember(ref) { sdk.ayahs(ref.surah).firstOrNull { it.number == ref.ayah } }
    val page = if (ref.page != 0) ref.page else ayah?.page ?: 0
    var marked by remember(ref) { mutableStateOf(sdk.isBookmarked(page, ref.surah, ref.ayah)) }
    run {
        Column(
            modifier.fillMaxWidth().padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("سورة $surahName", style = MaterialTheme.typography.titleLarge)
            Text("الآية ${numeral(ref.ayah)}", color = Palette.muted)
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
            HorizontalDivider()
            TafsirSection(sdk, ref, onMoreTafsir)
        }
    }
}

/**
 * The āyah's tafsīr: the tafāsīr on the device to choose from (the choice is remembered), and the
 * chosen one's text — a passage per Ḥafṣ āyah when this Warsh āyah joins or splits them.
 */
@Composable
private fun TafsirSection(sdk: MushafSdk, ref: AyahRef, onMore: () -> Unit) {
    val context = LocalContext.current
    val installed by TafsirDownloads.installed.collectAsState()
    LaunchedEffect(Unit) { TafsirDownloads.refresh(sdk) }
    val chosen by TafsirChoice.id.collectAsState()
    val available = remember(installed) { sdk.tafsirSources().filter { it.id in installed } }
    val source = available.firstOrNull { it.id == chosen } ?: available.firstOrNull()
    val passages = remember(source?.id, ref) { source?.let { sdk.tafsir(it.id, ref.surah, ref.ayah) }.orEmpty() }

    Text("التفسير", style = MaterialTheme.typography.titleMedium, color = Palette.accent)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        available.forEach { t ->
            FilterChip(
                selected = t.id == source?.id,
                onClick = { TafsirChoice.set(context, t.id) },
                label = { Text(t.nameArabic) },
            )
        }
        AssistChip(onClick = onMore, label = { Text("تفاسير أخرى") }, leadingIcon = { Icon(Icons.Filled.Download, null) })
    }
    if (passages.isEmpty()) {
        Text("لا يوجد تفسير لهذه الآية في هذا الكتاب.", color = Palette.muted, style = MaterialTheme.typography.bodyMedium)
    }
    passages.forEach { p ->
        if (passages.size > 1) {
            Text("الآية ${numeral(p.hafsAyah)} في عدّ حفص", color = Palette.muted, style = MaterialTheme.typography.labelMedium)
        }
        Text(p.text, style = MaterialTheme.typography.bodyLarge, lineHeight = 30.sp, color = Palette.ink)
    }
}
