package com.example.scheduledutil

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RunLogStore {

    private const val PREFS = "run_logs"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 400
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())

    private val lock = Any()

    fun formatTime(timestampMs: Long): String = timeFormat.format(Date(timestampMs))

    fun append(context: Context, entry: RunLogEntry) {
        synchronized(lock) {
            val list = loadInternal(context).toMutableList()
            list.add(0, entry)
            while (list.size > MAX_ENTRIES) {
                list.removeAt(list.lastIndex)
            }
            saveInternal(context, list)
        }
    }

    fun load(context: Context): List<RunLogEntry> =
        synchronized(lock) { loadInternal(context) }

    fun clear(context: Context) {
        synchronized(lock) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ENTRIES)
                .apply()
        }
    }

    fun exportText(context: Context): String =
        load(context)
            .asReversed()
            .joinToString("\n") { it.lineText() }

    private fun loadInternal(context: Context): List<RunLogEntry> {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    add(RunLogEntry.fromJson(array.getJSONObject(i)))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveInternal(context: Context, list: List<RunLogEntry>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, array.toString())
            .apply()
    }
}
