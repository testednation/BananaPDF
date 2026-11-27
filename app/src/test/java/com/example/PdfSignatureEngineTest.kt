package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.engine.PdfSignatureEngine
import com.example.engine.SignatureLibraryCodec
import com.example.engine.SignatureRepository
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.PlacedSignature
import com.example.model.SignatureSourceType
import com.example.model.SignatureStroke
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfSignatureEngineTest {

    private lateinit var context: Context
    private lateinit var repository: SignatureRepository
    private lateinit var signatureEngine: PdfSignatureEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        repository = SignatureRepository(context)
        signatureEngine = PdfSignatureEngine(context)
    }

    @Test
    fun saveDrawnSignature_rendersTrimmedTransparentPngAndPersistsIndex() = runBlocking<Unit> {
        val strokes = listOf(
            SignatureStroke(
                points = listOf(
                    NormalizedPoint(0.20f, 0.55f),
                    NormalizedPoint(0.32f, 0.35f),
                    NormalizedPoint(0.45f, 0.62f),
                    NormalizedPoint(0.68f, 0.42f),
                    NormalizedPoint(0.78f, 0.52f)
                ),
                colorArgb = 0xFF1E3A5F.toInt(),
                strokeWidthPx = 10f
            )
        )

        val saved = repository.saveDrawnSignature(
            strokes = strokes,
            canvasWidthPx = 800,
            canvasHeightPx = 360,
            label = "Primary Ink"
        ).getOrThrow()

        assertEquals("Primary Ink", saved.label)
        assertEquals(SignatureSourceType.DRAWN, saved.sourceType)
        val file = File(saved.imagePath)
        assertTrue(file.exists() && file.length() > 100L)

        val bmp = BitmapFactory.decodeFile(file.absolutePath)
        assertNotNull(bmp)
        assertTrue(bmp.width > 0 && bmp.height > 0)
        // Corner pixel should remain transparent
        assertEquals(0, Color.alpha(bmp.getPixel(0, 0)))
        bmp.recycle()

        // Verify tight transparent auto-cropping directly on a real pixel buffer
        val sparse = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        sparse.eraseColor(Color.TRANSPARENT)
        for (y in 80..110) {
            for (x in 120..260) {
                sparse.setPixel(x, y, Color.argb(255, 30, 58, 95))
            }
        }
        val trimmed = SignatureRepository.trimTransparentBounds(sparse, paddingPx = 10)
        assertTrue("Expected tightly cropped width, got ${trimmed.width}", trimmed.width in 150..170)
        assertTrue("Expected tightly cropped height, got ${trimmed.height}", trimmed.height in 45..60)
        sparse.recycle()
        trimmed.recycle()

        val loaded = repository.loadSavedSignatures()
        assertTrue(loaded.any { it.id == saved.id && it.label == "Primary Ink" })

        val encoded = SignatureLibraryCodec.encode(loaded)
        val decoded = SignatureLibraryCodec.decode(encoded)
        assertEquals(loaded.size, decoded.size)

        val afterDelete = repository.deleteSignature(saved.id)
        assertFalse(afterDelete.any { it.id == saved.id })
        assertFalse(file.exists())
    }

    @Test
    fun importSignatureBitmap_removesWhiteBackgroundAndPreservesInk() = runBlocking<Unit> {
        // Simulate a photographed signature on bright white paper using real pixel values
        val raw = Bitmap.createBitmap(320, 140, Bitmap.Config.ARGB_8888)
        raw.eraseColor(Color.WHITE)
        val inkColor = Color.rgb(20, 48, 95)
        for (x in 70..240) {
            for (dy in -4..4) {
                val y = (70 + dy).coerceIn(0, 139)
                raw.setPixel(x, y, inkColor)
            }
        }

        val imported = repository.importSignatureBitmap(
            sourceBitmap = raw,
            label = "Scanned Sig",
            removeWhiteBackground = true,
            backgroundThreshold = 228
        ).getOrThrow()
        raw.recycle()

        assertEquals(SignatureSourceType.UPLOADED_IMAGE, imported.sourceType)
        val outBmp = BitmapFactory.decodeFile(imported.imagePath)
        assertNotNull(outBmp)
        // White paper corners removed -> alpha == 0
        assertEquals(0, Color.alpha(outBmp.getPixel(0, 0)))
        // Auto-cropped width should match ink span (~171 + 32 padding)
        assertTrue("Expected cropped width around ink, got ${outBmp.width}", outBmp.width in 180..230)
        // Center of trimmed bitmap should contain opaque ink pixels
        var opaqueInkCount = 0
        for (y in 0 until outBmp.height) {
            for (x in 0 until outBmp.width) {
                if (Color.alpha(outBmp.getPixel(x, y)) > 200) {
                    opaqueInkCount++
                }
            }
        }
        assertTrue("Expected opaque ink pixels after paper removal, got $opaqueInkCount", opaqueInkCount > 500)
        outBmp.recycle()
        repository.deleteSignature(imported.id)
    }

    @Test
    fun applySignaturesToPdf_embedsOnStandardAndRotatedPagesWithAuditMetadata() = runBlocking<Unit> {
        // Create a 2-page PDF where page 2 is rotated 90 degrees
        val sourcePdf = File(context.cacheDir, "test_sign_source.pdf")
        PDDocument().use { doc ->
            repeat(2) { idx ->
                val page = PDPage(PDRectangle.LETTER)
                if (idx == 1) page.rotation = 90
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText("Agreement Page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(sourcePdf)
        }

        val drawnSig = repository.saveDrawnSignature(
            strokes = listOf(
                SignatureStroke(
                    points = listOf(
                        NormalizedPoint(0.15f, 0.5f),
                        NormalizedPoint(0.50f, 0.3f),
                        NormalizedPoint(0.85f, 0.6f)
                    ),
                    colorArgb = 0xFF1E3A5F.toInt(),
                    strokeWidthPx = 10f
                )
            ),
            label = "Signer A"
        ).getOrThrow()

        val placements = listOf(
            PlacedSignature(
                id = "pl_1",
                signatureId = drawnSig.id,
                signatureLabel = drawnSig.label,
                imagePath = drawnSig.imagePath,
                pageIndex = 0,
                boundsNorm = NormalizedRect(0.55f, 0.72f, 0.88f, 0.84f),
                includeDateStamp = true,
                signerCaption = "Alex Rivera",
                dateLabel = "Nov 27, 2026"
            ),
            PlacedSignature(
                id = "pl_2",
                signatureId = drawnSig.id,
                signatureLabel = drawnSig.label,
                imagePath = drawnSig.imagePath,
                pageIndex = 1,
                boundsNorm = NormalizedRect(0.50f, 0.70f, 0.82f, 0.82f),
                includeDateStamp = true,
                signerCaption = "",
                dateLabel = "Nov 27, 2026"
            )
        )

        val signedCopyPdf = File(context.cacheDir, "test_sign_copy.pdf")
        val count = signatureEngine.applySignaturesToPdf(
            sourcePdf = sourcePdf,
            outputPdf = signedCopyPdf,
            placements = placements,
            signerName = "Alex Rivera"
        ).getOrThrow()

        assertEquals(2, count)
        assertTrue(signedCopyPdf.exists() && signedCopyPdf.length() > sourcePdf.length())

        PDDocument.load(signedCopyPdf).use { doc ->
            assertEquals(2, doc.numberOfPages)
            assertEquals("Alex Rivera", doc.documentInformation.getCustomMetadataValue("BananaPdfSignedBy"))
            assertEquals("2", doc.documentInformation.getCustomMetadataValue("BananaPdfSignatureCount"))
            assertNotNull(doc.documentInformation.getCustomMetadataValue("BananaPdfSignedAt"))
            // Each signed page has an embedded stamp annotation and an image XObject
            assertTrue(doc.getPage(0).annotations.isNotEmpty())
            assertTrue(doc.getPage(1).annotations.isNotEmpty())
            assertTrue(doc.getPage(0).resources.xObjectNames.iterator().hasNext())
            assertTrue(doc.getPage(1).resources.xObjectNames.iterator().hasNext())
        }

        // Also test atomic in-place signing
        val inPlaceCount = signatureEngine.applySignaturesToPdf(
            sourcePdf = sourcePdf,
            outputPdf = sourcePdf,
            placements = listOf(placements.first()),
            signerName = "Alex Rivera"
        ).getOrThrow()
        assertEquals(1, inPlaceCount)
        PDDocument.load(sourcePdf).use { doc ->
            assertEquals("1", doc.documentInformation.getCustomMetadataValue("BananaPdfSignatureCount"))
        }

        repository.deleteSignature(drawnSig.id)
        signedCopyPdf.delete()
        sourcePdf.delete()
    }
}
