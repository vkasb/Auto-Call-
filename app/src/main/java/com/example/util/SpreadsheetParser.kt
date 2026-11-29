package com.example.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import jxl.Workbook
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.math.BigDecimal
import java.util.zip.ZipInputStream

data class ParsedSpreadsheet(
    val fileName: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val suggestedNameCol: Int,
    val suggestedPhoneCol: Int,
    val suggestedNotesCol: Int?
)

object SpreadsheetParser {

    fun parseUri(context: Context, uri: Uri): Result<ParsedSpreadsheet> = runCatching {
        val fileName = getDisplayName(context, uri) ?: "import"
        val lower = fileName.lowercase()
        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()

        val rawRows: List<List<String>> = context.contentResolver.openInputStream(uri)?.use { stream ->
            when {
                lower.endsWith(".xlsx") || mime.contains("spreadsheetml") -> parseXlsx(stream)
                lower.endsWith(".xls") || mime.contains("ms-excel") -> parseXls(stream)
                lower.endsWith(".csv") || mime.contains("csv") || mime.contains("comma-separated") || mime.contains("text/plain") ->
                    parseCsv(stream)
                else -> {
                    // Sniff magic bytes: PK (ZIP -> xlsx), D0 CF 11 E0 (OLE2 -> xls), otherwise CSV
                    val bytes = stream.readBytes()
                    if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
                        parseXlsx(ByteArrayInputStream(bytes))
                    } else if (bytes.size >= 4 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte()) {
                        parseXls(ByteArrayInputStream(bytes))
                    } else {
                        parseCsv(ByteArrayInputStream(bytes))
                    }
                }
            }
        } ?: error("Unable to open selected file")

        val nonEmptyRows = rawRows
            .map { row -> row.map { it.trim() } }
            .filter { row -> row.any { it.isNotEmpty() } }

        require(nonEmptyRows.isNotEmpty()) { "The selected file contains no non-empty rows." }

        val maxCols = nonEmptyRows.maxOf { it.size }.coerceAtLeast(1)
        val normalizedRows = nonEmptyRows.map { row ->
            if (row.size == maxCols) row else row + List(maxCols - row.size) { "" }
        }

        val firstRow = normalizedRows.first()
        val looksLikeHeader = firstRow.any { cell ->
            val c = cell.lowercase()
            c.contains("name") || c.contains("phone") || c.contains("mobile") ||
                c.contains("number") || c.contains("contact") || c.contains("note")
        }

        val headers: List<String>
        val dataRows: List<List<String>>
        if (looksLikeHeader && normalizedRows.size > 1) {
            headers = firstRow.mapIndexed { idx, value -> value.ifBlank { "Column ${idx + 1}" } }
            dataRows = normalizedRows.drop(1)
        } else {
            headers = List(maxCols) { idx -> "Column ${idx + 1}" }
            dataRows = normalizedRows
        }

        val cleanDataRows = dataRows.filter { row -> row.any { it.isNotBlank() } }
        require(cleanDataRows.isNotEmpty()) { "No contact data rows found in file." }

        val suggestedName = detectColumn(headers, listOf("name", "full name", "contact", "customer", "client"))
            ?: 0
        val suggestedPhone = detectColumn(headers, listOf("phone", "mobile", "number", "tel", "cell", "whatsapp"))
            ?: if (maxCols > 1 && suggestedName == 0) 1 else 0
        val suggestedNotes = detectColumn(headers, listOf("note", "notes", "remark", "comment", "tag", "group"))

