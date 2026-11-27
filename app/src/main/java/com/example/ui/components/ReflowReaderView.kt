package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FormatAlignJustify
import androidx.compose.material.icons.outlined.FormatAlignLeft
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ReflowDocumentBook
import com.example.model.ReflowParagraphKind
import com.example.model.ReflowReaderFont
import com.example.model.ReflowReaderPreferences
import com.example.model.ReflowReaderTheme
import com.example.model.ReflowTextAlign
import com.example.ui.theme.StudioMonoFamily
import com.example.ui.theme.readerFontFamily
import java.util.Locale
import kotlin.math.roundToInt

private data class ReaderColorPalette(
    val background: Color,
    val surface: Color,
    val ink: Color,
    val mutedInk: Color,
    val accent: Color,
    val divider: Color
)

private fun readerPaletteFor(theme: ReflowReaderTheme): ReaderColorPalette = when (theme) {
    ReflowReaderTheme.PAPER -> ReaderColorPalette(
        background = Color(0xFFFAF8F5),
        surface = Color(0xFFF3EFE8),
        ink = Color(0xFF1A1D22),
        mutedInk = Color(0xFF5D636E),
        accent = Color(0xFF1E3A5F),
        divider = Color(0xFFDFD9CE)
    )
    ReflowReaderTheme.SEPIA -> ReaderColorPalette(
        background = Color(0xFFF4ECD8),
        surface = Color(0xFFEBE0C6),
        ink = Color(0xFF3A2D1E),
        mutedInk = Color(0xFF6F5B42),
        accent = Color(0xFF8B4B22),
        divider = Color(0xFFD9CBAE)
    )
    ReflowReaderTheme.EINK -> ReaderColorPalette(
        background = Color(0xFFFFFFFF),
        surface = Color(0xFFF5F5F5),
        ink = Color(0xFF000000),
        mutedInk = Color(0xFF4A4A4A),
        accent = Color(0xFF111111),
        divider = Color(0xFFD6D6D6)
    )
    ReflowReaderTheme.NIGHT -> ReaderColorPalette(
        background = Color(0xFF14181E),
        surface = Color(0xFF1D232C),
        ink = Color(0xFFEAE7DF),
        mutedInk = Color(0xFF9EA6B3),
        accent = Color(0xFF93B8E8),
        divider = Color(0xFF2B3340)
    )
}

