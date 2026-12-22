package com.freetube.downloader

import android.net.Uri
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class MediaProbeResult(
    val ok: Boolean,
    val httpCode: Int = 0,
    val mimeType: String? = null,
    val contentLength: Long = -1L,
    val suggestedFileName: String? = null,
    val warningMessage: String? = null,
    val errorMessage: String? = null
)

object MediaInspector {
    fun probe(uri: Uri): MediaProbeResult {
        if (uri.scheme.equals("http", ignoreCase = true)) {
            return MediaProbeResult(
                ok = true,
                warningMessage = "ลิงก์ HTTP ไม่เข้ารหัส ระบบข้ามการตรวจล่วงหน้า (แนะนำให้ใช้ HTTPS)"
            )
        }

        var conn: HttpURLConnection? = null
        return try {
            val url = URL(uri.toString())
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "FreeTubeDownloader/1.1 (Android)")
            }

            val code = conn.responseCode
            val mime = conn.contentType?.substringBefore(';')?.trim()
            val length = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
            val fileName = parseContentDisposition(conn.getHeaderField("Content-Disposition"))

            when {
                code in 200..299 -> {
                    val htmlWarning = if (mime?.lowercase(Locale.ROOT)?.startsWith("text/html") == true) {
                        "ลิงก์นี้เป็นหน้าเว็บ HTML ไม่ใช่ไฟล์สื่อโดยตรง อาจไม่สามารถเปิดเล่นเป็นวิดีโอได้"
                    } else {
                        null
                    }
                    MediaProbeResult(
                        ok = true,
                        httpCode = code,
                        mimeType = mime,
                        contentLength = length,
                        suggestedFileName = fileName,
                        warningMessage = htmlWarning
                    )
                }
                code == 405 || code == 501 -> {
                    MediaProbeResult(
                        ok = true,
                        httpCode = code,
                        warningMessage = "เซิร์ฟเวอร์ไม่รองรับการตรวจล่วงหน้า (HTTP $code) แต่ยังลองดาวน์โหลดได้"
                    )
                }
                else -> {
                    MediaProbeResult(
                        ok = false,
                        httpCode = code,
                        errorMessage = "เซิร์ฟเวอร์ตอบกลับข้อผิดพลาด HTTP $code"
                    )
                }
            }
        } catch (e: IOException) {
            MediaProbeResult(
                ok = false,
                errorMessage = "เชื่อมต่อตรวจสอบลิงก์ไม่สำเร็จ: ${e.localizedMessage ?: "โปรดตรวจสอบอินเทอร์เน็ต"}"
            )
        } catch (e: Exception) {
            MediaProbeResult(
                ok = false,
                errorMessage = "ไม่สามารถตรวจสอบลิงก์ได้: ${e.localizedMessage ?: "ข้อผิดพลาดไม่ทราบสาเหตุ"}"
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val match = Regex("filename\\*?=(?:UTF-8''|\")?([^\";\\r\\n]+)", RegexOption.IGNORE_CASE)
            .find(header)
        return match?.groupValues?.getOrNull(1)?.trim()
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "ไม่ทราบขนาด"
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024.0 && idx < units.lastIndex) {
            value /= 1024.0
            idx++
        }
        return String.format(Locale.US, "%.1f %s", value, units[idx])
    }
}