        ParsedSpreadsheet(
            fileName = fileName,
            headers = headers,
            rows = cleanDataRows,
            suggestedNameCol = suggestedName.coerceIn(0, maxCols - 1),
            suggestedPhoneCol = suggestedPhone.coerceIn(0, maxCols - 1),
            suggestedNotesCol = suggestedNotes?.takeIf { it != suggestedName && it != suggestedPhone }
        )
    }

    private fun detectColumn(headers: List<String>, keywords: List<String>): Int? {
        headers.forEachIndexed { index, header ->
            val h = header.lowercase()
            if (keywords.any { kw -> h.contains(kw) }) return index
        }
        return null
    }

    fun getDisplayName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
    }

    private fun parseCsv(inputStream: InputStream): List<List<String>> {
        val text = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).readText()
            .removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            currentField.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        currentField.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == ',' -> {
                    currentRow.add(currentField.toString())
                    currentField.clear()
                }
                ch == '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    currentRow.add(currentField.toString())
                    currentField.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                ch == '\n' -> {
                    currentRow.add(currentField.toString())
                    currentField.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> currentField.append(ch)
            }
            i++
        }
        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentField.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }

    private fun parseXls(inputStream: InputStream): List<List<String>> {
        val workbook = Workbook.getWorkbook(inputStream)
        return try {
            if (workbook.numberOfSheets == 0) return emptyList()
            val sheet = workbook.getSheet(0)
            val rows = mutableListOf<List<String>>()
            for (r in 0 until sheet.rows) {
                val row = mutableListOf<String>()
                for (c in 0 until sheet.columns) {
                    row.add(sheet.getCell(c, r).contents.orEmpty())
                }
                rows.add(row)
            }
            rows
        } finally {
            workbook.close()
        }
    }

    private fun parseXlsx(inputStream: InputStream): List<List<String>> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheetBytes = entries["xl/worksheets/sheet1.xml"]
            ?: entries.entries.firstOrNull {
                it.key.startsWith("xl/worksheets/") && it.key.endsWith(".xml")
            }?.value
            ?: error("No worksheet found inside .xlsx archive")

        return parseWorksheetXml(sheetBytes, sharedStrings)
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        var insideSi = false
        var insideT = false
        val sb = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            insideSi = true
                            sb.clear()
                        }
                        "t" -> if (insideSi) insideT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideSi && insideT) sb.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> insideT = false
                        "si" -> {
                            strings.add(sb.toString())
                            insideSi = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return strings
    }

    private fun parseWorksheetXml(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")

        var event = parser.eventType
        var currentRowMap: MutableMap<Int, String>? = null
        var currentColIdx = 0
        var currentCellType: String? = null
        var insideV = false
        var insideInlineT = false
        val valueBuilder = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRowMap = mutableMapOf()
                        "c" -> {
                            val ref = parser.getAttributeValue(null, "r")
                            currentColIdx = if (!ref.isNullOrBlank()) {
                                columnLettersToIndex(ref)
                            } else {
                                (currentRowMap?.keys?.maxOrNull() ?: -1) + 1
                            }
                            currentCellType = parser.getAttributeValue(null, "t")
                            valueBuilder.clear()
                        }
                        "v" -> insideV = true
                        "t" -> if (currentCellType == "inlineStr") insideInlineT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideV || insideInlineT) {
                        valueBuilder.append(parser.text)
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> insideV = false
                        "t" -> insideInlineT = false
                        "c" -> {
                            val rawVal = valueBuilder.toString()
                            val resolved = when (currentCellType) {
                                "s" -> rawVal.toIntOrNull()?.let { idx ->
                                    sharedStrings.getOrElse(idx) { "" }
                                }.orEmpty()
                                "inlineStr", "str", "e" -> rawVal
                                "b" -> if (rawVal == "1") "TRUE" else "FALSE"
                                else -> formatNumericCell(rawVal)
                            }
                            if (resolved.isNotEmpty()) {
                                currentRowMap?.put(currentColIdx, resolved)
                            }
                            currentCellType = null
                        }
                        "row" -> {
                            val map = currentRowMap
                            if (map != null && map.isNotEmpty()) {
                                val maxCol = map.keys.maxOrNull() ?: 0
                                val rowList = MutableList(maxCol + 1) { col -> map[col].orEmpty() }
                                rows.add(rowList)
                            }
                            currentRowMap = null
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnLettersToIndex(cellRef: String): Int {
        var result = 0
        for (ch in cellRef) {
            if (ch.isLetter()) {
                result = result * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else {
                break
            }
        }
        return (result - 1).coerceAtLeast(0)
    }

    private fun formatNumericCell(raw: String): String {
        if (raw.isBlank()) return ""
        if (!raw.contains('.') && !raw.contains('E', ignoreCase = true)) return raw
        return runCatching {
            val bd = BigDecimal(raw.trim()).stripTrailingZeros()
            if (bd.scale() <= 0) bd.toPlainString() else raw.trim()
        }.getOrElse { raw.trim() }
    }
}
