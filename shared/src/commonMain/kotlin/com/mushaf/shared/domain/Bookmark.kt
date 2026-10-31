package com.mushaf.shared.domain

/** A saved place: an āyah (with the page it sits on) or, when [ayah] is 0, a whole page. */
data class Bookmark(
    val id: Long,
    val page: Int,
    val surah: Int,
    val ayah: Int,
) {
    val isPage: Boolean get() = ayah == 0
}
