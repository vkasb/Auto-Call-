package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.util.PhoneNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class WhatsAppAttachment(
    val displayName: String,
    val localFile: File,
    val mimeType: String
)

object WhatsAppLauncher {

    suspend fun copyAttachmentToAppStorage(
        context: Context,
        uri: Uri
    ): Result<WhatsAppAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val name = queryDisplayName(context, uri) ?: "attachment_${System.currentTimeMillis()}"
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            val dir = File(context.filesDir, "attachments").apply { mkdirs() }
            val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val dest = File(dir, "${System.currentTimeMillis()}_$safeName")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Unable to read selected attachment")
            WhatsAppAttachment(
                displayName = name,
                localFile = dest,
                mimeType = mime
            )
        }
    }

    fun launchWhatsAppSend(
        context: Context,
        phoneNormalized: String,
        messageText: String,
        attachment: WhatsAppAttachment?,
        targetPackage: String? // "com.whatsapp", "com.whatsapp.w4b", or null for chooser
    ): Result<Unit> = runCatching {
        val digits = PhoneNormalizer.toWhatsAppDigits(phoneNormalized)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = attachment?.mimeType ?: "text/plain"
            putExtra(Intent.EXTRA_TEXT, messageText)
            if (digits.isNotEmpty()) {
                putExtra("jid", "$digits@s.whatsapp.net")
            }
            if (attachment != null && attachment.localFile.exists()) {
                val contentUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    attachment.localFile
                )
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val pm = context.packageManager
        if (!targetPackage.isNullOrBlank() && sendIntent.resolveActivity(pm) != null) {
            context.startActivity(sendIntent)
        } else {
            // Fall back to system chooser if requested package isn't installed or didn't resolve
            val chooser = Intent.createChooser(
                Intent(sendIntent).apply { setPackage(null) },
                "Send via WhatsApp"
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
    }
}
