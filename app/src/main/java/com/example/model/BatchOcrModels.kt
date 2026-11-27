package com.example.model

import androidx.compose.runtime.Immutable

enum class BatchOcrQuality(
    val label: String,
    val subtitle: String,
    val targetWidthPx: Int
) {
    FAST("Fast", "1200 px • Quick scans", 1200),
    BALANCED("Balanced", "1550 px • Recommended", 1550),
    HIGH("High Detail", "2000 px • Small print", 2000)
}

enum class BatchOcrPdfSaveMode(
    val label: String,
    val subtitle: String
) {
    SAVE_SEARCHABLE_COPY("Searchable Copy", "Keeps original untouched (*_ocr.pdf)"),
    UPDATE_IN_PLACE("Update Original", "Embeds invisible text directly in PDF")
}

@Immutable
data class BatchOcrOptions(
    val embedSearchableLayer: Boolean = true,
    val saveMode: BatchOcrPdfSaveMode = BatchOcrPdfSaveMode.SAVE_SEARCHABLE_COPY,
    val quality: BatchOcrQuality = BatchOcrQuality.BALANCED
)

enum class BatchOcrItemStatus(val label: String) {
    QUEUED("Queued"),
    SCANNING("Scanning"),
    EMBEDDING("Embedding"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

@Immutable
data class BatchOcrDocumentItem(
    val doc: WorkspaceDocument,
    val status: BatchOcrItemStatus = BatchOcrItemStatus.QUEUED,
    val currentPage: Int = 0,
    val totalPages: Int = doc.pageCount,
    val pageResults: Map<Int, OcrPageResult> = emptyMap(),
    val extractedText: String = "",
    val totalBlocks: Int = 0,
    val totalWords: Int = 0,
    val embeddedLines: Int = 0,
    val durationMs: Long = 0L,
    val outputDocument: WorkspaceDocument? = null,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = when (status) {
            BatchOcrItemStatus.QUEUED -> 0f
            BatchOcrItemStatus.SCANNING -> {
                if (totalPages <= 0) 0.1f else (currentPage.toFloat() / totalPages.toFloat()).coerceIn(0.05f, 0.92f)
            }
            BatchOcrItemStatus.EMBEDDING -> 0.96f
            BatchOcrItemStatus.COMPLETED -> 1f
            BatchOcrItemStatus.FAILED, BatchOcrItemStatus.CANCELLED -> {
                if (totalPages <= 0) 0f else (currentPage.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
            }
        }
}

@Immutable
data class BatchOcrSessionState(
    val isRunning: Boolean = false,
    val isCancelling: Boolean = false,
    val options: BatchOcrOptions = BatchOcrOptions(),
    val items: List<BatchOcrDocumentItem> = emptyList(),
    val activeDocId: String? = null,
    val startedAtMillis: Long = 0L,
    val finishedAtMillis: Long = 0L
) {
    val totalDocuments: Int get() = items.size
    val completedCount: Int get() = items.count { it.status == BatchOcrItemStatus.COMPLETED }
    val failedCount: Int get() = items.count { it.status == BatchOcrItemStatus.FAILED }
    val cancelledCount: Int get() = items.count { it.status == BatchOcrItemStatus.CANCELLED }
    val totalWords: Int get() = items.sumOf { it.totalWords }
    val totalPagesScanned: Int get() = items.sumOf { it.pageResults.size }
    val hasResults: Boolean get() = items.isNotEmpty()
    val hasRetryableItems: Boolean
        get() = items.any { it.status == BatchOcrItemStatus.FAILED || it.status == BatchOcrItemStatus.CANCELLED }

    val overallProgress: Float
        get() {
            if (items.isEmpty()) return 0f
            return (items.sumOf { it.progressFraction.toDouble() } / items.size.toDouble())
                .toFloat()
                .coerceIn(0f, 1f)
        }
}
