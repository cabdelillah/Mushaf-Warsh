package com.mushaf.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.data.DatabaseDriverFactory
import com.mushaf.shared.data.ResourceReader
import com.mushaf.shared.domain.Surah

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val reader = ResourceReader(applicationContext)
        val sdk = MushafSdk(
            DatabaseDriverFactory(applicationContext),
            reader.readText("quran-warsh.txt"),
            reader.readText("quran-surahs.txt"),
            reader.readText("mutun.tsv"),
            reader.readText("glyphs.tsv"),
        )
        setContent {
            MaterialTheme {
                SurahListScreen(sdk.surahs())
            }
        }
    }
}

@Composable
private fun SurahListScreen(surahs: List<Surah>) {
    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(surahs) { s ->
                Text(
                    text = "${s.number}. ${s.nameArabic}  (${s.ayahCount})",
                    fontSize = 22.sp,
                    textAlign = TextAlign.Right,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
