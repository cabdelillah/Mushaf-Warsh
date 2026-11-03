package com.mushaf.android.ui

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.activity.compose.BackHandler
import com.mushaf.android.data.ReadingPosition
import com.mushaf.android.data.PageImages
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mushaf.android.audio.RecitationController
import com.mushaf.android.data.Appearance
import com.mushaf.android.data.PanelSide
import com.mushaf.android.data.ThemeMode
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.domain.Bookmark
import com.mushaf.shared.domain.DivisionNames
import com.mushaf.shared.domain.Surah
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow

sealed interface Screen {
    data object Home : Screen
    /** The book at [page]; [select] opens an āyah's panel, [glow] lights one up for a moment. */
    data class Book(val page: Int, val select: AyahRef? = null, val glow: AyahRef? = null) : Screen
    data object Bookmarks : Screen
    data object Mutun : Screen
    data class Matn(val category: Int) : Screen
    data object Downloads : Screen
    data object Search : Screen
    data class Ahzab(val hizb: Int) : Screen
}

/** The app: a simple screen stack with the system back gesture. */
@Composable
fun MushafApp(sdk: MushafSdk, recitation: RecitationController, launch: Screen? = null, debugFlip: DebugFlip? = null) {
    val stack = remember { mutableStateListOf<Screen>(Screen.Home).apply { launch?.let { add(it) } } }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val night = Palette.isDark
    var opening by remember { mutableStateOf(false) }
    // The book opens once its page is ready (a moment at most), so the page is simply there.
    val open: (Screen) -> Unit = { screen ->
        if (screen !is Screen.Book) stack.add(screen)
        else if (!opening) {
            opening = true
            scope.launch {
                try { PageImages.prepare(context, screen.page, night) } finally { opening = false; stack.add(screen) }
            }
        }
    }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.size > 1) { back() }

    when (val screen = stack.last()) {
        Screen.Home -> HomeScreen(sdk, recitation, open)
        is Screen.Book -> key(screen) {
            BookScreen(sdk, recitation, screen.page, screen.select, back, open, debugFlip.takeIf { screen == launch }, screen.glow)
        }
        Screen.Bookmarks -> BookmarksScreen(sdk, open, back)
        Screen.Mutun -> MutunScreen(sdk, open, back)
        is Screen.Matn -> MatnScreen(sdk, screen.category, back)
        Screen.Downloads -> DownloadsScreen(sdk, back)
        Screen.Search -> SearchScreen(sdk, open, back)
        is Screen.Ahzab -> AhzabScreen(sdk, screen.hizb, open, back)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Bar(title: String, onBack: (() -> Unit)? = null) {
    TopAppBar(
        // Clear of the status bar, a camera cutout and rounded corners — also while bars are hidden.
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        title = { Text(title) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Green, titleContentColor = Color.White, navigationIconContentColor = Color.White,
        ),
    )
}

@Composable
private fun NavRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label, style = MaterialTheme.typography.titleMedium) },
        leadingContent = { Icon(icon, null, tint = Palette.accent) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** Light, dark, or following the phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceRow() {
    val context = LocalContext.current
    val mode by Appearance.mode.collectAsState()
    val options = listOf(ThemeMode.SYSTEM to "تلقائي", ThemeMode.LIGHT to "فاتح", ThemeMode.DARK to "داكن")
    ListItem(
        headlineContent = { Text("المظهر", style = MaterialTheme.typography.titleMedium) },
        leadingContent = { Icon(Icons.Filled.Contrast, null, tint = Palette.accent) },
        supportingContent = {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                options.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = mode == value,
                        onClick = { Appearance.set(context, value) },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        icon = {},
                    ) { Text(label) }
                }
            }
        },
    )
    // Where the āyah and its tafsīr open beside the book, in landscape and on tablets.
    val side by Appearance.panelSide.collectAsState()
    val sides = listOf(PanelSide.RIGHT to "يمين", PanelSide.LEFT to "يسار")
    ListItem(
        headlineContent = { Text("موضع لوحة الآية والتفسير", style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Text("بجانب المصحف، في الوضع الأفقي وعلى الأجهزة اللوحية", color = Palette.muted) },
        trailingContent = {
            SingleChoiceSegmentedButtonRow {
                sides.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = side == value,
                        onClick = { Appearance.setPanelSide(context, value) },
                        shape = SegmentedButtonDefaults.itemShape(i, sides.size),
                        icon = {},
                    ) { Text(label) }
                }
            }
        },
    )
}

