package com.mushaf.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mushaf.android.data.AudioDownloads
import com.mushaf.android.data.PageImages
import com.mushaf.android.data.Progress
import com.mushaf.android.data.TafsirDownloads
import com.mushaf.shared.MushafSdk

/** Rough download sizes of the reciters whose totals are known (MB). */
private val ReciterSizes = mapOf("husary-warsh" to 1200, "abdulbasit-warsh" to 1900, "koushi-warsh" to 800)

/**
 * What can be kept on the device for reading and listening offline: the muṣḥaf's pages, each
 * reciter's recitation, and the tafāsīr — each with its progress and a download / stop / delete.
 */
@Composable
fun DownloadsScreen(sdk: MushafSdk, onBack: () -> Unit) {
    val context = LocalContext.current
    val pages by PageImages.saved.collectAsState()
    val pagesRunning by PageImages.downloading.collectAsState()
    val audio by AudioDownloads.progress.collectAsState()
    val installed by TafsirDownloads.installed.collectAsState()
    val working by TafsirDownloads.working.collectAsState()
    val failed by TafsirDownloads.failed.collectAsState()
    LaunchedEffect(Unit) {
        PageImages.countSaved(context)
        AudioDownloads.refresh(context, sdk)
        TafsirDownloads.refresh(sdk)
    }

    Rtl {
        Scaffold(topBar = { Bar("التنزيلات", onBack) }) { padding ->
            LazyColumn(contentPadding = padding) {
                item { Section("المصحف") }
                if (PageImages.shipped(context)) item {
                    ListItem(
                        headlineContent = { Text("صفحات المصحف") },
                        supportingContent = { Text("مضمّنة في التطبيق، تُقرأ دون اتصال") },
                        leadingContent = { Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = Palette.accent) },
                    )
                } else item {
                    DownloadRow(
                        title = "صفحات المصحف",
                        detail = "${numeral(pages)} من ${numeral(PageImages.PAGE_COUNT)} صفحة · نحو 240 م.ب",
                        progress = Progress(pages, PageImages.PAGE_COUNT, pagesRunning),
                        leading = { Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = Palette.accent) },
                        onDownload = { PageImages.downloadAll(context) },
                        onStop = PageImages::stopDownload,
                        onDelete = { PageImages.deleteAll(context) },
                    )
                }

                item { Section("التلاوات") }
                items(sdk.reciters(), key = { it.id }) { r ->
                    val p = audio[r.id] ?: Progress(0, 0)
                    val size = ReciterSizes[r.id]?.let { " · نحو ${numeral(it)} م.ب" } ?: ""
                    DownloadRow(
                        title = r.nameArabic,
                        detail = if (p.total == 0) "…" else "${numeral(p.done)} من ${numeral(p.total)} ملف$size",
                        progress = p,
                        leading = { ReciterAvatar(r, 40.dp) },
                        onDownload = { AudioDownloads.start(context, sdk, r.id) },
                        onStop = { AudioDownloads.stop(r.id) },
                        onDelete = { AudioDownloads.delete(context, r.id) },
                    )
                }

                item { Section("التفاسير") }
                items(sdk.tafsirSources(), key = { it.id }) { t ->
                    val has = t.id in installed
                    val busy = t.id in working
                    DownloadRow(
                        title = t.nameArabic,
                        detail = when {
                            t.bundled -> "مضمّن في التطبيق"
                            busy -> "جارٍ التحميل…"
                            has -> "محمّل"
                            else -> "${numeral(((t.sizeBytes + 999_999) / 1_000_000).toInt())} م.ب"
                        },
                        progress = Progress(if (has || t.bundled) 1 else 0, 1, busy),
                        indeterminate = busy,
                        leading = null,
                        onDownload = { TafsirDownloads.download(context, sdk, t.id) },
                        onStop = null,
                        onDelete = if (t.bundled) null else ({ TafsirDownloads.delete(sdk, t.id) }),
                    )
                }
                failed?.let { name ->
                    item {
                        Text("تعذّر تحميل $name — تحقّق من الاتصال وأعد المحاولة.", color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) = Text(
    title, color = Palette.accent, style = MaterialTheme.typography.labelLarge,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
)

/** One thing to keep offline: its progress, and download / stop / delete as they apply. */
@Composable
private fun DownloadRow(
    title: String,
    detail: String,
    progress: Progress,
    leading: (@Composable () -> Unit)?,
    onDownload: () -> Unit,
    onStop: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    indeterminate: Boolean = false,
) {
    ListItem(
        leadingContent = leading,
        headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(detail, color = Palette.muted, style = MaterialTheme.typography.bodySmall)
                if (progress.running && !indeterminate && progress.total > 1) {
                    LinearProgressIndicator(
                        progress = { progress.done / progress.total.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                        color = Palette.accent,
                    )
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    indeterminate -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp, color = Palette.accent)
                    progress.running && onStop != null ->
                        IconButton(onClick = onStop) { Icon(Icons.Filled.Pause, "إيقاف التحميل", tint = Palette.accent) }
                    progress.complete -> Icon(Icons.Filled.CheckCircle, "محمّل", tint = Palette.accent)
                    else -> IconButton(onClick = onDownload) { Icon(Icons.Filled.Download, "تحميل", tint = Palette.accent) }
                }
                if (onDelete != null && progress.done > 0 && !progress.running) {
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "حذف", tint = Palette.muted) }
                }
            }
        },
    )
}