@Composable
fun ReflowReaderStage(
    book: ReflowDocumentBook?,
    isExtracting: Boolean,
    extractionProgress: Float?,
    allPages: Boolean,
    currentPageIndex: Int,
    pageCount: Int,
    readerTheme: ReflowReaderTheme,
    readerPrefs: ReflowReaderPreferences,
    isFocusMode: Boolean,
    onToggleFocusMode: (Boolean) -> Unit,
    onToggleAllPages: (Boolean) -> Unit,
    onUpdateReaderTheme: (ReflowReaderTheme) -> Unit,
    onUpdateReaderPrefs: ((ReflowReaderPreferences) -> ReflowReaderPreferences) -> Unit,
    onRefreshBook: () -> Unit,
    onExportTxt: () -> Unit,
    onExportEpub: () -> Unit,
    onShareEpub: () -> Unit,
    onCopiedText: () -> Unit,
    buildPlainText: (ReflowDocumentBook) -> String,
    modifier: Modifier = Modifier
) {
    val palette = remember(readerTheme) { readerPaletteFor(readerTheme) }
    val fontFamily = remember(readerPrefs.font) { readerFontFamily(readerPrefs.font) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    var showTypographySheet by remember { mutableStateOf(false) }

    val scrollProgress by remember(listState, book) {
        derivedStateOf {
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems <= 1) 1f
            else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                ((lastVisible + 1).toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .testTag("reflow_reader_stage")
    ) {
        // Reader Action & Export Bar (collapsible in Focus Mode)
        AnimatedVisibility(visible = !isFocusMode) {
            Surface(
                color = palette.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = !allPages,
                                onClick = { if (allPages) onToggleAllPages(false) },
                                label = { Text("Pg ${currentPageIndex + 1}") },
                                modifier = Modifier.testTag("reader_scope_current_chip")
                            )
                            FilterChip(
                                selected = allPages,
                                onClick = { if (!allPages) onToggleAllPages(true) },
                                label = { Text("All $pageCount pg") },
                                modifier = Modifier.testTag("reader_scope_all_chip")
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showTypographySheet = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("reader_typography_btn")
                            ) {
                                Icon(Icons.Outlined.FormatSize, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Aa", fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { onToggleFocusMode(true) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("reader_enter_focus_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Fullscreen,
                                    contentDescription = "Enter distraction-free reading mode",
                                    tint = palette.ink
                                )
                            }
                        }
                    }

                    // Export TXT / EPUB / Share / Copy Strip
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            Button(
                                onClick = onExportEpub,
                                enabled = book != null && !isExtracting,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("reflow_export_epub_btn")
                            ) {
                                Icon(Icons.Outlined.Book, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Export EPUB")
                            }
                        }
                        item {
                            FilledTonalButton(
                                onClick = onExportTxt,
                                enabled = book != null && !isExtracting,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("reflow_export_txt_btn")
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Export TXT")
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = onShareEpub,
                                enabled = book != null && !isExtracting,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("reflow_share_epub_btn")
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Share EPUB")
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = {
                                    book?.let {
                                        clipboard.setText(AnnotatedString(buildPlainText(it)))
                                        onCopiedText()
                                    }
                                },
                                enabled = book != null && !isExtracting,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("reflow_copy_txt_btn")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy")
                            }
                        }
                    }
                }
            }
        }

        // Thin reading progress bar
        if (isExtracting && extractionProgress != null) {
            LinearProgressIndicator(
                progress = { extractionProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        } else if (book != null) {
            LinearProgressIndicator(
                progress = { scrollProgress },
                color = palette.accent,
                trackColor = palette.divider.copy(alpha = 0.5f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        }

        // Main Reading Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            when {
                isExtracting && book == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = palette.accent)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = if (allPages) {
                                "Reflowing all $pageCount pages into e-book format…"
                            } else {
                                "Reflowing Page ${currentPageIndex + 1} for comfortable reading…"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.ink,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Rebuilding paragraphs and falling back to on-device OCR for scanned pages",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.mutedInk,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }

                book == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoStories,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Ready to Reflow into Reader & EPUB",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onRefreshBook) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Extract Reader View")
                        }
                    }
                }

                else -> {
                    val bodyLineHeightSp = (readerPrefs.fontSizeSp * readerPrefs.lineHeightMultiplier).sp
                    val bodyAlign = if (readerPrefs.textAlign == ReflowTextAlign.JUSTIFY) {
                        TextAlign.Justify
                    } else {
                        TextAlign.Start
                    }

                    SelectionContainer {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = readerPrefs.horizontalMarginDp.dp,
                                end = readerPrefs.horizontalMarginDp.dp,
                                top = if (isFocusMode) 22.dp else 18.dp,
                                bottom = 76.dp
                            ),
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 680.dp)
                        ) {
                            // Book Header & Reading Metadata
                            item(key = "book_header") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 18.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = book.title,
                                        fontFamily = fontFamily,
                                        fontSize = (readerPrefs.fontSizeSp * 1.32f).coerceAtMost(32f).sp,
                                        lineHeight = (readerPrefs.fontSizeSp * 1.56f).coerceAtMost(38f).sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.ink
                                    )
                                    Text(
                                        text = buildString {
                                            append("${book.estimatedMinutes} min read")
                                            append(" • ${book.totalWords} words")
                                            append(" • ${book.chapters.size} ${if (book.chapters.size == 1) "page" else "pages"}")
                                            if (book.ocrFallbackPageCount > 0) {
                                                append(" • ${book.ocrFallbackPageCount} OCR")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = StudioMonoFamily,
                                        color = palette.mutedInk
                                    )
                                    HorizontalDivider(
                                        color = palette.divider,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                            }

                            // Chapters & Reflowed Paragraphs
                            book.chapters.forEach { chapter ->
                                if (book.chapters.size > 1) {
                                    item(key = "ch_header_${chapter.chapterIndex}") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(
                                                    top = if (chapter.chapterIndex == 0) 2.dp else 20.dp,
                                                    bottom = 10.dp
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "PAGE ${chapter.sourcePageIndex + 1}" +
                                                    if (chapter.usedOcrFallback) " • OCR" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = StudioMonoFamily,
                                                color = palette.mutedInk
                                            )
                                            HorizontalDivider(
                                                color = palette.divider,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                if (chapter.paragraphs.isEmpty()) {
                                    item(key = "ch_empty_${chapter.chapterIndex}") {
                                        Text(
                                            text = "No readable text found on Page ${chapter.sourcePageIndex + 1}. Try Bitmap Reflow mode for diagrams or full-page artwork.",
                                            fontFamily = fontFamily,
                                            fontSize = (readerPrefs.fontSizeSp * 0.9f).sp,
                                            lineHeight = bodyLineHeightSp,
                                            color = palette.mutedInk,
                                            modifier = Modifier.padding(bottom = readerPrefs.paragraphSpacingDp.dp)
                                        )
                                    }
                                } else {
                                    items(
                                        count = chapter.paragraphs.size,
                                        key = { idx -> "p_${chapter.chapterIndex}_$idx" }
                                    ) { idx ->
                                        val para = chapter.paragraphs[idx]
                                        when (para.kind) {
                                            ReflowParagraphKind.HEADING -> {
                                                Text(
                                                    text = para.text,
                                                    fontFamily = fontFamily,
                                                    fontSize = (readerPrefs.fontSizeSp * 1.16f).sp,
                                                    lineHeight = (readerPrefs.fontSizeSp * 1.44f).sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = palette.ink,
                                                    modifier = Modifier.padding(
                                                        top = 10.dp,
                                                        bottom = (readerPrefs.paragraphSpacingDp * 0.65f).dp
                                                    )
                                                )
                                            }
                                            ReflowParagraphKind.LIST_ITEM -> {
                                                val cleanItem = para.text
                                                    .removePrefix("•")
                                                    .removePrefix("-")
                                                    .removePrefix("*")
                                                    .trim()
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(
                                                            start = 8.dp,
                                                            bottom = (readerPrefs.paragraphSpacingDp * 0.55f).dp
                                                        ),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = "•",
                                                        fontFamily = fontFamily,
                                                        fontSize = readerPrefs.fontSizeSp.sp,
                                                        lineHeight = bodyLineHeightSp,
                                                        color = palette.accent,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        text = cleanItem,
                                                        fontFamily = fontFamily,
                                                        fontSize = readerPrefs.fontSizeSp.sp,
                                                        lineHeight = bodyLineHeightSp,
                                                        color = palette.ink,
                                                        textAlign = bodyAlign,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                            ReflowParagraphKind.BODY -> {
                                                Text(
                                                    text = para.text,
                                                    fontFamily = fontFamily,
                                                    fontSize = readerPrefs.fontSizeSp.sp,
                                                    lineHeight = bodyLineHeightSp,
                                                    color = palette.ink,
                                                    textAlign = bodyAlign,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(bottom = readerPrefs.paragraphSpacingDp.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Minimal Floating Controls in Distraction-Free Focus Mode
                    if (isFocusMode) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = palette.surface.copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, palette.divider),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${(scrollProgress * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = StudioMonoFamily,
                                    color = palette.mutedInk,
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                                IconButton(
                                    onClick = { showTypographySheet = true },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.FormatSize,
                                        contentDescription = "Typography settings",
                                        tint = palette.ink,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onToggleFocusMode(false) },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("reader_exit_focus_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.FullscreenExit,
                                        contentDescription = "Exit distraction-free mode",
                                        tint = palette.ink,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTypographySheet) {
        ReflowTypographySheet(
            readerTheme = readerTheme,
            readerPrefs = readerPrefs,
            onUpdateReaderTheme = onUpdateReaderTheme,
            onUpdateReaderPrefs = onUpdateReaderPrefs,
            onDismiss = { showTypographySheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReflowTypographySheet(
    readerTheme: ReflowReaderTheme,
    readerPrefs: ReflowReaderPreferences,
    onUpdateReaderTheme: (ReflowReaderTheme) -> Unit,
    onUpdateReaderPrefs: ((ReflowReaderPreferences) -> ReflowReaderPreferences) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Reader Appearance & Fonts",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            // Theme Swatch Cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReflowReaderTheme.entries.forEach { theme ->
                    val pal = readerPaletteFor(theme)
                    val selected = readerTheme == theme
                    Surface(
                        onClick = { onUpdateReaderTheme(theme) },
                        shape = RoundedCornerShape(12.dp),
                        color = pal.background,
                        border = BorderStroke(
                            width = if (selected) 2.2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else pal.divider
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reader_theme_card_${theme.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Aa",
                                fontFamily = readerFontFamily(readerPrefs.font),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = pal.ink
                            )
                            Text(
                                text = theme.label.substringBefore(" "),
                                style = MaterialTheme.typography.labelSmall,
                                color = pal.mutedInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Reader-Friendly Font Picker (each card renders in its own real bundled font!)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Reading Typeface",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ReflowReaderFont.entries) { font ->
                        val selected = readerPrefs.font == font
                        val family = remember(font) { readerFontFamily(font) }
                        Surface(
                            onClick = { onUpdateReaderPrefs { it.copy(font = font) } },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            border = BorderStroke(
                                width = if (selected) 1.8.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .width(126.dp)
                                .testTag("reader_font_${font.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Aa",
                                    fontFamily = family,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = font.label,
                                    fontFamily = family,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = font.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Font Size Slider with quick A- / A+ steppers
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Text Size", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${readerPrefs.fontSizeSp.roundToInt()} sp",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = StudioMonoFamily,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onUpdateReaderPrefs { it.copy(fontSizeSp = (it.fontSizeSp - 1.5f).coerceIn(13f, 28f)) }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("reader_font_smaller_btn")
                    ) {
                        Text("A−")
                    }
                    Slider(
                        value = readerPrefs.fontSizeSp,
                        onValueChange = { sz -> onUpdateReaderPrefs { it.copy(fontSizeSp = sz) } },
                        valueRange = 13f..28f,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reader_font_size_slider")
                    )
                    OutlinedButton(
                        onClick = {
                            onUpdateReaderPrefs { it.copy(fontSizeSp = (it.fontSizeSp + 1.5f).coerceIn(13f, 28f)) }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("reader_font_larger_btn")
                    ) {
                        Text("A+")
                    }
                }
            }

            // Line Spacing & Margins Sliders
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Line Height: ${String.format(Locale.US, "%.2fx", readerPrefs.lineHeightMultiplier)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = StudioMonoFamily
                    )
                    Slider(
                        value = readerPrefs.lineHeightMultiplier,
                        onValueChange = { lh -> onUpdateReaderPrefs { it.copy(lineHeightMultiplier = lh) } },
                        valueRange = 1.25f..2.10f,
                        modifier = Modifier.testTag("reader_line_height_slider")
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Margins: ${readerPrefs.horizontalMarginDp}dp",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = StudioMonoFamily
                    )
                    Slider(
                        value = readerPrefs.horizontalMarginDp.toFloat(),
                        onValueChange = { m -> onUpdateReaderPrefs { it.copy(horizontalMarginDp = m.roundToInt()) } },
                        valueRange = 12f..40f,
                        modifier = Modifier.testTag("reader_margin_slider")
                    )
                }
            }

            // Alignment Toggle
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ReflowTextAlign.entries.forEachIndexed { idx, align ->
                    SegmentedButton(
                        selected = readerPrefs.textAlign == align,
                        onClick = { onUpdateReaderPrefs { it.copy(textAlign = align) } },
                        shape = SegmentedButtonDefaults.itemShape(idx, ReflowTextAlign.entries.size),
                        icon = {
                            Icon(
                                imageVector = if (align == ReflowTextAlign.LEFT) {
                                    Icons.Outlined.FormatAlignLeft
                                } else {
                                    Icons.Outlined.FormatAlignJustify
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("reader_align_${align.name.lowercase()}")
                    ) {
                        Text(align.label)
                    }
                }
            }

            // Export Hygiene Options
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Strip running headers & page #s", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Cleaner chapters for TXT & EPUB exports",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = readerPrefs.stripRunningHeaders,
                    onCheckedChange = { strip -> onUpdateReaderPrefs { it.copy(stripRunningHeaders = strip) } },
                    modifier = Modifier.testTag("reader_strip_headers_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Include page markers in export", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Add subtle Page X headers in exported TXT/EPUB",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = readerPrefs.includePageHeadersInExport,
                    onCheckedChange = { inc -> onUpdateReaderPrefs { it.copy(includePageHeadersInExport = inc) } },
                    modifier = Modifier.testTag("reader_page_markers_switch")
                )
            }

            Spacer(Modifier.height(6.dp))
        }
    }
}
