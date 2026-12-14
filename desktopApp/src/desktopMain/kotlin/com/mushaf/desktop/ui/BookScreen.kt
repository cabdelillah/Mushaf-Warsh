package com.mushaf.desktop.ui

import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mushaf.desktop.audio.RecitationController
import com.mushaf.desktop.data.Appearance
import com.mushaf.desktop.data.PageImages
import com.mushaf.desktop.data.ReadingPosition
import com.mushaf.desktop.data.TafsirChoice
import com.mushaf.desktop.data.ThemeMode
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.domain.DivisionNames
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.min

/**
 * The muṣḥaf on the desktop: two pages side by side when the window is wide (the odd page on the
 * right), one when it's narrow. Pages turn the way an Arabic book's do — with ← (on) and → (back),
 * Page Down / Page Up, the mouse wheel, or a click near a page's outer edge — and slide in the
 * direction of the turn. A right-click (or long press) selects an āyah: its text, tafsīr and
 * recitation open beside the book. While reciting, a player sits at the bottom.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BookScreen(
    sdk: MushafSdk,
    recitation: RecitationController,
    startPage: Int,
    startSelection: AyahRef?,
    onBack: () -> Unit,
    open: (Screen) -> Unit,
    glow: AyahRef? = null,
) {
    val pageCount = PageImages.PAGE_COUNT
    var page by rememberSaveable { mutableIntStateOf(startPage.coerceIn(1, pageCount)) }
    var direction by remember { mutableIntStateOf(1) }         // the last turn: 1 on, -1 back
    var selected by remember { mutableStateOf(startSelection) }
    var container by remember { mutableStateOf(IntSize.Zero) }
    var showPlayer by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val playing by recitation.playing.collectAsState()
    val paused by recitation.isPaused.collectAsState()
    val error by recitation.error.collectAsState()
    val mode by Appearance.mode.collectAsState()

    val spread = container.width >= container.height * 1.1f
    val step = if (spread) 2 else 1
    val current = if (spread && page % 2 == 0) page - 1 else page
    // The turning code runs from the mouse handler, which keeps the functions of the composition that
    // made it: it must read the page as it is now, never a copy taken when the book opened, or every
    // drag after the first "turned" from that old page and landed back where the reader already was.
    fun liveStep() = if (container.width >= container.height * 1.1f) 2 else 1
    fun liveCurrent(): Int { val p = page; return if (liveStep() == 2 && p % 2 == 0) p - 1 else p }

    var turnDir by remember { mutableIntStateOf(0) }              // a turn under way: 1 on, -1 back
    val progress = remember { Animatable(0f) }                       // 0…1 through it
    var tilt by remember { mutableFloatStateOf(0.12f) }              // + the top corner leads
    var animating by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }                 // the mouse holds the page
    var dragProgress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    /** Finish the turn from [from] to [target] (1 = turned, 0 = fall back), then settle the page. */
    fun finish(target: Float, from: Float) {
        if (turnDir == 0) return
        animating = true
        val dir = turnDir
        val start = liveCurrent()
        val by = liveStep()
        scope.launch {
            progress.snapTo(from)
            manual = false
            // A click or a key turns the page at a reading pace, easing in and out; a let-go drag
            // springs on from where the mouse left it.
            if (from == 0f && target == 1f) progress.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
            else progress.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 170f))
            if (target == 1f) {
                direction = dir
                page = start + dir * by
            }
            turnDir = 0
            progress.snapTo(0f)
            animating = false
        }
    }

    fun turn(delta: Int) {
        if (animating || turnDir != 0 || liveCurrent() + delta * liveStep() !in 1..pageCount) return
        tilt = 0.12f
        turnDir = delta
        finish(1f, 0f)
    }

    /** The mouse dragging a page: moving right turns on, left turns back, as with a finger on the phone. */
    fun follow(dx: Float, grabY: Float, travel: Float) {
        if (animating) return
        val dir = if (dx > 0) 1 else if (dx < 0) -1 else 0
        if (dir == 0 || liveCurrent() + dir * liveStep() !in 1..pageCount) { turnDir = 0; dragProgress = 0f; return }
        if (turnDir != dir) {
            turnDir = dir
            tilt = (0.5f - (grabY / container.height).coerceIn(0f, 1f)) * 0.3f
        }
        manual = true
        dragProgress = (abs(dx) / travel).coerceIn(0f, 1f)
    }

    LaunchedEffect(current) {
        ReadingPosition.save(current)
    }

    // Keep the recited āyah in view while the reader is with it: the page turns as recitation moves on.
    fun onScreen(p: Int) = if (spread) p == current || p == current + 1 else p == current
    // Opened somewhere else while a recitation plays (a sūrah from the index, a bookmark), the book stays
    // where it was opened: it follows the recitation only once the reader is on the recited page.
    var recitedPage by remember { mutableStateOf(playing?.page) }
    LaunchedEffect(playing?.page) {
        val p = playing?.page
        val before = recitedPage
        recitedPage = p
        if (p == null || onScreen(p)) return@LaunchedEffect
        if (before == null || onScreen(before)) {
            direction = if (p > current) 1 else -1
            page = p
        }
    }

    // Opened at a ḥizb or juzʾ: the āyah it begins in lights up, then fades.
    var glowing by remember { mutableStateOf(glow != null) }
    val glowAlpha by animateFloatAsState(if (glowing) 1f else 0f, tween(900), label = "glow")
    LaunchedEffect(Unit) { if (glowing) { delay(2200); glowing = false } }

    // Where the page stands in the aḥzāb; and a turn into a new quarter or ḥizb says so for a moment.
    val place = remember(current) { sdk.divisionOfPage(current) }
    var crossing by remember { mutableStateOf<String?>(null) }
    var lastShown by remember { mutableIntStateOf(current) }
    LaunchedEffect(current) {
        try {
            val before = lastShown
            lastShown = current
            if (before == current || abs(current - before) > step) return@LaunchedEffect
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

    var marked by remember(current) { mutableStateOf(sdk.isBookmarked(current, 0, 0)) }
    /** Let go of a dragged page: it turns if a third of the way over, else falls back. */
    fun release(velocity: Float) {
        // A fifth of the way over turns it, and so does a flick in the turn's direction (px/s), as on the phone.
        val flicked = velocity * turnDir > 600f
        if (turnDir != 0 && !animating) finish(if (dragProgress > 0.2f || flicked) 1f else 0f, dragProgress) else manual = false
    }

    // The drag handler outlives the composition that made it: it reaches the book through these.
    val followNow by rememberUpdatedState(::follow)
    val releaseNow by rememberUpdatedState(::release)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    var lastWheel by remember { mutableLongStateOf(0L) }        // when the last scroll event came
    var wheelArmed by remember { mutableStateOf(true) }         // a new scroll may turn a page

    val night = Palette.isDark
    val desk = if (night) Color.Black else Color(0xFFEDEBE4)

    Rtl {
        Column(Modifier.fillMaxSize().background(desk)) {
            // The bar: back, the page and its place (to the aḥzāb), recitation, search, bookmark, light/dark.
            Surface(color = Palette.bar, shadowElevation = 2.dp) {
                Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                    Column(Modifier.clickable(enabled = place != null) { place?.let { open(Screen.Ahzab(it.hizb)) } }.padding(horizontal = 8.dp)) {
                        val label = if (spread && current + 1 <= pageCount) "صفحة ${numeral(current)}–${numeral(current + 1)}" else "صفحة ${numeral(current)}"
                        Text("$label / ${numeral(pageCount)}", style = MaterialTheme.typography.titleSmall, color = Palette.ink)
                        place?.let {
                            Text("${DivisionNames.juz(it.juz)} · ${DivisionNames.place(it)}", style = MaterialTheme.typography.labelMedium,
                                color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Ltr {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { turn(1) }, enabled = current + step <= pageCount) { Icon(Icons.Filled.ChevronLeft, "الصفحة التالية") }
                            IconButton(onClick = { turn(-1) }, enabled = current - step >= 1) { Icon(Icons.Filled.ChevronRight, "الصفحة السابقة") }
                        }
                    }
                    if (playing == null) {
                        IconButton(onClick = { listenToPage(sdk, recitation, current) }) { Icon(Icons.Filled.PlayArrow, "استمع من أول الصفحة") }
                    }
                    IconButton(onClick = { showPlayer = true }) { Icon(Icons.Filled.Tune, "إعدادات التلاوة") }
                    IconButton(onClick = { open(Screen.Search) }) { Icon(Icons.Filled.Search, "البحث في القرآن") }
                    IconButton(onClick = { marked = sdk.toggleBookmark(current, 0, 0) }) {
                        Icon(if (marked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, if (marked) "إزالة علامة الصفحة" else "علامة على هذه الصفحة")
                    }
                    IconButton(onClick = { Appearance.set(if (night) ThemeMode.LIGHT else ThemeMode.DARK) }) {
                        Icon(if (night) Icons.Filled.LightMode else Icons.Filled.DarkMode, if (night) "الوضع الفاتح" else "الوضع الداكن")
                    }
                }
            }

            Row(Modifier.weight(1f).fillMaxWidth()) {
                // The selected āyah, beside the book.
                AnimatedVisibility(selected != null, enter = fadeIn() + slideInHorizontally { it / 3 }, exit = fadeOut()) {
                    selected?.let { ref ->
                        AyahPanel(sdk, recitation, ref, onClose = { selected = null }, modifier = Modifier.width(380.dp).fillMaxHeight())
                    }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clipToBounds()
                        .onSizeChanged { container = it }
                        .pointerInput(Unit) {
                            var dx = 0f
                            var grabY = 0f
                            val velocity = VelocityTracker()
                            detectHorizontalDragGestures(
                                onDragStart = { dx = 0f; grabY = it.y; velocity.resetTracking() },
                                onDragEnd = { releaseNow(velocity.calculateVelocity().x) },
                                onDragCancel = { releaseNow(0f) },
                            ) { change, amount ->
                                change.consume()
                                velocity.addPosition(change.uptimeMillis, change.position)
                                dx += amount
                                followNow(dx, grabY, size.width * (if (size.width >= size.height * 1.1f) 0.6f else 1f))
                            }
                        }
                        .focusRequester(focus)
                        .focusable()
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionLeft, Key.PageDown, Key.DirectionDown, Key.Spacebar -> { turn(1); true }
                                Key.DirectionRight, Key.PageUp, Key.DirectionUp -> { turn(-1); true }
                                Key.Escape -> { if (selected != null) selected = null else onBack(); true }
                                else -> false
                            }
                        }
                        // One scroll — a notch of the wheel, a flick on a trackpad — turns one page. A trackpad
                        // keeps sending events after the fingers lift, and bounces back the other way at the
                        // end: everything after the turn is ignored until the scrolling has stopped for a
                        // moment, else the page turned straight back. Sideways swipes are left alone.
                        .onPointerEvent(PointerEventType.Scroll) { e ->
                            val delta = e.changes.first().scrollDelta
                            val now = System.currentTimeMillis()
                            if (now - lastWheel > 300) wheelArmed = true
                            lastWheel = now
                            if (wheelArmed && abs(delta.y) > 0.3f && abs(delta.y) >= abs(delta.x)) {
                                wheelArmed = false
                                turn(if (delta.y > 0) 1 else -1)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (container.width > 0) {
                        val pageSize = with(density) { pageBox(container, spread).let { DpSize(it.width.toDp(), it.height.toDp()) } }
                        LaunchedEffect(current, pageSize, night) {
                            val tone = if (night) Appearance.night.value.tone else null
                            PageImages.prefetch(current, pageUnitsHigh(pageSize.width.value, pageSize.height.value), tone)
                        }
                        // The pages beneath, and the leaf turning over them: a curl, as on the phone.
                        Ltr {
                            Box(contentAlignment = Alignment.Center) {
                                val p = if (manual) dragProgress else progress.value
                                @Composable
                                fun page(n: Int) {
                                    if (n in 1..pageCount) {
                                        MushafPage(sdk, n, pageSize, selected, playing?.let { AyahRef(it.surah, it.ayah, it.page) },
                                            onSelect = { selected = it }, glow = glow, glowAlpha = glowAlpha)
                                    } else {
                                        Box(Modifier.size(pageSize).background(desk))
                                    }
                                }
                                if (spread) {
                                    // During a turn, the slot the leaf lifts off already shows what lies beneath.
                                    Row {
                                        page(if (turnDir == 1) current + 3 else current + 1)
                                        page(if (turnDir == -1) current - 2 else current)
                                    }
                                    Box(Modifier.size(40.dp, pageSize.height).background(
                                        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.14f), Color.Transparent)),
                                    ))
                                    if (turnDir == 1) {
                                        // On: the left page curls up and over the spine onto the right.
                                        CurlingLeaf(p, tilt, pageSize, front = { page(current + 1) }, back = { page(current + 2) })
                                    } else if (turnDir == -1) {
                                        // Back: the right page over the spine onto the left — the forward curl in a mirror.
                                        CurlingLeaf(p, tilt, pageSize,
                                            front = { Mirrored { page(current) } }, back = { Mirrored { page(current - 1) } },
                                            modifier = Modifier.graphicsLayer { scaleX = -1f })
                                    }
                                } else {
                                    // One page, bound on its right edge like an Arabic book.
                                    page(if (turnDir == 1) current + 1 else current)
                                    val paperBack: @Composable () -> Unit = { Box(Modifier.size(pageSize).background(desk)) }
                                    if (turnDir == 1) {
                                        CurlingLeaf(p, tilt, pageSize, front = { page(current) }, back = paperBack, modifier = Modifier.offset(x = pageSize.width / 2))
                                    } else if (turnDir == -1) {
                                        CurlingLeaf(1f - p, tilt, pageSize, front = { page(current - 1) }, back = paperBack, modifier = Modifier.offset(x = pageSize.width / 2))
                                    }
                                }
                            }
                        }
                        // A click near a page's outer edge turns it: the left edge on, the right edge back.
                        Ltr {
                            Row(Modifier.fillMaxSize()) {
                                Box(Modifier.fillMaxHeight().width(56.dp).clickable(interactionSource = null, indication = null) { turn(1) })
                                Spacer(Modifier.weight(1f))
                                Box(Modifier.fillMaxHeight().width(56.dp).clickable(interactionSource = null, indication = null) { turn(-1) })
                            }
                        }
                    }

                    // Turning into a new juzʾ, ḥizb or quarter: a note at the top, for a moment.
                    androidx.compose.animation.AnimatedVisibility(
                        crossing != null, Modifier.align(Alignment.TopCenter),
                        enter = fadeIn(tween(200)) + slideInVertically(Motion.spring()) { -it } + scaleIn(Motion.spring(), initialScale = 0.9f),
                        exit = fadeOut(tween(260)) + slideOutVertically(tween(260)) { -it / 2 },
                    ) {
                        Surface(shape = RoundedCornerShape(50), color = Green.copy(alpha = 0.94f), shadowElevation = 4.dp,
                            modifier = Modifier.padding(top = 10.dp)) {
                            Text(crossing ?: "", color = Gold, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp))
                        }
                    }
                    error?.let { message ->
                        Surface(shape = RoundedCornerShape(50), color = Palette.sheet, shadowElevation = 4.dp,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).clickable { recitation.clearError() }) {
                            Text(message, color = Palette.ink, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        }
                    }
                }
            }

            // While reciting: what, and its controls.
            AnimatedVisibility(playing != null, enter = slideInVertically(Motion.spring()) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                playing?.let { now -> MiniPlayer(recitation, now, paused, onSettings = { showPlayer = true }) }
            }
        }
        if (showPlayer) {
            RecitationSheet(sdk, recitation, onStartPage = { listenToPage(sdk, recitation, current) }, onDismiss = { showPlayer = false })
        }
    }
}

