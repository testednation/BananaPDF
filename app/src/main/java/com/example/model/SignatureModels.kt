package com.example.model

import androidx.compose.runtime.Immutable

enum class SignatureSourceType(val label: String) {
    DRAWN("Drawn Signature"),
    UPLOADED_IMAGE("Uploaded Image")
}

@Immutable
data class SignatureStroke(
    val points: List<NormalizedPoint>,
    val colorArgb: Int,
    val strokeWidthPx: Float = 8f
)

@Immutable
data class SavedSignature(
    val id: String,
    val label: String,
    val imagePath: String,
    val sourceType: SignatureSourceType,
    val aspectRatio: Float = 2.6f,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Immutable
data class PlacedSignature(
    val id: String,
    val signatureId: String,
    val signatureLabel: String,
    val imagePath: String,
    val pageIndex: Int,
    val boundsNorm: NormalizedRect,
    val aspectRatio: Float = 2.6f,
    val includeDateStamp: Boolean = true,
    val signerCaption: String = "",
    val dateLabel: String = ""
)

enum class PdfSignSaveMode(val label: String, val subtitle: String) {
    SAVE_SIGNED_COPY("Save Signed Copy", "Creates a new signed PDF in your library while keeping the original intact"),
    OVERWRITE_ORIGINAL("Sign Current PDF", "Embeds the signature directly into the open PDF document")
}

@Immutable
data class PdfSignResult(
    val outputDocument: WorkspaceDocument,
    val signatureCount: Int,
    val pagesSigned: List<Int>,
    val summaryMessage: String
)
