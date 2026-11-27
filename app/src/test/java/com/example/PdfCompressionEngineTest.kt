package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.PdfCompressionEngine
import com.example.model.PdfCompressionOptions
import com.example.model.PdfCompressionPreset
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.util.GregorianCalendar
import java.util.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfCompressionEngineTest {

    private fun createSyntheticPhotoBitmap(width: Int, height: Int, seed: Int = 42): Bitmap {
        val pixels = IntArray(width * height)
        val rng = Random(seed.toLong())
        for (y in 0 until height) {
            val rowOff = y * width
            val baseR = (y * 255) / height
            for (x in 0 until width) {
                val baseG = (x * 255) / width
                val baseB = ((x + y) * 127) / (width + height)
                val jitter = rng.nextInt(32) - 16
                val r = (baseR + jitter).coerceIn(0, 255)
                val g = (baseG + jitter).coerceIn(0, 255)
                val b = (baseB + jitter).coerceIn(0, 255)
                pixels[rowOff + x] = Color.rgb(r, g, b)
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    private fun createBloatedPdf(context: Context, name: String): File {
        PDFBoxResourceLoader.init(context.applicationContext)
        val file = File(context.cacheDir, name)
        val largePhoto = createSyntheticPhotoBitmap(2400, 1600, seed = 101)
        val thumbBmp = createSyntheticPhotoBitmap(200, 150, seed = 7)

        try {
            PDDocument().use { doc ->
                // Redundant DocumentInfo + preserved BananaHighlightMetadata
                doc.documentInformation = PDDocumentInformation().apply {
                    title = "Field Photography Report"
                    author = "Redundant Author Name"
                    creator = "Desktop Publishing Suite v9.4"
                    producer = "Bloat Producer Engine"
                    subject = "High resolution field scans"
                    keywords = "archive, scan, photo, redundant"
                    creationDate = GregorianCalendar(2026, 1, 15)
                    modificationDate = GregorianCalendar(2026, 2, 10)
                    setCustomMetadataValue("BananaHighlightMetadata", """[{"id":"hl_keep_1"}]""")
                }

                // Heavy 32 KB XMP metadata packet on Catalog
                val xmpBody = buildString {
                    append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">")
                    repeat(500) { idx ->
                        append("<rdf:li>Redundant XMP history entry #$idx with padding payload</rdf:li>")
                    }
                    append("</x:xmpmeta>")
                }.toByteArray(Charsets.UTF_8)
                doc.documentCatalog.metadata = PDMetadata(doc, ByteArrayInputStream(xmpBody))

                // Catalog PieceInfo bloat
                val catalogPiece = COSDictionary().apply {
                    setString(COSName.getPDFName("PrivateData"), "A".repeat(4096))
                }
                doc.documentCatalog.cosObject.setItem(COSName.getPDFName("PieceInfo"), catalogPiece)

                // Shared large image used across 2 pages
                val sharedImage = LosslessFactory.createFromImage(doc, largePhoto)
                val thumbStream = LosslessFactory.createFromImage(doc, thumbBmp).cosObject

                for (p in 0 until 2) {
                    val page = PDPage(PDRectangle.LETTER)
                    doc.addPage(page)

                    // Add page-level metadata, embedded /Thumb, and /PieceInfo
                    page.cosObject.setItem(
                        COSName.METADATA,
                        PDMetadata(doc, ByteArrayInputStream("<pageMeta>${"X".repeat(2048)}</pageMeta>".toByteArray())).cosObject
                    )
                    page.cosObject.setItem(COSName.THUMB, thumbStream)
                    page.cosObject.setItem(
                        COSName.getPDFName("PieceInfo"),
                        COSDictionary().apply { setString(COSName.getPDFName("AppBlob"), "B".repeat(2048)) }
                    )

                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, false).use { cs ->
                        cs.drawImage(sharedImage, 36f, 220f, 540f, 360f)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                        cs.newLineAtOffset(48f, 740f)
                        cs.showText("Compression Benchmark Page ${p + 1}")
                        cs.endText()
                    }
                }

                doc.save(file)
            }
        } finally {
            largePhoto.recycle()
            thumbBmp.recycle()
        }
        return file
    }

    @Test
    fun `analyzePdf detects large images, metadata streams, thumbnails, and PieceInfo`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = PdfCompressionEngine(context)
        val source = createBloatedPdf(context, "compress_audit_input.pdf")

        val analysis = engine.analyzePdf(source)
        assertEquals(2, analysis.pageCount)
        assertEquals(1, analysis.totalImageCount) // deduplicated shared image across 2 pages
        assertEquals(1, analysis.largeImageCount)
        assertTrue("Expected significant image bytes", analysis.totalImageBytes > 500_000L)
        assertTrue(analysis.hasXmpMetadata)
        assertTrue(analysis.hasDocumentInfo)
        assertTrue(analysis.hasPageThumbnails)
        assertTrue(analysis.hasPieceInfo)
        assertTrue(analysis.metadataBytes > 20_000L)
    }

    @Test
    fun `balanced compression resizes large images, strips metadata, preserves highlights, and cuts size sharply`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = PdfCompressionEngine(context)
        val source = createBloatedPdf(context, "compress_balanced_input.pdf")
        val output = File(context.cacheDir, "compress_balanced_output.pdf")

        val options = PdfCompressionOptions.forPreset(PdfCompressionPreset.BALANCED)
        val result = engine.compressPdf(source, output, options).getOrThrow()

        assertTrue(output.exists())
        assertTrue(
            "Expected >65% file size reduction, got ${result.reductionPercent}% (${result.originalSizeBytes} -> ${result.compressedSizeBytes})",
            result.reductionPercent > 65f
        )
        assertEquals(1, result.imagesProcessed) // shared image deduplicated
        assertEquals(1, result.imagesResized)
        assertEquals(1, result.imagesRecompressed)
        assertTrue("Expected redundant metadata entries removed", result.metadataEntriesRemoved >= 10)
        assertFalse(result.wasAlreadyOptimal)

        // Inspect resulting PDF structure, image dimensions, metadata removal, text & renderability
        PDDocument.load(output).use { doc ->
            assertEquals(2, doc.numberOfPages)
            assertNull("Catalog XMP should be stripped", doc.documentCatalog.cosObject.getDictionaryObject(COSName.METADATA))
            assertNull("Catalog PieceInfo should be stripped", doc.documentCatalog.cosObject.getDictionaryObject(COSName.getPDFName("PieceInfo")))

            val info = doc.documentInformation
            assertNull("Redundant author should be stripped", info.author)
            assertNull("Redundant producer should be stripped", info.producer)
            assertNull("Redundant creator should be stripped", info.creator)
            assertEquals(
                """[{"id":"hl_keep_1"}]""",
                info.getCustomMetadataValue("BananaHighlightMetadata")
            )

            // Verify image on both pages points to the resized image <= 1440px
            val page0 = doc.getPage(0)
            assertNull("Page Thumb should be stripped", page0.cosObject.getDictionaryObject(COSName.THUMB))
            assertNull("Page Metadata should be stripped", page0.cosObject.getDictionaryObject(COSName.METADATA))
            assertNull("Page PieceInfo should be stripped", page0.cosObject.getDictionaryObject(COSName.getPDFName("PieceInfo")))

            val img0 = page0.resources.xObjectNames
                .mapNotNull { page0.resources.getXObject(it) as? PDImageXObject }
                .first()
            val page1 = doc.getPage(1)
            val img1 = page1.resources.xObjectNames
                .mapNotNull { page1.resources.getXObject(it) as? PDImageXObject }
                .first()

            assertTrue("Expected resized width <= 1440, was ${img0.width}", img0.width <= 1440)
            assertTrue("Expected resized height <= 1440, was ${img0.height}", img0.height <= 1440)
            assertEquals("Shared image should stay deduplicated across pages", img0.width, img1.width)

            // Verify text extraction & rendering remain intact
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains("Compression Benchmark Page 1"))
            assertTrue(text.contains("Compression Benchmark Page 2"))

            val renderer = PDFRenderer(doc)
            val rendered = renderer.renderImageWithDPI(0, 72f)
            assertTrue(rendered.width > 0 && rendered.height > 0)
            rendered.recycle()
        }
    }

    @Test
    fun `maximum grayscale preset compresses even smaller than balanced preset`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = PdfCompressionEngine(context)
        val source = createBloatedPdf(context, "compress_max_input.pdf")
        val balancedOut = File(context.cacheDir, "compress_compare_balanced.pdf")
        val maxOut = File(context.cacheDir, "compress_compare_max.pdf")

        val balanced = engine.compressPdf(
            source,
            balancedOut,
            PdfCompressionOptions.forPreset(PdfCompressionPreset.BALANCED)
        ).getOrThrow()

        val maximum = engine.compressPdf(
            source,
            maxOut,
            PdfCompressionOptions.forPreset(PdfCompressionPreset.MAXIMUM).copy(convertImagesToGrayscale = true)
        ).getOrThrow()

        assertTrue(
            "Expected Maximum+Grayscale (${maximum.compressedSizeBytes}) < Balanced (${balanced.compressedSizeBytes})",
            maximum.compressedSizeBytes < balanced.compressedSizeBytes
        )
        PDDocument.load(maxOut).use { doc ->
            val img = doc.getPage(0).resources.xObjectNames
                .mapNotNull { doc.getPage(0).resources.getXObject(it) as? PDImageXObject }
                .first()
            assertTrue("Expected max edge <= 960, got ${maxOf(img.width, img.height)}", maxOf(img.width, img.height) <= 960)
        }
    }
}