/** A small square button, tinted: the player's stop and the like. */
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
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = tint, modifier = Modifier.size(18.dp)) }
}

/** The box a page is drawn in: two side by side in a wide window, else one, a little short of the height. */
private fun pageBox(container: IntSize, spread: Boolean): androidx.compose.ui.geometry.Size {
    val w = container.width.toFloat()
    val h = container.height.toFloat() * 0.97f
    return if (spread) {
        val pw = min(w / 2 - 8, h * PAGE_ASPECT)
        androidx.compose.ui.geometry.Size(pw, pw / PAGE_ASPECT)
    } else if (w / h < PAGE_ASPECT) {
        androidx.compose.ui.geometry.Size(w, h)             // a narrow window: the lines open up to fill it
    } else {
        androidx.compose.ui.geometry.Size(h * PAGE_ASPECT, h)
    }
}

/** Recite from the first āyah of [page]. */
private fun listenToPage(sdk: MushafSdk, recitation: RecitationController, page: Int) {
    sdk.ayahsByPage(page).firstOrNull()?.let { recitation.play(it.surah, it.number) }
}

/** What's reciting, at the bottom: the reciter, the āyah, and the controls (⏮ ⏸ ⏭ ⏹ in that order). */
@Composable
private fun MiniPlayer(recitation: RecitationController, now: RecitationController.Playing, paused: Boolean, onSettings: () -> Unit) {
    val reciter = recitation.shownReciter()
    Surface(color = Palette.sheet, shadowElevation = 6.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ReciterAvatar(reciter, 36.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(recitation.describe(now), style = MaterialTheme.typography.bodyMedium, color = Palette.ink)
                Text(reciter.nameArabic, style = MaterialTheme.typography.bodySmall, color = Palette.muted)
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
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Tune, "إعدادات التلاوة") }
        }
    }
}