/** The three ways into the book from the index. */
private enum class IndexTab(val label: String) { SURAHS("السور"), AJZA("الأجزاء"), AHZAB("الأحزاب") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(sdk: MushafSdk, recitation: RecitationController, open: (Screen) -> Unit) {
    val context = LocalContext.current
    val surahs = remember { sdk.surahs() }
    var tab by rememberSaveable { mutableStateOf(IndexTab.SURAHS) }
    val divisions = rememberDivisions(sdk)
    val current = rememberCurrentEighth(sdk)
    val openJuz = rememberOpenCards(current, perCard = 16)
    val openHizb = rememberOpenCards(current, perCard = 8)
    Rtl {
        Scaffold(topBar = { Bar("ورش") }) { padding ->
            LazyColumn(contentPadding = padding) {
                // Back in the index by mistake? The way back to the page — or to the recitation.
                item { ContinueCard(sdk, recitation, open) }
                item {
                    NavRow(Icons.AutoMirrored.Filled.MenuBook, "المصحف") { open(Screen.Book(ReadingPosition.page(context))) }
                }
                item { NavRow(Icons.Filled.Search, "البحث في القرآن") { open(Screen.Search) } }
                item { NavRow(Icons.Filled.Bookmarks, "العلامات") { open(Screen.Bookmarks) } }
                item { NavRow(Icons.AutoMirrored.Filled.LibraryBooks, "متون التجويد والقراءات") { open(Screen.Mutun) } }
                item { NavRow(Icons.Filled.Download, "التنزيلات: المصحف والتلاوات والتفاسير") { open(Screen.Downloads) } }
                item { AppearanceRow() }
                item {
                    PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent,
                        contentColor = Palette.accent, modifier = Modifier.padding(top = 8.dp)) {
                        IndexTab.entries.forEach { t ->
                            Tab(selected = tab == t, onClick = { tab = t },
                                text = { Text(t.label, style = MaterialTheme.typography.titleSmall) },
                                unselectedContentColor = Palette.muted)
                        }
                    }
                }
                when (tab) {
                    IndexTab.SURAHS -> surahItems(sdk, surahs, open)
                    IndexTab.AJZA -> divisions?.let { ajzaItems(it, current, openJuz, open) }
                    IndexTab.AHZAB -> divisions?.let { ahzabItems(it, current, openHizb, open) }
                }
            }
        }
    }
}

private fun LazyListScope.surahItems(sdk: MushafSdk, surahs: List<Surah>, open: (Screen) -> Unit) {
    items(surahs, key = { it.number }) { s ->
        ListItem(
            headlineContent = { Text(s.nameArabic, fontSize = 20.sp) },
            leadingContent = { Text(numeral(s.number), color = Palette.muted) },
            // Opens the book at the page this sūrah begins on.
            modifier = Modifier.clickable { open(Screen.Book(sdk.pageForSurah(s.number))) },
        )
        HorizontalDivider()
    }
}

