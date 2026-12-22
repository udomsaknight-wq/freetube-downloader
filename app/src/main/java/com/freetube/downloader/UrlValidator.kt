package com.freetube.downloader

import android.net.Uri
import android.os.Environment
import java.io.File
import java.util.Locale

data class UrlValidationResult(
    val isValid: Boolean,
    val uri: Uri? = null,
    val errorMessage: String? = null
)

object UrlValidator {
    private val blockedHosts = setOf(
        "youtube.com",
        "youtu.be",
        "youtube-nocookie.com",
        "googlevideo.com"
    )

    fun validate(rawInput: String): UrlValidationResult {
        val raw = rawInput.trim()
        if (raw.isEmpty()) {
            return UrlValidationResult(false, errorMessage = "กรุณาวางลิงก์ไฟล์สื่อก่อนดำเนินการ")
        }

        val uri = runCatching { Uri.parse(raw) }.getOrNull()
        val scheme = uri?.scheme?.lowercase(Locale.ROOT)
        val host = uri?.host?.lowercase(Locale.ROOT)

        if (uri == null || (scheme != "https" && scheme != "http") || host.isNullOrBlank()) {
            return UrlValidationResult(false, errorMessage = "กรุณาใส่ลิงก์ HTTPS/HTTP ที่ถูกต้อง")
        }

        val isBlocked = blockedHosts.any { blocked ->
            host == blocked || host.endsWith(".$blocked")
        }
        if (isBlocked) {
            return UrlValidationResult(
                false,
                errorMessage = "ลิงก์ YouTube ต้องใช้ช่องทางออฟไลน์ที่ YouTube อนุญาตเท่านั้น"
            )
        }

        return UrlValidationResult(true, uri = uri)
    }

    fun resolveUniqueFileName(
        uri: Uri,
        suggestedName: String? = null,
        mimeType: String? = null
    ): String {
        val rawName = suggestedName
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }

        val cleaned = rawName
            ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
            ?.trim('_')
            ?.takeIf { it.isNotEmpty() }

        val defaultExt = extensionFromMime(mimeType)
        val baseWithExt = when {
            cleaned != null && cleaned.contains('.') -> cleaned
            cleaned != null -> "$cleaned.$defaultExt"
            else -> "media_${System.currentTimeMillis()}.$defaultExt"
        }

        val dotIndex = baseWithExt.lastIndexOf('.')
        val stem = if (dotIndex > 0) baseWithExt.substring(0, dotIndex) else baseWithExt
        val ext = if (dotIndex > 0) baseWithExt.substring(dotIndex) else ""

        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "FreeTube"
        )
        var candidate = "$stem$ext"
        var counter = 1
        while (File(dir, candidate).exists() && counter < 1000) {
            candidate = "${stem}_${counter}$ext"
            counter++
        }
        return candidate
    }

    private fun extensionFromMime(mimeType: String?): String {
        val clean = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) ?: return "mp4"
        return when (clean) {
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/x-matroska" -> "mkv"
            "audio/mpeg" -> "mp3"
            "audio/mp4", "audio/aac" -> "m4a"
            "audio/ogg" -> "ogg"
            "audio/wav", "audio/x-wav" -> "wav"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "application/pdf" -> "pdf"
            else -> "mp4"
        }
    }
}
