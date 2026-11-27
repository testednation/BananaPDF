package com.example.engine

import android.content.Context
import com.example.model.PdfBookmarkItem
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class BookmarkRepository(private val context: Context) {

    private val bookmarksDir: File
        get() = File(context.filesDir, "bookmarks").apply { mkdirs() }

    suspend fun loadBookmarks(pdfFile: File): List<PdfBookmarkItem> = withContext(Dispatchers.IO) {
        val userSaved = readUserBookmarks(pdfFile)
        val embeddedOutline = readPdfOutlineBookmarks(pdfFile)
        (userSaved + embeddedOutline).sortedWith(
            compareBy<PdfBookmarkItem> { it.isFromPdfOutline }
                .thenBy { it.pageIndex }
                .thenBy { it.createdAtMillis }
        )
    }

    suspend fun addBookmark(
        pdfFile: File,
        pageIndex: Int,
        customName: String,
        zoomScale: Float = 1f,
        panX: Float = 0f,
        panY: Float = 0f
    ): List<PdfBookmarkItem> = withContext(Dispatchers.IO) {
        val trimmed = customName.trim().ifBlank { "Page ${pageIndex + 1}" }
        val existing = readUserBookmarks(pdfFile).toMutableList()
        existing += PdfBookmarkItem(
            id = UUID.randomUUID().toString(),
            pageIndex = pageIndex.coerceAtLeast(0),
            customName = trimmed,
            zoomScale = zoomScale.coerceIn(1f, 4f),
            panX = panX,
            panY = panY,
            createdAtMillis = System.currentTimeMillis(),
            isFromPdfOutline = false
        )
        writeUserBookmarks(pdfFile, existing)
        loadBookmarks(pdfFile)
    }

    suspend fun renameBookmark(
        pdfFile: File,
        bookmarkId: String,
        newName: String
    ): List<PdfBookmarkItem> = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            val updated = readUserBookmarks(pdfFile).map { item ->
                if (item.id == bookmarkId) item.copy(customName = trimmed) else item
            }
            writeUserBookmarks(pdfFile, updated)
        }
        loadBookmarks(pdfFile)
    }

    suspend fun deleteBookmark(
        pdfFile: File,
        bookmarkId: String
    ): List<PdfBookmarkItem> = withContext(Dispatchers.IO) {
        val updated = readUserBookmarks(pdfFile).filterNot { it.id == bookmarkId }
        writeUserBookmarks(pdfFile, updated)
        loadBookmarks(pdfFile)
    }

    private fun readUserBookmarks(pdfFile: File): List<PdfBookmarkItem> {
        val storageFile = storageFileFor(pdfFile)
        if (!storageFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(storageFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        PdfBookmarkItem(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            pageIndex = obj.optInt("pageIndex", 0).coerceAtLeast(0),
                            customName = obj.optString("customName").ifBlank { "Bookmark" },
                            zoomScale = obj.optDouble("zoomScale", 1.0).toFloat().coerceIn(1f, 4f),
                            panX = obj.optDouble("panX", 0.0).toFloat(),
                            panY = obj.optDouble("panY", 0.0).toFloat(),
                            createdAtMillis = obj.optLong("createdAtMillis", 0L),
                            isFromPdfOutline = false
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeUserBookmarks(pdfFile: File, items: List<PdfBookmarkItem>) {
        val storageFile = storageFileFor(pdfFile)
        val arr = JSONArray()
        for (item in items) {
            if (item.isFromPdfOutline) continue
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("pageIndex", item.pageIndex)
                    put("customName", item.customName)
                    put("zoomScale", item.zoomScale.toDouble())
                    put("panX", item.panX.toDouble())
                    put("panY", item.panY.toDouble())
                    put("createdAtMillis", item.createdAtMillis)
                }
            )
        }
        storageFile.writeText(arr.toString(), Charsets.UTF_8)
    }

    private fun readPdfOutlineBookmarks(pdfFile: File): List<PdfBookmarkItem> {
        if (!pdfFile.exists()) return emptyList()
        return runCatching {
            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                val outline = doc.documentCatalog?.documentOutline ?: return@use emptyList()
                val collected = mutableListOf<PdfBookmarkItem>()

                fun traverse(node: PDOutlineItem?, depth: Int) {
                    var current = node
                    while (current != null && collected.size < 100) {
                        val destPage = runCatching { current.findDestinationPage(doc) }.getOrNull()
                        val pageIndex = if (destPage != null) doc.pages.indexOf(destPage) else -1
                        val title = current.title?.trim().orEmpty()
                        if (pageIndex >= 0 && title.isNotEmpty()) {
                            val indentPrefix = if (depth > 0) "  ".repeat(depth.coerceAtMost(3)) else ""
                            collected += PdfBookmarkItem(
                                id = "outline_${collected.size}_$pageIndex",
                                pageIndex = pageIndex,
                                customName = "$indentPrefix$title",
                                isFromPdfOutline = true
                            )
                        }
                        if (current.hasChildren()) {
                            traverse(current.firstChild, depth + 1)
                        }
                        current = current.nextSibling
                    }
                }

                traverse(outline.firstChild, 0)
                collected
            }
        }.getOrDefault(emptyList())
    }

    private fun storageFileFor(pdfFile: File): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(pdfFile.absolutePath.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return File(bookmarksDir, "bm_$digest.json")
    }
}
