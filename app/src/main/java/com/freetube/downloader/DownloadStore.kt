package com.freetube.downloader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class DownloadRecord(
    val downloadId: Long,
    val url: String,
    val fileName: String,
    val mimeType: String,
    val expectedBytes: Long,
    val createdAt: Long
)

class DownloadStore(context: Context) {
    private val prefs = context.getSharedPreferences("freetube_downloads", Context.MODE_PRIVATE)
    private val key = "records_json"

    fun list(): MutableList<DownloadRecord> {
        val raw = prefs.getString(key, "[]") ?: "[]"
        val result = mutableListOf<DownloadRecord>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(
                    DownloadRecord(
                        downloadId = obj.getLong("downloadId"),
                        url = obj.getString("url"),
                        fileName = obj.getString("fileName"),
                        mimeType = obj.optString("mimeType", ""),
                        expectedBytes = obj.optLong("expectedBytes", -1L),
                        createdAt = obj.optLong("createdAt", 0L)
                    )
                )
            }
        }
        return result
    }

    fun add(record: DownloadRecord) {
        val items = list()
        items.add(0, record)
        save(items.take(30))
    }

    fun remove(downloadId: Long) {
        val items = list().filterNot { it.downloadId == downloadId }
        save(items)
    }

    private fun save(records: List<DownloadRecord>) {
        val arr = JSONArray()
        records.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("downloadId", rec.downloadId)
                    put("url", rec.url)
                    put("fileName", rec.fileName)
                    put("mimeType", rec.mimeType)
                    put("expectedBytes", rec.expectedBytes)
                    put("createdAt", rec.createdAt)
                }
            )
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}
