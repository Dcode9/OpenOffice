package com.dcode9.openoffice.data

import androidx.compose.runtime.Immutable
import java.util.Locale

enum class DocumentType(
    val displayName: String,
    val shortLabel: String,
    val extensions: Set<String>,
    val mimeTypes: Set<String>
) {
    PDF(
        displayName = "PDF Document",
        shortLabel = "PDF",
        extensions = setOf("pdf"),
        mimeTypes = setOf("application/pdf")
    ),
    WORD(
        displayName = "Word Document",
        shortLabel = "Word",
        extensions = setOf("docx", "doc", "rtf", "txt"),
        mimeTypes = setOf(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/msword",
            "application/rtf",
            "text/plain"
        )
    ),
    EXCEL(
        displayName = "Excel / Spreadsheet",
        shortLabel = "Excel",
        extensions = setOf("xlsx", "xlsm", "xlsb", "xls", "ods", "csv", "tsv"),
        mimeTypes = setOf(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel",
            "application/vnd.ms-excel.sheet.binary.macroEnabled.12",
            "application/vnd.oasis.opendocument.spreadsheet",
            "text/csv",
            "text/comma-separated-values"
        )
    ),
    POWERPOINT(
        displayName = "PowerPoint Deck",
        shortLabel = "Slides",
        extensions = setOf("pptx", "ppt"),
        mimeTypes = setOf(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.ms-powerpoint"
        )
    );

    companion object {
        val supportedMimeTypes: Array<String> = arrayOf(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/msword",
            "application/rtf",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel",
            "application/vnd.ms-excel.sheet.binary.macroEnabled.12",
            "application/vnd.oasis.opendocument.spreadsheet",
            "text/csv",
            "text/comma-separated-values",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.ms-powerpoint"
        )

        fun detect(fileName: String, mimeType: String? = null): DocumentType? {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (ext.isNotEmpty()) {
                entries.firstOrNull { ext in it.extensions }?.let { return it }
            }
            val cleanMime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()
            if (!cleanMime.isNullOrEmpty()) {
                entries.firstOrNull { cleanMime in it.mimeTypes }?.let { return it }
            }
            return null
        }
    }
}

@Immutable
data class DocumentRecord(
    val uriString: String,
    val displayName: String,
    val type: DocumentType,
    val sizeBytes: Long = 0L,
    val lastOpenedMillis: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val lastPosition: Int = 0,
    val mimeType: String = ""
)

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIdx = 0
    while (value >= 1024.0 && unitIdx < units.lastIndex) {
        value /= 1024.0
        unitIdx++
    }
    return if (unitIdx == 0) "${value.toLong()} B" else String.format(Locale.US, "%.1f %s", value, units[unitIdx])
}

fun formatRelativeTime(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    val diff = (nowMillis - timestampMillis).coerceAtLeast(0L)
    val minutes = diff / 60_000L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days == 1L -> "Yesterday"
        days < 7 -> "${days}d ago"
        else -> "${days / 7}w ago"
    }
}
