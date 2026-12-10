package com.rugnath.aibrowser

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

data class HistoryItem(
    val title: String,
    val url: String,
    val favicon: String?
)

object HistoryManager {

    private const val PREF_NAME = "ai_browser_history_prefs"
    private const val KEY_HISTORY = "saved_history_list"

    fun addHistory(context: Context, title: String, url: String, favicon: Bitmap? = null) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return

        val list = getHistoryList(context).toMutableList()
        val cleanTitle = if (title.isBlank()) url else title
        val savedFavicon = favicon?.let(::encodeFavicon)
            ?: list.firstOrNull { it.url == url }?.favicon
        list.removeAll { it.url == url }
        list.add(0, HistoryItem(cleanTitle, url, savedFavicon))
        saveList(context, list)
    }

    fun getHistoryList(context: Context): List<HistoryItem> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val jsonString = prefs.getString(KEY_HISTORY, "[]") ?: "[]"

        val jsonArray = JSONArray(jsonString)
        val list = mutableListOf<HistoryItem>()

        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.getJSONObject(i)
            list.add(
                HistoryItem(
                    obj.getString("title"),
                    obj.getString("url"),
                    obj.optString("favicon").takeIf { it.isNotEmpty() }
                )
            )
        }
        return list
    }

    fun updateFavicon(context: Context, url: String, favicon: Bitmap) {
        val list = getHistoryList(context).toMutableList()
        val index = list.indexOfFirst { it.url == url }
        if (index >= 0) {
            list[index] = list[index].copy(favicon = encodeFavicon(favicon))
            saveList(context, list)
        }
    }

    fun deleteSingleItem(context: Context, url: String) {
        val list = getHistoryList(context).toMutableList()
        if (list.removeAll { it.url == url }) saveList(context, list)
    }

    fun clearAllHistory(context: Context) {
        saveList(context, emptyList())
    }

    private fun encodeFavicon(bitmap: Bitmap): String {
        val size = 64
        val scaledBitmap = if (bitmap.width > size || bitmap.height > size) {
            val scale = minOf(size.toFloat() / bitmap.width, size.toFloat() / bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val output = ByteArrayOutputStream()
        scaledBitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }

    private fun saveList(context: Context, list: List<HistoryItem>) {
        val jsonArray = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("title", item.title)
            obj.put("url", item.url)
            item.favicon?.let { obj.put("favicon", it) }
            jsonArray.put(obj)
        }

        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_HISTORY, jsonArray.toString()).apply()
    }
}