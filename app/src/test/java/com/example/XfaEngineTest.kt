package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.XfaEngine
import com.example.model.XfaFieldType
import com.example.model.XfaPresence
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class XfaEngineTest {

    private lateinit var context: Context
    private lateinit var xfaEngine: XfaEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        xfaEngine = XfaEngine()
    }

    @Test
    fun `dynamic COSArray XFA form inspects packets, sections, repeating rows, radio group, and FormCalc totals`() = runTest {
        val pdfFile = File(context.cacheDir, "cbf_dynamic_xfa_test.pdf")
        if (pdfFile.exists()) pdfFile.delete()

        xfaEngine.createSampleCanadaBookFundXfaPdf(pdfFile)
        assertTrue(pdfFile.exists())

        val result = xfaEngine.inspectXfa(pdfFile)
        assertTrue(result.hasXfa)
        assertEquals(XfaPresence.DYNAMIC_XFA, result.xfaPresence)
        assertTrue("Expected dynamic shell detection for 'Please wait...' page", result.isDynamicShellOnly)
        assertTrue("Expected COSArray packet storage mode", result.packetStorageMode.startsWith("COSArray"))
        assertEquals(6, result.packets.size)
        assertTrue(result.sections.size >= 4)

        // Verify display/save choice list mapping (Ontario <-> ON)
        val province = result.fields.first { it.name == "Province" }
        assertEquals(XfaFieldType.CHOICE, province.fieldType)
        assertEquals("ON", province.value)
        assertTrue(province.options.contains("ON"))
        assertTrue(province.optionLabels.contains("Ontario"))

        // Verify Radio Group (<exclGroup>)
        val stream = result.fields.first { it.name == "FundingStream" }
        assertEquals(XfaFieldType.RADIO, stream.fieldType)
        assertEquals("SFP", stream.value)
        assertEquals(2, stream.options.size)

        // Verify custom checkbox values (Yes/No)
        val certify = result.fields.first { it.name == "CertifyAccuracy" }
        assertEquals(XfaFieldType.CHECKBOX, certify.fieldType)
        assertEquals("Yes", certify.checkedValue)
        assertEquals("No", certify.uncheckedValue)
        assertTrue(XfaEngine.isCheckboxChecked(certify.value, certify.checkedValue))

        // Verify repeating rows & initial FormCalc totals
        val amountFields = result.fields.filter { it.name == "Amount" }
        assertEquals(2, amountFields.size)
        assertEquals("14250.00", amountFields[0].value)
        assertEquals("21750.00", amountFields[1].value)

        val totalField = result.fields.first { it.name == "TotalEligibleExpenses" }
        assertTrue(totalField.isCalculated)
        assertEquals("36000.00", totalField.value)

        val fedField = result.fields.first { it.name == "FederalContribution" }
        assertTrue(fedField.isCalculated)
        assertEquals("27000.00", fedField.value)
    }

    @Test
    fun `repeating rows add, recalculate FormCalc live, persist in COSArray, and prune on remove`() = runTest {
        val pdfFile = File(context.cacheDir, "cbf_roundtrip_test.pdf")
        if (pdfFile.exists()) pdfFile.delete()
        xfaEngine.createSampleCanadaBookFundXfaPdf(pdfFile)

        val initial = xfaEngine.inspectXfa(pdfFile)
        val groupPath = initial.fields.first { it.name == "Amount" }.repeatingGroupPath!!

        // 1. Add a 3rd repeating expense row & populate it
        val withRow3 = XfaEngine.addRepeatingRow(initial.fields, groupPath).map { f ->
            when {
                f.name == "LegalName" -> f.copy(value = "Pacific Cedar Books Ltd.")
                f.name == "Description" && f.instanceIndex == 2 -> f.copy(value = "Accessible EPUB3 conversion")
                f.name == "Category" && f.instanceIndex == 2 -> f.copy(value = "DIGITAL")
                f.name == "Amount" && f.instanceIndex == 2 -> f.copy(value = "4000.00")
                else -> f
            }
        }
        val recalculated = XfaEngine.evaluateCalculations(withRow3)
        assertEquals("40000.00", recalculated.first { it.name == "TotalEligibleExpenses" }.value)
        assertEquals("30000.00", recalculated.first { it.name == "FederalContribution" }.value)

        // 2. Save edits and verify COSArray structure is preserved in-place
        val saveRes = xfaEngine.applyFieldEdits(pdfFile, recalculated)
        assertTrue("Save failed: ${saveRes.exceptionOrNull()}", saveRes.isSuccess)

        PDDocument.load(pdfFile).use { doc ->
            val xfaCos = doc.documentCatalog.acroForm?.xfa?.cosObject
            assertTrue("Expected /XFA to remain a COSArray after save", xfaCos is COSArray)
            assertEquals(12, (xfaCos as COSArray).size()) // 6 name/stream pairs
        }

        // 3. Re-inspect and confirm all 3 rows + legal name persisted
        val reloaded = xfaEngine.inspectXfa(pdfFile)
        assertEquals("Pacific Cedar Books Ltd.", reloaded.fields.first { it.name == "LegalName" }.value)
        val reloadedAmounts = reloaded.fields.filter { it.name == "Amount" }
        assertEquals(3, reloadedAmounts.size)
        assertEquals("4000.00", reloadedAmounts[2].value)
        assertEquals("40000.00", reloaded.fields.first { it.name == "TotalEligibleExpenses" }.value)

        // 4. Remove row #1 (21750.00) and verify pruning + recalculation (14250 + 4000 = 18250)
        val afterRemove = XfaEngine.removeRepeatingRow(reloaded.fields, groupPath, instanceIndex = 1)
        assertEquals("18250.00", afterRemove.first { it.name == "TotalEligibleExpenses" }.value)
        assertTrue(xfaEngine.applyFieldEdits(pdfFile, afterRemove).isSuccess)

        val reloadedAfterPrune = xfaEngine.inspectXfa(pdfFile)
        assertEquals(2, reloadedAfterPrune.fields.filter { it.name == "Amount" }.size)
        assertEquals("18250.00", reloadedAfterPrune.fields.first { it.name == "TotalEligibleExpenses" }.value)
    }

    @Test
    fun `flattenXfaToStandardPdf exports filled Dynamic XFA form into readable standard PDF`() = runTest {
        val srcPdf = File(context.cacheDir, "cbf_flatten_src.pdf")
        val flatPdf = File(context.cacheDir, "cbf_flattened_out.pdf")
        if (srcPdf.exists()) srcPdf.delete()
        if (flatPdf.exists()) flatPdf.delete()

        xfaEngine.createSampleCanadaBookFundXfaPdf(srcPdf)
        val inspection = xfaEngine.inspectXfa(srcPdf)

        val flattenResult = xfaEngine.flattenXfaToStandardPdf(
            inspection = inspection,
            filledFields = inspection.fields,
            destFile = flatPdf
        )
        assertTrue("Flatten failed: ${flattenResult.exceptionOrNull()}", flattenResult.isSuccess)
        assertTrue(flatPdf.exists() && flatPdf.length() > 1024)

        PDDocument.load(flatPdf).use { doc ->
            assertTrue("Expected at least 1 page in flattened PDF", doc.numberOfPages >= 1)
            val text = PDFTextStripper().getText(doc)
            assertTrue("Expected organization name in flattened PDF", text.contains("Northern Maple Literary Press Inc."))
            assertTrue("Expected calculated total in flattened PDF", text.contains("36000.00"))
            assertTrue("Expected display label for province", text.contains("Ontario"))
            assertFalse("Flattened PDF should not be an XFA shell", text.contains("Please wait..."))
        }
    }
}
