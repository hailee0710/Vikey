package app.vikey.ime

import android.content.SharedPreferences

/** The clipboard layer's items: what the keyboard last read from the system clipboard, newest first. Stored as one
 *  string with a unit-separator between items, so a copied text keeps its own newlines. */
object ClipboardHistory {
    const val KEY = "ClipboardHistory"
    private const val SEP = "\u001F"
    private const val MAX = 50

    fun load(p: SharedPreferences): MutableList<String> =
        (p.getString(KEY, "") ?: "").split(SEP).filter { it.isNotEmpty() }.toMutableList()

    /** A new copy: it moves to the front, and the oldest fall off past MAX. */
    fun add(p: SharedPreferences, text: String) {
        if (text.isBlank()) return
        val list = load(p)
        list.remove(text)
        list.add(0, text)
        while (list.size > MAX) list.removeAt(list.size - 1)
        save(p, list)
    }

    fun remove(p: SharedPreferences, text: String) {
        val list = load(p); list.remove(text); save(p, list)
    }

    fun clear(p: SharedPreferences) { save(p, mutableListOf()) }

    private fun save(p: SharedPreferences, list: List<String>) {
        p.edit().putString(KEY, list.joinToString(SEP)).apply()
    }
}
