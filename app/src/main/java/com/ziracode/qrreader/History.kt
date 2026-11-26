package com.ziracode.qrreader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A scanned code, stored only on this phone. */
data class HistoryEntry(val text: String, val time: Long)

/**
 * History of the last scanned codes.
 *
 * It is stored in the app's private preferences:
 * no data ever leaves the phone.
 */
object History {

    private const val PREFS_NAME = "historial" // stored name kept for data compatibility
    private const val KEY = "entradas" // stored key kept for data compatibility
    private const val MAX_ENTRIES = 50

    fun load(context: Context): MutableList<HistoryEntry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY, null) ?: return mutableListOf()
        return try {
            val array = JSONArray(json)
            val list = ArrayList<HistoryEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(HistoryEntry(obj.getString("t"), obj.getLong("f")))
            }
            list
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun save(context: Context, entries: List<HistoryEntry>) {
        val array = JSONArray()
        for (e in entries.take(MAX_ENTRIES)) {
            array.put(JSONObject().put("t", e.text).put("f", e.time))
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, array.toString())
            .apply()
    }

    /** Adds an entry at the very top; if it repeats the last one, refreshes its time. */
    fun add(context: Context, text: String) {
        val list = load(context)
        if (list.isNotEmpty() && list[0].text == text) {
            list[0] = HistoryEntry(text, System.currentTimeMillis())
        } else {
            list.add(0, HistoryEntry(text, System.currentTimeMillis()))
        }
        while (list.size > MAX_ENTRIES) list.removeAt(list.size - 1)
        save(context, list)
    }
}
