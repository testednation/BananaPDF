package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.PdfDocumentEngine
import com.example.engine.PdfPasswordSession
import com.example.engine.PdfSecurityEngine
import com.example.model.PdfEncryptionStrength
import com.example.model.PdfProtectOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfSecurityEngineTest {

    @After
    fun tearDown() {
        PdfPasswordSession.clearAll()
    }

    private fun createSamplePdf(context: Context, name: String): File {
        PDFBoxResourceLoader.init(context.applicationContext)
        val file = File(context.cacheDir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Confidential Archival Ledger 2026")
                cs.endText()
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun `set open password encrypts pdf with AES-256, rejects bad passwords, and unlocks cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val securityEngine = PdfSecurityEngine(context)
        val docEngine = PdfDocumentEngine(context)
        val pdfFile = createSamplePdf(context, "sec_set_open_pwd.pdf")

        // Initially unencrypted
        val beforeStatus = securityEngine.inspectSecurity(pdfFile)
        assertFalse(beforeStatus.isEncrypted)
        assertFalse(beforeStatus.requiresOpenPassword)

        // Apply AES-256 open password in-place and lock session immediately
        val options = PdfProtectOptions(
            userPassword = "BananaSecret#2026",
            strength = PdfEncryptionStrength.AES_256,
            allowPrinting = true,
            allowCopyingText = false,
            allowModifying = false,
            allowAnnotations = true
        )
        val protectRes = securityEngine.setOpenPassword(
            sourceFile = pdfFile,
            outputFile = pdfFile,
            options = options,
            keepUnlockedInSession = false
        ).getOrThrow()

        assertTrue(protectRes.isNowProtected)
        assertEquals(256, protectRes.encryptionKeyLengthBits)

        // Direct open without password MUST fail with InvalidPasswordException
        try {
            PDDocument.load(pdfFile).use {
                fail("Expected InvalidPasswordException when opening protected PDF without password")
            }
        } catch (_: InvalidPasswordException) {
            // Expected
        }

        // Workspace inspection must NOT crash on locked PDF; reports locked summary
        val lockedSummary = docEngine.inspectDocumentSummary("sec_1", "Ledger.pdf", pdfFile)
        assertTrue(lockedSummary.isPasswordProtected)
        assertFalse(lockedSummary.isUnlockedInSession)

        // Wrong password rejected
        val badUnlock = securityEngine.verifyAndUnlock(pdfFile, "WrongPassword")
        assertTrue(badUnlock.isFailure)

        // Correct password unlocks session and permits reading + rendering
        val goodUnlock = securityEngine.verifyAndUnlock(pdfFile, "BananaSecret#2026").getOrThrow()
        assertTrue(goodUnlock.isEncrypted)
        assertTrue(goodUnlock.requiresOpenPassword)
        assertTrue(goodUnlock.isUnlockedInSession)
        assertEquals(256, goodUnlock.encryptionKeyLengthBits)

        val unlockedSummary = docEngine.inspectDocumentSummary("sec_1", "Ledger.pdf", pdfFile)
        assertTrue(unlockedSummary.isPasswordProtected)
        assertTrue(unlockedSummary.isUnlockedInSession)
        assertEquals(1, unlockedSummary.pageCount)

        PdfPasswordSession.loadDocument(pdfFile).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains("Confidential Archival Ledger 2026"))
            val bmp = PDFRenderer(doc).renderImageWithDPI(0, 72f)
            assertTrue(bmp.width > 0 && bmp.height > 0)
            bmp.recycle()
        }
    }

    @Test
    fun `remove open password rejects wrong password and produces unencrypted pdf on valid password`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val securityEngine = PdfSecurityEngine(context)
        val pdfFile = createSamplePdf(context, "sec_remove_open_pwd.pdf")

        // First lock with open password
        securityEngine.setOpenPassword(
            sourceFile = pdfFile,
            outputFile = pdfFile,
            options = PdfProtectOptions(
                userPassword = "VaultPass99",
                strength = PdfEncryptionStrength.AES_128
            ),
            keepUnlockedInSession = false
        ).getOrThrow()

        // Attempt removal with wrong password -> must fail and leave PDF protected
        val badRemove = securityEngine.removeOpenPassword(pdfFile, pdfFile, currentPassword = "NotThePassword")
        assertTrue(badRemove.isFailure)
        assertTrue(securityEngine.inspectSecurity(pdfFile).requiresOpenPassword)

        // Remove with correct password -> succeeds and PDF opens cleanly with no password
        val goodRemove = securityEngine.removeOpenPassword(pdfFile, pdfFile, currentPassword = "VaultPass99").getOrThrow()
        assertFalse(goodRemove.isNowProtected)
        assertEquals(0, goodRemove.encryptionKeyLengthBits)

        val afterStatus = securityEngine.inspectSecurity(pdfFile)
        assertFalse(afterStatus.isEncrypted)
        assertFalse(afterStatus.requiresOpenPassword)
        assertFalse(PdfPasswordSession.hasPassword(pdfFile))

        PDDocument.load(pdfFile).use { doc ->
            assertFalse(doc.isEncrypted)
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains("Confidential Archival Ledger 2026"))
        }
    }

    @Test
    fun `change open password replaces old password with new password`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val securityEngine = PdfSecurityEngine(context)
        val pdfFile = createSamplePdf(context, "sec_change_open_pwd.pdf")

        securityEngine.setOpenPassword(
            sourceFile = pdfFile,
            outputFile = pdfFile,
            options = PdfProtectOptions(userPassword = "OldPass123"),
            keepUnlockedInSession = false
        ).getOrThrow()

        // Update to new password
        securityEngine.setOpenPassword(
            sourceFile = pdfFile,
            outputFile = pdfFile,
            options = PdfProtectOptions(
                userPassword = "NewPass456",
                strength = PdfEncryptionStrength.AES_256
            ),
            currentPassword = "OldPass123",
            keepUnlockedInSession = false
        ).getOrThrow()

        assertTrue(securityEngine.verifyAndUnlock(pdfFile, "OldPass123").isFailure)
        assertTrue(securityEngine.verifyAndUnlock(pdfFile, "NewPass456").isSuccess)
    }
}
