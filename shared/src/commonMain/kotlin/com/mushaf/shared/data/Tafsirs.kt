package com.mushaf.shared.data

import app.cash.sqldelight.db.SqlDriver
import com.mushaf.shared.domain.TafsirPassage
import com.mushaf.shared.domain.TafsirSource
import com.mushaf.shared.userdb.UserDb

/**
 * The tafāsīr. DEV-ONLY: al-Muyassar comes from the original app's database, the others from its
 * public bucket — sort out permissions before release (docs/roadmap.md).
 */
object Tafsirs {
    private const val BASE = "https://pub-44e3fd85716c415ea118f69db26b4bf9.r2.dev"
    const val MUYASSAR = "muyassar"

    val all: List<TafsirSource> = listOf(
        TafsirSource(MUYASSAR, "التفسير الميسر", "", 0, bundled = true),
        TafsirSource("eldjalalin", "تفسير الجلالين", "$BASE/eldjalalin.json", 2_370_648),
        TafsirSource("elsaadi", "تفسير السعدي", "$BASE/elsaadi.json", 6_580_945),
        TafsirSource("elbaghawi", "تفسير البغوي", "$BASE/elbaghawi.json", 8_102_748),
        TafsirSource("ibn-katir", "تفسير ابن كثير", "$BASE/ibn-katir.json", 15_699_889),
        TafsirSource("elwasit-litantawi", "التفسير الوسيط لطنطاوي", "$BASE/elwasit-litantawi.json", 19_141_524),
        TafsirSource("kortobi", "تفسير القرطبي", "$BASE/kortobi.json", 20_088_796),
        TafsirSource("eltabari", "تفسير الطبري", "$BASE/eltabari.json", 35_067_291),
    )

    fun byId(id: String): TafsirSource? = all.firstOrNull { it.id == id }
}

/** Tafsīr text in the user database, by Ḥafṣ numbering. */
class TafsirRepository internal constructor(driver: SqlDriver) {
    constructor(driverFactory: DatabaseDriverFactory) : this(driverFactory.createUserDriver())

    private val db = UserDb(driver)
    private val queries = db.tafsirQueries

    /** The tafāsīr on the device. */
    fun installed(): Set<String> = queries.installedSources().executeAsList().toSet()

    fun has(source: String): Boolean = queries.countSource(source).executeAsOne() > 0

    /** Store a tafsīr's entries (replacing any already there); returns how many. */
    fun import(source: String, entries: List<TafsirJson.Entry>): Int {
        db.transaction {
            queries.deleteSource(source)
            entries.forEach { queries.insertTafsir(source, it.surah.toLong(), it.ayah.toLong(), it.text) }
        }
        return entries.size
    }

    fun remove(source: String) = queries.deleteSource(source)

    fun passages(source: String, surah: Int, hafsFrom: Int, hafsTo: Int): List<TafsirPassage> =
        queries.tafsirRange(source, surah.toLong(), hafsFrom.toLong(), hafsTo.toLong()) { ayah, text ->
            TafsirPassage(ayah.toInt(), text)
        }.executeAsList()
}

/**
 * Reads a tafsīr file — a JSON array of flat objects `{"tafsir": "…", "aya": 1, "surah": 1}` —
 * without building a tree, so al-Ṭabarī's 35 MB fits on a phone. Repeated āyāt (some files list
 * a few twice) keep their first entry.
 */
object TafsirJson {
    data class Entry(val surah: Int, val ayah: Int, val text: String)

    fun parse(json: String): List<Entry> {
        val out = ArrayList<Entry>(6300)
        val seen = HashSet<Long>()
        var i = 0
        val n = json.length
        var surah = 0
        var ayah = 0
        var text = ""

        fun skipSpace() { while (i < n && json[i].isWhitespace()) i++ }

        fun string(): String {
            i++                                   // opening quote
            val sb = StringBuilder()
            while (i < n) {
                val c = json[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val e = json[i++]
                        when (e) {
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> {}
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'u' -> { sb.append(json.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }

        fun number(): Int {
            val start = i
            while (i < n && (json[i].isDigit() || json[i] == '-')) i++
            return json.substring(start, i).toIntOrNull() ?: 0
        }

        fun skipValue() {
            when (json[i]) {
                '"' -> string()
                else -> while (i < n && json[i] != ',' && json[i] != '}') i++
            }
        }

        while (i < n) {
            when (json[i]) {
                '{' -> { surah = 0; ayah = 0; text = ""; i++ }
                '}' -> {
                    if (surah > 0 && ayah > 0 && seen.add(surah * 1000L + ayah)) out.add(Entry(surah, ayah, text))
                    i++
                }
                '"' -> {
                    val key = string()
                    skipSpace()
                    if (i < n && json[i] == ':') i++
                    skipSpace()
                    when (key) {
                        "surah" -> surah = number()
                        "aya" -> ayah = number()
                        "tafsir" -> text = if (json[i] == '"') string() else { skipValue(); "" }
                        else -> skipValue()
                    }
                }
                else -> i++
            }
        }
        return out
    }

    /** The bundled al-Muyassar: `sūrah \t āyah \t text` lines, newlines written as `\n`. */
    fun parseTsv(tsv: String): List<Entry> = tsv.lineSequence().mapNotNull { line ->
        val parts = line.split('\t', limit = 3)
        if (parts.size < 3) return@mapNotNull null
        val s = parts[0].toIntOrNull() ?: return@mapNotNull null
        val a = parts[1].toIntOrNull() ?: return@mapNotNull null
        Entry(s, a, parts[2].replace("\\n", "\n"))
    }.filter { it.text.isNotBlank() }.toList()
}
