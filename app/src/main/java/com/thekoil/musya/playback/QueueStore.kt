package com.thekoil.musya.playback

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.thekoil.musya.data.TrackDto

class QueueStore(context: Context) {
    private val prefs = context.getSharedPreferences("musya_playback", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun save(queue: List<TrackDto>, index: Int, positionMs: Long) {
        prefs.edit()
            .putString("queue", gson.toJson(queue))
            .putInt("index", index)
            .putLong("position", positionMs)
            .apply()
    }

    fun load(): SavedQueue {
        val json = prefs.getString("queue", null)
        val type = object : TypeToken<List<TrackDto>>() {}.type
        val queue: List<TrackDto> = try {
            if (json.isNullOrBlank()) emptyList() else gson.fromJson(json, type) ?: emptyList()
        } catch (_: Exception) { emptyList() }
        return SavedQueue(
            queue = queue,
            index = prefs.getInt("index", 0).coerceIn(0, (queue.size - 1).coerceAtLeast(0)),
            positionMs = prefs.getLong("position", 0L).coerceAtLeast(0L)
        )
    }
}

data class SavedQueue(val queue: List<TrackDto>, val index: Int, val positionMs: Long)
