package org.leanbitlab.files2.ui.state

import android.content.SharedPreferences

/** How long a trashed item is kept before it is deleted for good. */
enum class TrashRetention(val days: Int, val label: String, val glyph: String) {
    WEEK(7, "7 DAYS", "7D"),
    MONTH(30, "30 DAYS", "30D"),
    TWO_MONTHS(60, "2 MONTHS", "2M"),
    ;

    val millis: Long get() = days * 86_400_000L

    companion object {
        val DEFAULT = MONTH
        const val PREF_KEY = "trash_retention"

        fun read(prefs: SharedPreferences?): TrashRetention =
            entries.firstOrNull { it.name == prefs?.getString(PREF_KEY, null) } ?: DEFAULT
    }
}
