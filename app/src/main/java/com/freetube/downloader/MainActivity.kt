package com.freetube.downloader

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var urlInput: EditText
    private lateinit var probeCard: LinearLayout
    private lateinit var probeText: TextView
    private lateinit var statusBanner: TextView
    private lateinit var downloadsContainer: LinearLayout
    private lateinit var emptyDownloadsText: TextView
    private lateinit var store: DownloadStore
    private lateinit var downloadManager: DownloadManager

    private val executor = Executors.newSingleThreadExecutor()
    private val uiHandler = Handler(Looper.getMainLooper())
    private var lastProbedUrl: String? = null
    private var lastProbeResult: MediaProbeResult? = null
    private var pendingDownloadUrl: String? = null

    private val colorBg = 0xFF0B1220.toInt()
    private val colorCard = 0xFF152033.toInt()
    private val colorInput = 0xFF1E293B.toInt()
    private val colorBlue = 0xFF2563EB.toInt()
    private val colorSlate = 0xFF334155.toInt()
    private val colorGreen = 0xFF10B981.toInt()
    private val colorAmber = 0xFFF59E0B.toInt()
    private val colorRed = 0xFFEF4444.toInt()
    private val colorWhite = 0xFFFFFFFF.toInt()
    private val colorMuted = 0xFFCBD5E1.toInt()
    private val colorSubtle = 0xFF94A3B8.toInt()

    private val pollRunnable = object : Runnable {
        override fun run() {
            refreshDownloadsList()
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = DownloadStore(this)
        downloadManager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

        requestNotificationPermissionIfNeeded()
        setContentView(buildUi())
        refreshDownloadsList()
    }

    override fun onResume() {
        super.onResume()
        uiHandler.removeCallbacks(pollRunnable)
        uiHandler.post(pollRunnable)
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(pollRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_STORAGE) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            val url = pendingDownloadUrl
            pendingDownloadUrl = null
            if (granted && url != null) {
                startDownloadFlow(url)
            } else if (!granted) {
                showMessage("ต้องอนุญาตสิทธิ์จัดเก็บข้อมูลเพื่อบันทึกไฟล์ลงโฟลเดอร์ Downloads")
            }
        }
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(colorBg)
            isFillViewport = true
        }

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(32))
            setBackgroundColor(colorBg)
        }

        // Top Header Row
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val brand = TextView(this).apply {
            text = "FreeTube Downloader"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(colorWhite)
        }
        val subtitle = TextView(this).apply {
            text = "ดาวน์โหลดไฟล์สื่อจากลิงก์โดยตรงที่คุณมีสิทธิ์ใช้งาน"
            textSize = 13f
            setTextColor(colorMuted)
            setPadding(0, dp(4), 0, 0)
        }
        titleCol.addView(brand)
        titleCol.addView(subtitle)

        val legalBtn = makeButton("เงื่อนไข", colorSlate, small = true) {
            showPrivacyAndTermsDialog()
        }

        headerRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(legalBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(8)
        })
        page.addView(headerRow, matchWrap())

        // Input Card
        val inputCard = makeCard().apply {
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        urlInput = EditText(this).apply {
            hint = "วางลิงก์ไฟล์วิดีโอ/เสียง (HTTPS)"
            textSize = 15f
            singleLine = true
            setTextColor(colorWhite)
            setHintTextColor(colorSubtle)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBg(colorInput, 10)
        }
        inputCard.addView(urlInput, matchWrap())

        // Quick helper buttons row (Paste / Clear)
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        val pasteBtn = makeButton("วางลิงก์", colorSlate, small = true) { pasteFromClipboard() }
        val clearBtn = makeButton("ล้าง", colorSlate, small = true) {
            urlInput.setText("")
            lastProbedUrl = null
            lastProbeResult = null
            probeCard.visibility = View.GONE
            statusBanner.text = "พร้อมใช้งาน — บันทึกที่ Downloads/FreeTube"
        }
        quickRow.addView(pasteBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = dp(6)
        })
        quickRow.addView(clearBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(6)
        })
        inputCard.addView(quickRow, matchWrap())

        // Primary action row (Inspect / Download)
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        val inspectBtn = makeButton("ตรวจสอบไฟล์", colorSlate) { inspectCurrentUrl() }
        val downloadBtn = makeButton("ดาวน์โหลด", colorBlue) {
            startDownloadFlow(urlInput.text.toString().trim())
        }
        actionRow.addView(inspectBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = dp(6)
        })
        actionRow.addView(downloadBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f).apply {
            leftMargin = dp(6)
        })
        inputCard.addView(actionRow, matchWrap())

        page.addView(inputCard, matchWrap(topMargin = dp(18)))

        // Probe Result Card (hidden until checked)
        probeCard = makeCard().apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            visibility = View.GONE
        }
        probeText = TextView(this).apply {
            textSize = 13f
            setTextColor(colorMuted)
        }
        probeCard.addView(probeText, matchWrap())
        page.addView(probeCard, matchWrap(topMargin = dp(12)))

        // Status Banner
        statusBanner = TextView(this).apply {
            text = "พร้อมใช้งาน — บันทึกที่ Downloads/FreeTube"
            textSize = 13f
            setTextColor(colorMuted)
            setPadding(dp(4), dp(14), dp(4), dp(6))
        }
        page.addView(statusBanner, matchWrap())

        // Downloads Section Header
        val listHeader = TextView(this).apply {
            text = "รายการดาวน์โหลด"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(colorWhite)
            setPadding(dp(4), dp(14), dp(4), dp(8))
        }
        page.addView(listHeader, matchWrap())

        emptyDownloadsText = TextView(this).apply {
            text = "ยังไม่มีรายการดาวน์โหลด"
            textSize = 13f
            setTextColor(colorSubtle)
            setPadding(dp(4), dp(4), dp(4), dp(12))
        }
        page.addView(emptyDownloadsText, matchWrap())

        downloadsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        page.addView(downloadsContainer, matchWrap())

        // Footer Note
        val note = TextView(this).apply {
            text = "หมายเหตุ: แอปนี้ไม่รองรับการดึงหรือแปลงวิดีโอจาก YouTube โดยตรง ใช้ได้เฉพาะลิงก์ไฟล์สื่อโดยตรงจากแหล่งที่อนุญาตให้ดาวน์โหลด หรือไฟล์ที่คุณเป็นเจ้าของสิทธิ์เท่านั้น"
            textSize = 12f
            setTextColor(colorSubtle)
            setPadding(dp(4), dp(20), dp(4), dp(8))
        }
        page.addView(note, matchWrap())

        scroll.addView(page)
        return scroll
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val pasted = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(this)?.toString()?.trim()
        } else null

        if (!pasted.isNullOrEmpty()) {
            urlInput.setText(pasted)
            urlInput.setSelection(pasted.length)
            showMessage("วางลิงก์แล้ว")
        } else {
            showMessage("ไม่พบข้อความในคลิปบอร์ด")
        }
    }

    private fun inspectCurrentUrl() {
        val raw = urlInput.text.toString().trim()
        val validation = UrlValidator.validate(raw)
        if (!validation.isValid || validation.uri == null) {
            showMessage(validation.errorMessage ?: "ลิงก์ไม่ถูกต้อง")
            return
        }

        statusBanner.text = "กำลังตรวจสอบชนิดไฟล์และขนาด..."
        probeCard.visibility = View.VISIBLE
        probeText.text = "กำลังเชื่อมต่อเซิร์ฟเวอร์..."

        executor.execute {
            val result = MediaInspector.probe(validation.uri)
            uiHandler.post {
                lastProbedUrl = raw
                lastProbeResult = result
                if (result.ok) {
                    val mime = result.mimeType ?: "ไม่ระบุ"
                    val size = MediaInspector.formatBytes(result.contentLength)
                    val fileName = UrlValidator.resolveUniqueFileName(
                        validation.uri,
                        result.suggestedFileName,
                        result.mimeType
                    )
                    val warnLine = result.warningMessage?.let { "\nคำเตือน: $it" } ?: ""
                    probeText.text = "พร้อมดาวน์โหลด\nชื่อไฟล์: $fileName\nชนิดไฟล์: $mime\nขนาด: $size$warnLine"
                    statusBanner.text = "ตรวจสอบลิงก์เรียบร้อย"
                } else {
                    probeText.text = "ตรวจสอบไม่ผ่าน\n${result.errorMessage ?: "เกิดข้อผิดพลาด"}"
                    statusBanner.text = "ไม่สามารถดาวน์โหลดลิงก์นี้ได้"
                }
            }
        }
    }

    private fun startDownloadFlow(rawUrl: String) {
        val validation = UrlValidator.validate(rawUrl)
        if (!validation.isValid || validation.uri == null) {
            showMessage(validation.errorMessage ?: "ลิงก์ไม่ถูกต้อง")
            return
        }

        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownloadUrl = rawUrl
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_STORAGE)
            return
        }

        val cachedProbe = if (lastProbedUrl == rawUrl) lastProbeResult else null
        if (cachedProbe != null && cachedProbe.ok) {
            enqueueDownload(validation.uri, cachedProbe)
            return
        }

        statusBanner.text = "กำลังตรวจสอบลิงก์ก่อนเริ่มดาวน์โหลด..."
        executor.execute {
            val probe = MediaInspector.probe(validation.uri)
            uiHandler.post {
                lastProbedUrl = rawUrl
                lastProbeResult = probe
                if (probe.ok) {
                    enqueueDownload(validation.uri, probe)
                } else {
                    probeCard.visibility = View.VISIBLE
                    probeText.text = "ตรวจสอบไม่ผ่าน\n${probe.errorMessage ?: "เกิดข้อผิดพลาด"}"
                    statusBanner.text = "ยกเลิกการดาวน์โหลดเนื่องจากลิงก์มีข้อผิดพลาด"
                    showMessage(probe.errorMessage ?: "ตรวจสอบลิงก์ไม่ผ่าน")
                }
            }
        }
    }

    private fun enqueueDownload(uri: Uri, probe: MediaProbeResult) {
        val fileName = UrlValidator.resolveUniqueFileName(
            uri,
            probe.suggestedFileName,
            probe.mimeType
        )
        try {
            val request = DownloadManager.Request(uri)
                .setTitle(fileName)
                .setDescription("กำลังดาวน์โหลดไฟล์สื่อที่ได้รับอนุญาต")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    "FreeTube/$fileName"
                )
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)

            if (!probe.mimeType.isNullOrBlank()) {
                request.setMimeType(probe.mimeType)
            }

            val id = downloadManager.enqueue(request)
            store.add(
                DownloadRecord(
                    downloadId = id,
                    url = uri.toString(),
                    fileName = fileName,
                    mimeType = probe.mimeType ?: "application/octet-stream",
                    expectedBytes = probe.contentLength,
                    createdAt = System.currentTimeMillis()
                )
            )
            statusBanner.text = "เริ่มดาวน์โหลด $fileName แล้ว"
            showMessage("เพิ่มลงคิวดาวน์โหลดแล้ว")
            refreshDownloadsList()
        } catch (e: Exception) {
            showMessage("เริ่มดาวน์โหลดไม่สำเร็จ: ${e.localizedMessage ?: "โปรดลองอีกครั้ง"}")
        }
    }

    private fun refreshDownloadsList() {
        val records = store.list()
        downloadsContainer.removeAllViews()
        emptyDownloadsText.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE

        records.forEach { rec ->
            downloadsContainer.addView(buildDownloadRow(rec), matchWrap(bottomMargin = dp(10)))
        }
    }

    private fun buildDownloadRow(rec: DownloadRecord): View {
        var statusCode = -1
        var reasonCode = 0
        var downloadedBytes = 0L
        var totalBytes = rec.expectedBytes

        val query = DownloadManager.Query().setFilterById(rec.downloadId)
        downloadManager.query(query)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                val dlIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)

                if (statusIdx >= 0) statusCode = cursor.getInt(statusIdx)
                if (reasonIdx >= 0) reasonCode = cursor.getInt(reasonIdx)
                if (dlIdx >= 0) downloadedBytes = cursor.getLong(dlIdx)
                if (totalIdx >= 0) {
                    val queriedTotal = cursor.getLong(totalIdx)
                    if (queriedTotal > 0L) totalBytes = queriedTotal
                }
            }
        }

        val percent = if (totalBytes > 0L) {
            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else if (statusCode == DownloadManager.STATUS_SUCCESSFUL) {
            100
        } else {
            0
        }

        val (statusLabel, badgeColor) = when (statusCode) {
            DownloadManager.STATUS_PENDING -> "กำลังรอคิว..." to colorAmber
            DownloadManager.STATUS_RUNNING -> "กำลังดาวน์โหลด ($percent%)" to colorBlue
            DownloadManager.STATUS_PAUSED -> "หยุดชั่วคราว" to colorAmber
            DownloadManager.STATUS_SUCCESSFUL -> "เสร็จสมบูรณ์" to colorGreen
            DownloadManager.STATUS_FAILED -> "ล้มเหลว (${reasonText(reasonCode)})" to colorRed
            else -> "ยกเลิกแล้วหรือไม่พบในระบบ" to colorSubtle
        }

        val card = makeCard().apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val nameView = TextView(this).apply {
            text = rec.fileName
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(colorWhite)
        }
        card.addView(nameView, matchWrap())

        val sizeDetail = if (totalBytes > 0L) {
            "${MediaInspector.formatBytes(downloadedBytes)} / ${MediaInspector.formatBytes(totalBytes)}"
        } else if (downloadedBytes > 0L) {
            MediaInspector.formatBytes(downloadedBytes)
        } else {
            MediaInspector.formatBytes(rec.expectedBytes)
        }

        val metaView = TextView(this).apply {
            text = "$statusLabel  •  $sizeDetail"
            textSize = 12f
            setTextColor(badgeColor)
            setPadding(0, dp(4), 0, dp(6))
        }
        card.addView(metaView, matchWrap())

        if (statusCode == DownloadManager.STATUS_RUNNING ||
            statusCode == DownloadManager.STATUS_PENDING ||
            statusCode == DownloadManager.STATUS_PAUSED
        ) {
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                isIndeterminate = totalBytes <= 0L
                progress = percent
            }
            card.addView(bar, matchWrap(bottomMargin = dp(8)))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        when (statusCode) {
            DownloadManager.STATUS_PENDING,
            DownloadManager.STATUS_RUNNING,
            DownloadManager.STATUS_PAUSED -> {
                val cancelBtn = makeButton("ยกเลิก", colorRed, small = true) {
                    downloadManager.remove(rec.downloadId)
                    showMessage("ยกเลิกการดาวน์โหลดแล้ว")
                    refreshDownloadsList()
                }
                btnRow.addView(cancelBtn)
            }
            DownloadManager.STATUS_SUCCESSFUL -> {
                val openBtn = makeButton("เปิดไฟล์", colorGreen, small = true) {
                    openDownloadedFile(rec)
                }
                val removeBtn = makeButton("ลบรายการ", colorSlate, small = true) {
                    store.remove(rec.downloadId)
                    refreshDownloadsList()
                }
                btnRow.addView(openBtn, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(8) })
                btnRow.addView(removeBtn)
            }
            else -> {
                val retryBtn = makeButton("ลองใหม่", colorBlue, small = true) {
                    store.remove(rec.downloadId)
                    urlInput.setText(rec.url)
                    startDownloadFlow(rec.url)
                }
                val removeBtn = makeButton("ลบรายการ", colorSlate, small = true) {
                    store.remove(rec.downloadId)
                    refreshDownloadsList()
                }
                btnRow.addView(retryBtn, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(8) })
                btnRow.addView(removeBtn)
            }
        }

        card.addView(btnRow, matchWrap(topMargin = dp(4)))
        return card
    }

    private fun openDownloadedFile(rec: DownloadRecord) {
        val fileUri = downloadManager.getUriForDownloadedFile(rec.downloadId)
        if (fileUri == null) {
            showMessage("ไม่พบไฟล์ที่ดาวน์โหลดแล้วในเครื่อง")
            return
        }
        val mime = downloadManager.getMimeTypeForDownloadedFile(rec.downloadId) ?: rec.mimeType
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(fileUri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(intent) }.onFailure {
            showMessage("ไม่พบแอปที่รองรับการเปิดไฟล์ชนิดนี้ (ไฟล์อยู่ใน Downloads/FreeTube)")
        }
    }

    private fun reasonText(reason: Int): String = when (reason) {
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "ข้อมูล HTTP ผิดพลาด"
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "พื้นที่จัดเก็บไม่พอ"
        DownloadManager.ERROR_CANNOT_RESUME -> "ไม่สามารถดาวน์โหลดต่อได้"
        DownloadManager.ERROR_FILE_ERROR -> "เขียนไฟล์ไม่สำเร็จ"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Redirect มากเกินไป"
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "รหัส HTTP ไม่รองรับ"
        else -> "รหัส $reason"
    }

    private fun showPrivacyAndTermsDialog() {
        val msg = listOf(
            "ข้อกำหนดการใช้งาน:",
            "• ใช้สำหรับดาวน์โหลดลิงก์ไฟล์สื่อโดยตรง (Direct HTTP/HTTPS) ที่คุณเป็นเจ้าของสิทธิ์หรือได้รับอนุญาตจากแหล่งที่มาเท่านั้น",
            "• ไม่รองรับการดึงหรือดาวน์โหลดวิดีโอจาก YouTube โดยตรง",
            "",
            "ความเป็นส่วนตัว:",
            "• แอปไม่เก็บข้อมูลส่วนบุคคล ไม่ส่งลิงก์ไปยังเซิร์ฟเวอร์ภายนอก และไม่มีโฆษณา",
            "• ประวัติรายการดาวน์โหลดถูกเก็บไว้ในเครื่องของคุณเท่านั้น และสามารถลบออกได้ทุกเมื่อ"
        ).joinToString("\n")

        AlertDialog.Builder(this)
            .setTitle("เงื่อนไขและความเป็นส่วนตัว")
            .setMessage(msg)
            .setPositiveButton("ตกลง", null)
            .show()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    private fun makeCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBg(colorCard, 14)
    }

    private fun makeButton(
        label: String,
        bgColor: Int,
        small: Boolean = false,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = if (small) 13f else 14f
        setTextColor(colorWhite)
        background = roundedBg(bgColor, 10)
        setPadding(dp(12), dp(if (small) 8 else 11), dp(12), dp(if (small) 8 else 11))
        minHeight = 0
        minimumHeight = 0
        setOnClickListener { onClick() }
    }

    private fun roundedBg(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun matchWrap(topMargin: Int = 0, bottomMargin: Int = 0) =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            this.topMargin = topMargin
            this.bottomMargin = bottomMargin
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    companion object {
        private const val REQ_NOTIF = 1001
        private const val REQ_STORAGE = 1002
    }
}
