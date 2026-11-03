package com.mushaf.android.ui

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.domain.DivisionNames
import com.mushaf.shared.domain.Ayah
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val MAX_RESULTS = 300

/**
 * Search the Qur'an: type a word or phrase — vowels and marks don't matter — and every āyah that
 * contains it is listed in muṣḥaf order; tapping one opens the book there with it selected.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(sdk: MushafSdk, open: (Screen) -> Unit, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Ayah>>(emptyList()) }
    var total by remember { mutableIntStateOf(0) }
    val surahNames = remember { sdk.surahs().associate { it.number to it.nameArabic } }
    val warsh = rememberWarshFont()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        delay(250)                                     // wait for typing to pause
        val (hits, count) = withContext(Dispatchers.Default) {
            sdk.search(query, MAX_RESULTS) to sdk.searchCount(query)
        }
        results = hits
        total = count
    }

    Rtl {
        Scaffold(topBar = {
            TopAppBar(
                // Clear of the status bar, a camera cutout and rounded corners — also while bars are hidden.
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } },
                title = {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("ابحث في القرآن") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "مسح") }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                },
            )
        }) { padding ->
            LazyColumn(contentPadding = padding) {
                if (query.isNotBlank()) {
                    item {
                        Text(
                            when {
                                total == 0 -> "لا نتائج"
                                total > results.size -> "${numeral(total)} نتيجة — أول ${numeral(results.size)}"
                                else -> "${numeral(total)} نتيجة"
                            },
                            color = Palette.muted, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
                items(results, key = { "${it.surah}:${it.number}" }) { a ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { open(Screen.Book(a.page, AyahRef(a.surah, a.number, a.page))) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        val place = remember(a.surah, a.number) { sdk.divisionAt(a.surah, a.number)?.let(DivisionNames::place) }
                        Text(
                            listOfNotNull("سورة ${surahNames[a.surah] ?: ""} · الآية ${numeral(a.number)} · صفحة ${numeral(a.page)}", place)
                                .joinToString(" · "),
                            color = Palette.accent, style = MaterialTheme.typography.labelMedium,
                        )
                        Text(
                            a.text, fontFamily = warsh, fontSize = 20.sp, lineHeight = 34.sp,
                            maxLines = 3, overflow = TextOverflow.Ellipsis, color = Palette.ink,
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