/** The selected āyah: its text, recitation from it, a bookmark, a copy, and its tafsīr. */
@Composable
private fun AyahPanel(sdk: MushafSdk, recitation: RecitationController, ref: AyahRef, onClose: () -> Unit, modifier: Modifier) {
    val warsh = rememberWarshFont()
    val clipboard = LocalClipboardManager.current
    val surahName = remember(ref.surah) { sdk.surahs().firstOrNull { it.number == ref.surah }?.nameArabic ?: "" }
    val ayah = remember(ref) { sdk.ayahs(ref.surah).firstOrNull { it.number == ref.ayah } }
    val page = ayah?.page ?: ref.page
    var marked by remember(ref) { mutableStateOf(sdk.isBookmarked(page, ref.surah, ref.ayah)) }
    val chosen by TafsirChoice.id.collectAsState()
    val available = remember { sdk.installedTafsirs().let { ids -> sdk.tafsirSources().filter { it.id in ids } } }
    val source = available.firstOrNull { it.id == chosen } ?: available.firstOrNull()
    val passages = remember(source?.id, ref) { source?.let { sdk.tafsir(it.id, ref.surah, ref.ayah) }.orEmpty() }

    Surface(modifier, color = Palette.sheet, shadowElevation = 4.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("سورة $surahName", style = MaterialTheme.typography.titleLarge, color = Palette.ink)
                    Text("الآية ${numeral(ref.ayah)}", color = Palette.muted)
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "إغلاق") }
            }
            HorizontalDivider()
            Text(ayah?.text ?: "", fontFamily = warsh, fontSize = 24.sp, lineHeight = 44.sp, color = Palette.ink)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { recitation.play(ref.surah, ref.ayah) }) {
                    Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("استمع من هنا")
                }
                OutlinedButton(onClick = { marked = sdk.toggleBookmark(page, ref.surah, ref.ayah) }) {
                    Icon(if (marked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null)
                }
                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(ayah?.text ?: "")) }) {
                    Icon(Icons.Filled.ContentCopy, null)
                }
            }
            HorizontalDivider()
            Text("التفسير", style = MaterialTheme.typography.titleMedium, color = Palette.accent)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                available.forEach { t ->
                    FilterChip(selected = t.id == source?.id, onClick = { TafsirChoice.set(t.id) }, label = { Text(t.nameArabic) })
                }
            }
            if (passages.isEmpty()) Text("لا يوجد تفسير لهذه الآية في هذا الكتاب.", color = Palette.muted)
            passages.forEach { p ->
                if (passages.size > 1) Text("الآية ${numeral(p.hafsAyah)} في عدّ حفص", color = Palette.muted, style = MaterialTheme.typography.labelMedium)
                Text(p.text, style = MaterialTheme.typography.bodyLarge, lineHeight = 30.sp, color = Palette.ink)
            }
        }
    }
}
