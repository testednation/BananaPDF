package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.engine.PdfDocumentEngine
import com.example.model.AnnotationToolType
import com.example.model.NormalizedPoint
import com.example.viewmodel.AnnotationPalette
import com.example.viewmodel.AnnotationViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnnotationViewModelTest {

    @Test
    fun `drawing, highlighting, sticky notes, undo redo, and clear page update StateFlow cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AnnotationViewModel(app)

        // 1. Freehand Drawing (INK)
        vm.selectTool(AnnotationToolType.INK)
        assertEquals(AnnotationToolType.INK, vm.uiState.value.selectedTool)
        assertEquals(AnnotationPalette.INK_PRUSSIAN, vm.uiState.value.selectedColorArgb)
        vm.setDrawStrokeWidth(6.5f)
        assertEquals(6.5f, vm.uiState.value.drawStrokeWidthPt, 0.01f)

        vm.beginStroke(NormalizedPoint(0.10f, 0.20f))
        vm.appendStrokePoint(NormalizedPoint(0.25f, 0.25f))
        vm.appendStrokePoint(NormalizedPoint(0.40f, 0.22f))
        assertEquals(3, vm.uiState.value.activeStroke.size)
        vm.commitStroke(pageIndex = 0)

        assertTrue(vm.uiState.value.activeStroke.isEmpty())
        assertEquals(1, vm.uiState.value.annotations.size)
        assertEquals(AnnotationToolType.INK, vm.uiState.value.annotations.first().type)
        assertEquals(6.5f, vm.uiState.value.annotations.first().strokeWidthPt, 0.01f)
        assertTrue(vm.uiState.value.canUndo)
        assertTrue(vm.uiState.value.hasUnsavedChanges)

        // 2. Block Highlight
        vm.selectTool(AnnotationToolType.HIGHLIGHT)
        assertEquals(AnnotationPalette.HIGHLIGHT_YELLOW, vm.uiState.value.selectedColorArgb)
        vm.beginRectDrag(NormalizedPoint(0.15f, 0.35f))
        vm.updateRectDrag(NormalizedPoint(0.65f, 0.40f))
        vm.commitRectDrag(pageIndex = 0)
        assertEquals(2, vm.uiState.value.annotations.size)
        assertEquals(AnnotationToolType.HIGHLIGHT, vm.uiState.value.annotations.last().type)

        // 3. Sticky Note placement, edit, recolor, and drag repositioning
        vm.selectTool(AnnotationToolType.NOTE)
        assertEquals(AnnotationPalette.STICKY_CANARY, vm.uiState.value.selectedColorArgb)
        vm.requestNotePlacement(AnnotationToolType.NOTE, NormalizedPoint(0.30f, 0.50f))
        assertNotNull(vm.uiState.value.pendingNotePlacement)
        vm.confirmNotePlacement(pageIndex = 0, text = "Verify totals", colorArgb = AnnotationPalette.STICKY_MINT)
        assertNull(vm.uiState.value.pendingNotePlacement)
        assertEquals(3, vm.uiState.value.annotations.size)

        val note = vm.uiState.value.annotations.last()
        assertEquals(AnnotationToolType.NOTE, note.type)
        assertEquals("Verify totals", note.textContent)
        assertEquals(AnnotationPalette.STICKY_MINT, note.colorArgb)

        vm.updateAnnotation(note.id, "Verified Q4 totals", AnnotationPalette.STICKY_CORAL)
        val updatedNote = vm.uiState.value.annotations.first { it.id == note.id }
        assertEquals("Verified Q4 totals", updatedNote.textContent)
        assertEquals(AnnotationPalette.STICKY_CORAL, updatedNote.colorArgb)

        vm.moveStickyNote(note.id, newLeftNorm = 0.52f, newTopNorm = 0.64f)
        val movedNote = vm.uiState.value.annotations.first { it.id == note.id }
        assertEquals(0.52f, movedNote.boundsNorm.left, 0.001f)
        assertEquals(0.64f, movedNote.boundsNorm.top, 0.001f)

        // 4. Clear page + Undo + Redo
        vm.clearPageAnnotations(pageIndex = 0)
        assertTrue(vm.uiState.value.annotations.isEmpty())
        assertTrue(vm.uiState.value.canUndo)

        vm.undo()
        assertEquals(3, vm.uiState.value.annotations.size)
        assertTrue(vm.uiState.value.canRedo)

        vm.redo()
        assertTrue(vm.uiState.value.annotations.isEmpty())
    }

    @Test
    fun `annotation viewmodel saves drawing, highlight, and sticky note directly into PDF`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val pdfEngine = PdfDocumentEngine(app)
        val doc = pdfEngine.createBlankPdf("VM_Annotation_Roundtrip.pdf")
        val pdfFile = File(doc.filePath)
        val vm = AnnotationViewModel(app)

        vm.selectTool(AnnotationToolType.INK)
        vm.beginStroke(NormalizedPoint(0.10f, 0.15f))
        vm.appendStrokePoint(NormalizedPoint(0.35f, 0.25f))
        vm.commitStroke(0)

        vm.selectTool(AnnotationToolType.HIGHLIGHT)
        vm.beginRectDrag(NormalizedPoint(0.10f, 0.30f))
        vm.updateRectDrag(NormalizedPoint(0.55f, 0.35f))
        vm.commitRectDrag(0)

        vm.selectTool(AnnotationToolType.STRIKETHROUGH)
        assertEquals(AnnotationPalette.INK_CRIMSON, vm.uiState.value.selectedColorArgb)
        vm.beginRectDrag(NormalizedPoint(0.12f, 0.38f))
        vm.updateRectDrag(NormalizedPoint(0.60f, 0.41f))
        vm.commitRectDrag(0)

        vm.selectTool(AnnotationToolType.NOTE)
        vm.requestNotePlacement(AnnotationToolType.NOTE, NormalizedPoint(0.20f, 0.45f))
        vm.confirmNotePlacement(0, "Banana sticky note", AnnotationPalette.STICKY_CANARY)

        var savedOk = false
        var errorMsg: String? = null
        vm.saveToPdf(
            pdfFile = pdfFile,
            onSuccess = { savedOk = true },
            onError = { errorMsg = it }
        )
        // Pump Robolectric main looper while background Dispatchers.IO work completes
        val mainShadow = Shadows.shadowOf(Looper.getMainLooper())
        val deadline = System.currentTimeMillis() + 5000L
        while (!savedOk && errorMsg == null && System.currentTimeMillis() < deadline) {
            mainShadow.idle()
            Thread.sleep(30)
        }
        mainShadow.idle()

        assertNull("Unexpected save error: $errorMsg", errorMsg)
        assertTrue("Expected saveToPdf onSuccess callback", savedOk)
        assertFalse(vm.uiState.value.hasUnsavedChanges)

        val reloaded = pdfEngine.loadAnnotations(pdfFile)
        assertEquals(4, reloaded.size)
        assertTrue(reloaded.any { it.type == AnnotationToolType.INK })
        assertTrue(reloaded.any { it.type == AnnotationToolType.HIGHLIGHT })
        assertTrue(reloaded.any { it.type == AnnotationToolType.STRIKETHROUGH })
        assertTrue(reloaded.any { it.type == AnnotationToolType.NOTE && it.textContent == "Banana sticky note" })
    }
}