/** Saved āyāt and pages, newest first. Tap to open the book there; the bin removes one. */
@Composable
fun BookmarksScreen(sdk: MushafSdk, open: (Screen) -> Unit, onBack: () -> Unit) {
    var items by remember { mutableStateOf(sdk.bookmarks()) }
    val names = remember { sdk.surahs().associate { it.number to it.nameArabic } }
    Rtl {
        Scaffold(topBar = { Bar("العلامات", onBack) }) { padding ->
            LazyColumn(contentPadding = padding) {
                if (items.isEmpty()) {
                    item {
                        Text(
                            "لا توجد علامات بعد. اضغط على آية ثم «حفظ علامة»، أو على الشريط في أعلى المصحف لحفظ الصفحة.",
                            color = Palette.muted, modifier = Modifier.padding(20.dp),
                        )
                    }
                }
                items(items, key = Bookmark::id) { b ->
                    ListItem(
                        headlineContent = {
                            Text(if (b.isPage) "صفحة ${numeral(b.page)}"
                                 else "سورة ${names[b.surah] ?: ""} · الآية ${numeral(b.ayah)}")
                        },
                        supportingContent = {
                            val place = remember(b.id) {
                                (if (b.isPage) sdk.divisionOfPage(b.page) else sdk.divisionAt(b.surah, b.ayah))
                                    ?.let(DivisionNames::place)
                            }
                            Text(listOfNotNull(if (b.isPage) null else "صفحة ${numeral(b.page)}", place).joinToString(" · "))
                        },
                        leadingContent = {
                            Icon(if (b.isPage) Icons.Filled.Bookmark else Icons.Filled.FormatQuote, null, tint = Palette.accent)
                        },
                        trailingContent = {
                            IconButton(onClick = {
                                sdk.removeBookmark(b.page, b.surah, b.ayah)
                                items = sdk.bookmarks()
                            }) { Icon(Icons.Filled.Delete, "حذف") }
                        },
                        modifier = Modifier.clickable {
                            open(Screen.Book(b.page, if (b.isPage) null else AyahRef(b.surah, b.ayah, b.page)))
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun MutunScreen(sdk: MushafSdk, open: (Screen) -> Unit, onBack: () -> Unit) {
    val mutun = remember { sdk.mutun() }
    Rtl {
        Scaffold(topBar = { Bar("المتون", onBack) }) { padding ->
            LazyColumn(contentPadding = padding) {
                items(mutun, key = { it.category }) { m ->
                    ListItem(
                        headlineContent = { Text(m.title, fontSize = 20.sp) },
                        supportingContent = { Text("${numeral(m.abyatCount)} بيت") },
                        modifier = Modifier.clickable { open(Screen.Matn(m.category)) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

/** A matn as couplets: each bayt's two hemistichs side by side, right to left. */
@Composable
fun MatnScreen(sdk: MushafSdk, category: Int, onBack: () -> Unit) {
    val abyat = remember { sdk.abyat(category) }
    val title = remember { sdk.mutun().firstOrNull { it.category == category }?.title ?: "المتن" }
    Rtl {
        Scaffold(topBar = { Bar(title, onBack) }) { padding ->
            LazyColumn(contentPadding = padding) {
                items(abyat, key = { it.number }) { b ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(b.first, fontSize = 18.sp, modifier = Modifier.weight(1f))
                        Text(b.second, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

/**
 * At the top of the index: while a recitation plays, what's being recited — pause, and back to its
 * page; otherwise the page last read, to carry on from.
 */
@Composable
private fun ContinueCard(sdk: MushafSdk, recitation: RecitationController, open: (Screen) -> Unit) {
    val context = LocalContext.current
    val playing by recitation.playing.collectAsState()
    val paused by recitation.isPaused.collectAsState()
    val now = playing
    val lastPage = remember { ReadingPosition.page(context) }
    val lastPlace = remember(lastPage) { sdk.divisionOfPage(lastPage)?.let(DivisionNames::place) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Green,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clickable { open(Screen.Book(now?.page ?: lastPage)) },
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (now != null) {
                ReciterAvatar(recitation.reciter, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val surah = remember(now.surah) { sdk.surahs().firstOrNull { it.number == now.surah }?.nameArabic ?: "" }
                    Text("سورة $surah · الآية ${numeral(now.ayah)}", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    val place = remember(now.surah, now.ayah) { sdk.divisionAt(now.surah, now.ayah)?.let(DivisionNames::place) }
                    Text(listOfNotNull("العودة إلى المصحف · صفحة ${numeral(now.page)}", place).joinToString(" · "),
                        color = Gold, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = recitation::togglePause) {
                    Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (paused) "استمرار" else "إيقاف مؤقت", tint = Gold)
                }
                Spacer(Modifier.width(4.dp))
                SquareButton(Icons.Filled.Close, "إيقاف التلاوة", onClick = recitation::stop,
                    background = Color.White.copy(alpha = 0.14f), tint = Color.White)
            } else {
                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = Gold)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("متابعة القراءة", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull("صفحة ${numeral(lastPage)}", lastPlace).joinToString(" · "),
                        color = Gold, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
