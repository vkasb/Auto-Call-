package com.example.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.db.CampaignLogEntity
import com.example.data.db.CampaignWithLogs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExporter {

    private val isoFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun buildCampaignCsv(campaigns: List<CampaignWithLogs>): String {
        val sb = StringBuilder()
        sb.appendLine(
            "CampaignId,CampaignName,Channel,GroupName,CampaignStatus,ContactName,PhoneNumber,AttemptStatus,DurationSec,Notes,Timestamp"
        )
        for (bundle in campaigns) {
            val run = bundle.run
            if (bundle.logs.isEmpty()) {
                sb.appendLine(
                    listOf(
                        run.id.toString(),
                        run.name,
                        run.channel,
                        run.groupName,
                        run.status,
                        "",
                        "",
                        "NO_ATTEMPTS",
                        "0",
                        run.configSummary,
                        isoFormat.format(Date(run.startedAt))
                    ).joinToString(",") { escapeCsv(it) }
                )
            } else {
                for (log: CampaignLogEntity in bundle.logs.sortedBy { it.timestamp }) {
                    sb.appendLine(
                        listOf(
                            run.id.toString(),
                            run.name,
                            log.channel,
                            run.groupName,
                            run.status,
                            log.contactName,
                            log.phoneNumber,
                            log.status,
                            log.durationSec.toString(),
                            log.notes,
                            isoFormat.format(Date(log.timestamp))
                        ).joinToString(",") { escapeCsv(it) }
                    )
                }
            }
        }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') ||
            value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    suspend fun saveToDownloads(
        context: Context,
        fileName: String,
        csvContent: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = if (fileName.endsWith(".csv")) fileName else "$fileName.csv"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create file in Downloads")
                resolver.openOutputStream(uri)?.use { out ->
                    writeUtf8WithBom(out, csvContent)
                } ?: error("Could not open Downloads output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Downloads/$safeName"
            } else {
                val exportsDir = File(context.filesDir, "exports").apply { mkdirs() }
                val target = File(exportsDir, safeName)
                target.outputStream().use { out -> writeUtf8WithBom(out, csvContent) }
                target.absolutePath
            }
        }
    }

    suspend fun writeToUri(
        context: Context,
        uri: Uri,
        csvContent: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                writeUtf8WithBom(out, csvContent)
            } ?: error("Failed to open destination file")
        }
    }

    private fun writeUtf8WithBom(out: OutputStream, content: String) {
        out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        out.write(content.toByteArray(Charsets.UTF_8))
        out.flush()
    }
}
