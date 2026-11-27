package com.example.model

import androidx.compose.runtime.Immutable

enum class ReflowReaderFont(
    val label: String,
    val subtitle: String,
    val cssStack: String
) {
    LITERATA("Literata", "E-Book Serif", "'Literata', Georgia, serif"),
    MERRIWEATHER("Merriweather", "Classic Book", "'Merriweather', Georgia, serif"),
    ATKINSON("Atkinson", "Hyperlegible", "'Atkinson Hyperlegible', sans-serif"),
    LORA("Lora", "Warm Editorial", "'Lora', Georgia, serif"),
    SANS("Jakarta Sans", "Clean Sans", "'Plus Jakarta Sans', -apple-system, sans-serif"),
    MONO("JetBrains", "Monospace", "'JetBrains Mono', monospace")
}

enum class ReflowTextAlign(val label: String, val cssValue: String) {
    LEFT("Left", "left"),
    JUSTIFY("Justify", "justify")
}

enum class ReflowParagraphKind {
    HEADING,
    BODY,
    LIST_ITEM
}

@Immutable
data class ReflowParagraph(
    val kind: ReflowParagraphKind,
    val text: String
)

@Immutable
data class ReflowBookChapter(
    val chapterIndex: Int,
    val sourcePageIndex: Int,
    val title: String,
    val paragraphs: List<ReflowParagraph>,
    val wordCount: Int,
    val usedOcrFallback: Boolean = false
)

@Immutable
data class ReflowDocumentBook(
    val title: String,
    val author: String,
    val chapters: List<ReflowBookChapter>,
    val totalWords: Int,
    val estimatedMinutes: Int,
    val ocrFallbackPageCount: Int = 0,
    val generatedAtMillis: Long = System.currentTimeMillis()
)

@Immutable
data class ReflowReaderPreferences(
    val font: ReflowReaderFont = ReflowReaderFont.LITERATA,
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.55f,
    val horizontalMarginDp: Int = 22,
    val paragraphSpacingDp: Int = 14,
    val textAlign: ReflowTextAlign = ReflowTextAlign.LEFT,
    val includePageHeadersInExport: Boolean = true,
    val stripRunningHeaders: Boolean = true
)
