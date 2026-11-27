package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.PdfDocumentEngine
import com.example.engine.PdfNUpEngine
import com.example.engine.PdfPrintHelper
import com.example.engine.ResourceExtractorEngine
import com.example.engine.StudioActionsCodec
import com.example.model.AnnotationToolType
import com.example.model.AppStartupDestination
import com.example.model.FavoriteDocumentConfig
import com.example.model.FavoriteOpenAction
import com.example.model.NUpConfig
import com.example.model.NUpFlowOrder
import com.example.model.NUpMode
import com.example.model.NUpOrientation
import com.example.model.NUpPageSize
import com.example.model.PhotoScaleMode
import com.example.model.SavedQuickActionType
import com.example.model.SavedRepeatableAction
import com.example.viewmodel.AnnotationViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NUpAndResourcesTest {

    private lateinit var context: Context
    private lateinit var nupEngine: PdfNUpEngine
    private lateinit var resourceEngine: ResourceExtractorEngine
    private lateinit var pdfEngine: PdfDocumentEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        nupEngine = PdfNUpEngine(context)
        resourceEngine = ResourceExtractorEngine(context)
        pdfEngine = PdfDocumentEngine(context)
    }

    @Test
    fun computeCellRects_respectsOrientationMarginsAndFlowOrder() {
        val portraitCfg = NUpConfig(
            columns = 2,
            rows = 3,
            pageSize = NUpPageSize.LETTER,
            orientation = NUpOrientation.PORTRAIT,
            marginPt = 24f,
            gutterPt = 12f,
            flowOrder = NUpFlowOrder.ROW_MAJOR
        )
        val (wPort, hPort) = PdfNUpEngine.resolveSheetDimensionsPt(portraitCfg)
        assertTrue(hPort > wPort)

        val rowMajor = PdfNUpEngine.computeCellRects(portraitCfg)
        assertEquals(6, rowMajor.size)
        // Row-major: cell 1 is to the right of cell 0 on the same row
        assertEquals(rowMajor[0].topPt, rowMajor[1].topPt, 0.01f)
        assertTrue(rowMajor[1].leftPt > rowMajor[0].leftPt)

        val colMajor = PdfNUpEngine.computeCellRects(portraitCfg.copy(flowOrder = NUpFlowOrder.COLUMN_MAJOR))
        assertEquals(6, colMajor.size)
        // Column-major: cell 1 is below cell 0 in the same column
        assertEquals(colMajor[0].leftPt, colMajor[1].leftPt, 0.01f)
        assertTrue(colMajor[1].topPt > colMajor[0].topPt)

        val (wLand, hLand) = PdfNUpEngine.resolveSheetDimensionsPt(portraitCfg.copy(orientation = NUpOrientation.LANDSCAPE))
        assertTrue(wLand > hLand)
    }

    @Test
    fun generateNUpPdf_combinesFourPagesIntoTwoSheetsOrOneSheet() = runBlocking {
        val sourcePdf = File(context.cacheDir, "test_nup_source_4pg.pdf")
        PDDocument().use { doc ->
            repeat(4) { idx ->
                val page = PDPage(PDRectangle.LETTER)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 24f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText("Source Page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(sourcePdf)
        }

        // 2-up (2x1) of 4 pages -> 2 output sheets
        val out2Up = File(context.cacheDir, "test_out_2up.pdf")
        val cfg2Up = NUpConfig(
            mode = NUpMode.PDF_PAGES_NUP,
            columns = 2,
            rows = 1,
            orientation = NUpOrientation.LANDSCAPE
        )
        val sheets2Up = nupEngine.generateNUpPdf(sourcePdf, cfg2Up, 0, out2Up).getOrThrow()
        assertEquals(2, sheets2Up)
        PDDocument.load(out2Up).use { outDoc ->
            assertEquals(2, outDoc.numberOfPages)
        }

        // 4-up (2x2) of 4 pages -> 1 output sheet
        val out4Up = File(context.cacheDir, "test_out_4up.pdf")
        val cfg4Up = NUpConfig(
            mode = NUpMode.PDF_PAGES_NUP,
            columns = 2,
            rows = 2,
            orientation = NUpOrientation.PORTRAIT,
            drawCutMarks = true
        )
        val sheets4Up = nupEngine.generateNUpPdf(sourcePdf, cfg4Up, 0, out4Up).getOrThrow()
        assertEquals(1, sheets4Up)
        PDDocument.load(out4Up).use { outDoc ->
            assertEquals(1, outDoc.numberOfPages)
        }

        // Repeat single page (2x2) -> 1 sheet
        val outRepeat = File(context.cacheDir, "test_out_repeat_page.pdf")
        val cfgRepeat = cfg4Up.copy(repeatSinglePdfPage = true, repeatCount = 3)
        val sheetsRepeat = nupEngine.generateNUpPdf(sourcePdf, cfgRepeat, 1, outRepeat).getOrThrow()
        assertEquals(1, sheetsRepeat)
        assertTrue(outRepeat.length() > 0L)
    }

    @Test
    fun generateRepeatedPhotoPdf_createsValidMultiCopySheet() = runBlocking {
        val photoFile = File(context.cacheDir, "test_repeat_photo.jpg")
        val bmp = Bitmap.createBitmap(180, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(44, 120, 210))
        FileOutputStream(photoFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bmp.recycle()

        val outputPdf = File(context.cacheDir, "test_photo_grid_out.pdf")
        val cfg = NUpConfig(
            mode = NUpMode.REPEAT_PHOTO,
            columns = 2,
            rows = 3,
            repeatCount = 6,
            photoScaleMode = PhotoScaleMode.FILL_CROP,
            drawCellBorders = true,
            drawCutMarks = true
        )

        val sheets = nupEngine.generateRepeatedPhotoPdf(photoFile, cfg, outputPdf).getOrThrow()
        assertEquals(1, sheets)
        assertTrue(outputPdf.exists() && outputPdf.length() > 500L)

        // Verify live preview renders at expected dimensions without crashing
        val preview = nupEngine.renderLivePreviewBitmap(
            config = cfg,
            pdfPageThumbnails = emptyList(),
            currentPdfPageIndex = 0,
            photoBitmap = null,
            previewMaxEdgePx = 420
        )
        assertTrue(preview.width > 0 && preview.height > 0)
        preview.recycle()
    }

    @Test
    fun resourceExtractor_extractsEmbeddedAttachmentsFontsAndImages() = runBlocking {
        val sampleDoc = pdfEngine.createSampleWorkshopPdf()
        val summary = resourceEngine.extractAllResources(File(sampleDoc.filePath), sampleDoc.id)

        assertTrue("Expected embedded attachments from sample PDF", summary.attachments.isNotEmpty())
        val notes = summary.attachments.firstOrNull { it.fileName == "workshop_notes.txt" }
        assertNotNull("Expected workshop_notes.txt embedded attachment", notes)
        assertNotNull(notes?.cachedFilePath)
        val cachedFile = File(notes!!.cachedFilePath!!)
        assertTrue(cachedFile.exists())
        assertTrue(cachedFile.readText().contains("Banana PDF"))
        assertTrue("Expected embedded images in sample PDF", summary.images.isNotEmpty())
        assertTrue("Expected fonts in sample PDF", summary.fonts.isNotEmpty())
    }

    @Test
    fun studioActionsCodec_roundTripsActionsAndStartupPrefs() {
        val actions = listOf(
            SavedRepeatableAction(
                id = "act_1",
                name = "Passport 2x3",
                actionType = SavedQuickActionType.REPEAT_PHOTO,
                nupConfig = NUpConfig(
                    mode = NUpMode.REPEAT_PHOTO,
                    columns = 2,
                    rows = 3,
                    pageSize = NUpPageSize.PHOTO_4X6,
                    orientation = NUpOrientation.PORTRAIT,
                    photoScaleMode = PhotoScaleMode.FILL_CROP,
                    drawCutMarks = true,
                    repeatCount = 6
                ),
                savedPhotoPath = "/tmp/passport.jpg",
                runCount = 3
            ),
            SavedRepeatableAction(
                id = "act_2",
                name = "Compress Email",
                actionType = SavedQuickActionType.COMPRESS_PDF,
                compressionPresetName = "SMALLEST"
            )
        )

        val encoded = StudioActionsCodec.encodeActions(actions)
        val decoded = StudioActionsCodec.decodeActions(encoded)

        assertEquals(2, decoded.size)
        assertEquals("Passport 2x3", decoded[0].name)
        assertEquals(SavedQuickActionType.REPEAT_PHOTO, decoded[0].actionType)
        assertEquals(NUpPageSize.PHOTO_4X6, decoded[0].nupConfig?.pageSize)
        assertEquals(PhotoScaleMode.FILL_CROP, decoded[0].nupConfig?.photoScaleMode)
        assertEquals("/tmp/passport.jpg", decoded[0].savedPhotoPath)
        assertEquals(3, decoded[0].runCount)
        assertEquals("SMALLEST", decoded[1].compressionPresetName)

        val startup = StudioActionsCodec.parseStartupPreferences(
            destinationKey = AppStartupDestination.READER.key,
            targetDocId = "doc_42",
            startPageNumber = 5
        )
        assertEquals(AppStartupDestination.READER, startup.destination)
        assertEquals("doc_42", startup.targetDocumentId)
        assertEquals(5, startup.startPdfPageNumber)
    }

    @Test
    fun annotationViewModel_togglesActiveToolsAndUpdatesTextBoxSize() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AnnotationViewModel(app)
        assertEquals(AnnotationToolType.PAN, vm.uiState.value.selectedTool)

        // Toggle Draw ON -> then toggle Draw OFF back to PAN
        vm.toggleTool(AnnotationToolType.INK)
        assertEquals(AnnotationToolType.INK, vm.uiState.value.selectedTool)
        vm.toggleTool(AnnotationToolType.INK)
        assertEquals(AnnotationToolType.PAN, vm.uiState.value.selectedTool)

        // Switch directly from Highlight to Text Box, then toggle Text Box OFF
        vm.toggleTool(AnnotationToolType.HIGHLIGHT)
        assertEquals(AnnotationToolType.HIGHLIGHT, vm.uiState.value.selectedTool)
        vm.toggleTool(AnnotationToolType.FREETEXT)
        assertEquals(AnnotationToolType.FREETEXT, vm.uiState.value.selectedTool)

        vm.setTextBoxFontSize(16f)
        assertEquals(16f, vm.uiState.value.textBoxFontSizePt, 0.01f)

        vm.toggleTool(AnnotationToolType.FREETEXT)
        assertEquals(AnnotationToolType.PAN, vm.uiState.value.selectedTool)
    }

    @Test
    fun favoriteConfigsCodec_roundTripsPinnedPageAndPrintActions() {
        val configs = mapOf(
            "doc_alpha" to FavoriteDocumentConfig(
                docId = "doc_alpha",
                openPageNumber = 4,
                defaultAction = FavoriteOpenAction.PRINT_NOW,
                printOnlyPinnedPage = true,
                pinnedAtMillis = 1_700_000_000_000L
            ),
            "doc_beta" to FavoriteDocumentConfig(
                docId = "doc_beta",
                openPageNumber = 0,
                defaultAction = FavoriteOpenAction.OPEN_STUDIO,
                printOnlyPinnedPage = false,
                pinnedAtMillis = 1_700_000_005_000L
            )
        )

        val encoded = StudioActionsCodec.encodeFavoriteConfigs(configs)
        val decoded = StudioActionsCodec.decodeFavoriteConfigs(encoded)

        assertEquals(2, decoded.size)
        val alpha = decoded["doc_alpha"]
        assertNotNull(alpha)
        assertEquals(4, alpha!!.openPageNumber)
        assertEquals(FavoriteOpenAction.PRINT_NOW, alpha.defaultAction)
        assertTrue(alpha.printOnlyPinnedPage)
        assertEquals(1_700_000_000_000L, alpha.pinnedAtMillis)

        val beta = decoded["doc_beta"]
        assertNotNull(beta)
        assertEquals(0, beta!!.openPageNumber)
        assertEquals(FavoriteOpenAction.OPEN_STUDIO, beta.defaultAction)
        assertEquals(false, beta.printOnlyPinnedPage)

        val printStartup = StudioActionsCodec.parseStartupPreferences(
            destinationKey = AppStartupDestination.PRINT_FAVORITE.key,
            targetDocId = "doc_alpha",
            startPageNumber = 3
        )
        assertEquals(AppStartupDestination.PRINT_FAVORITE, printStartup.destination)
        assertEquals("doc_alpha", printStartup.targetDocumentId)
        assertEquals(3, printStartup.startPdfPageNumber)
    }

    @Test
    fun pdfPrintHelper_extractsPinnedSinglePageAndPreservesWholePdf() {
        val multiPagePdf = File(context.cacheDir, "test_print_multipage.pdf")
        PDDocument().use { doc ->
            repeat(4) { idx ->
                val page = PDPage(PDRectangle.LETTER)
                page.rotation = if (idx == 2) 90 else 0
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText("Print Target Page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(multiPagePdf)
        }

        // Whole unencrypted PDF returns the source file directly
        val wholeResult = PdfPrintHelper.preparePrintablePdf(
            cacheDir = context.cacheDir,
            sourceFile = multiPagePdf,
            singlePageIndex = null
        )
        assertEquals(multiPagePdf.absolutePath, wholeResult.absolutePath)

        // Single pinned page extraction (0-based index 2 -> Page 3) produces a valid 1-page PDF
        val singlePageResult = PdfPrintHelper.preparePrintablePdf(
            cacheDir = context.cacheDir,
            sourceFile = multiPagePdf,
            singlePageIndex = 2
        )
        assertTrue(singlePageResult.exists() && singlePageResult.length() > 0L)
        assertTrue(singlePageResult.absolutePath != multiPagePdf.absolutePath)
        PDDocument.load(singlePageResult).use { printedDoc ->
            assertEquals(1, printedDoc.numberOfPages)
            assertEquals(90, printedDoc.getPage(0).rotation)
        }
        singlePageResult.delete()
    }
}
