package com.example.engine

import android.content.Context
import com.example.model.PdfProtectOptions
import com.example.model.PdfSecurityActionResult
import com.example.model.PdfSecurityStatus
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Volatile, memory-only cache of user-entered PDF open passwords for the active app session.
 * Passwords are never persisted to disk, logs, or SharedPreferences/DataStore.
 */
object PdfPasswordSession {
    private val passwordsByCanonicalPath = ConcurrentHashMap<String, String>()

    private fun keyFor(file: File): String = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)

    fun getPassword(file: File): String? = passwordsByCanonicalPath[keyFor(file)]

    fun setPassword(file: File, password: String) {
        if (password.isEmpty()) {
            passwordsByCanonicalPath.remove(keyFor(file))
        } else {
            passwordsByCanonicalPath[keyFor(file)] = password
        }
    }

    fun clearPassword(file: File) {
        passwordsByCanonicalPath.remove(keyFor(file))
    }

    fun hasPassword(file: File): Boolean = passwordsByCanonicalPath.containsKey(keyFor(file))

    fun clearAll() {
        passwordsByCanonicalPath.clear()
    }

    /**
     * Loads a PDF document using an explicit password if supplied, otherwise the in-memory
     * session password for [file], falling back to an empty password for unprotected PDFs.
     */
    fun loadDocument(file: File, explicitPassword: String? = null): PDDocument {
        val pwd = explicitPassword ?: getPassword(file)
        if (!pwd.isNullOrEmpty()) {
            return try {
                PDDocument.load(file, pwd)
            } catch (e: InvalidPasswordException) {
                if (explicitPassword != null) {
                    throw e
                }
                // Cached password may be stale if the file was replaced externally; try unencrypted open.
                clearPassword(file)
                PDDocument.load(file)
            }
        }
        return PDDocument.load(file)
    }
}

/**
 * Manages PDF open password protection and removal using PDFBox-Android's
 * [StandardProtectionPolicy] (AES-256 / AES-128) and [AccessPermission].
 */
class PdfSecurityEngine(context: Context) {

    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    suspend fun inspectSecurity(pdfFile: File): PdfSecurityStatus = withContext(Dispatchers.IO) {
        if (!pdfFile.exists()) {
            return@withContext PdfSecurityStatus(
                isEncrypted = false,
                requiresOpenPassword = false,
                isUnlockedInSession = false
            )
        }

        // First probe without any password to determine if an open password is required
        val unauthenticatedDoc = try {
            PDDocument.load(pdfFile)
        } catch (_: InvalidPasswordException) {
            null
        }

        if (unauthenticatedDoc != null) {
            return@withContext unauthenticatedDoc.use { doc ->
                val encrypted = doc.isEncrypted
                val keyBits = if (encrypted) (doc.encryption?.length ?: 128) else 0
                val perm = doc.currentAccessPermission
                PdfSecurityStatus(
                    isEncrypted = encrypted,
                    requiresOpenPassword = false,
                    isUnlockedInSession = false,
                    encryptionKeyLengthBits = keyBits,
                    canPrint = perm?.canPrint() ?: true,
                    canExtractContent = perm?.canExtractContent() ?: true,
                    canModify = perm?.canModify() ?: true,
                    canModifyAnnotations = perm?.canModifyAnnotations() ?: true
                )
            }
        }

        // File requires an open password; check if the current session already unlocked it
        val sessionPwd = PdfPasswordSession.getPassword(pdfFile)
        if (!sessionPwd.isNullOrEmpty()) {
            val unlocked = runCatching {
                PDDocument.load(pdfFile, sessionPwd).use { doc ->
                    val keyBits = doc.encryption?.length ?: 128
                    val perm = doc.currentAccessPermission
                    PdfSecurityStatus(
                        isEncrypted = true,
                        requiresOpenPassword = true,
                        isUnlockedInSession = true,
                        encryptionKeyLengthBits = keyBits,
                        canPrint = perm?.canPrint() ?: true,
                        canExtractContent = perm?.canExtractContent() ?: true,
                        canModify = perm?.canModify() ?: true,
                        canModifyAnnotations = perm?.canModifyAnnotations() ?: true
                    )
                }
            }.getOrNull()
            if (unlocked != null) return@withContext unlocked
            PdfPasswordSession.clearPassword(pdfFile)
        }

        PdfSecurityStatus(
            isEncrypted = true,
            requiresOpenPassword = true,
            isUnlockedInSession = false,
            encryptionKeyLengthBits = 256,
            canPrint = false,
            canExtractContent = false,
            canModify = false,
            canModifyAnnotations = false
        )
    }

    suspend fun verifyAndUnlock(pdfFile: File, password: String): Result<PdfSecurityStatus> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(pdfFile.exists()) { "PDF file not found." }
                try {
                    PDDocument.load(pdfFile, password).use { doc ->
                        val keyBits = if (doc.isEncrypted) (doc.encryption?.length ?: 128) else 0
                        val perm = doc.currentAccessPermission
                        if (doc.isEncrypted) {
                            PdfPasswordSession.setPassword(pdfFile, password)
                        }
                        PdfSecurityStatus(
                            isEncrypted = doc.isEncrypted,
                            requiresOpenPassword = doc.isEncrypted && password.isNotEmpty(),
                            isUnlockedInSession = doc.isEncrypted,
                            encryptionKeyLengthBits = keyBits,
                            canPrint = perm?.canPrint() ?: true,
                            canExtractContent = perm?.canExtractContent() ?: true,
                            canModify = perm?.canModify() ?: true,
                            canModifyAnnotations = perm?.canModifyAnnotations() ?: true
                        )
                    }
                } catch (_: InvalidPasswordException) {
                    throw IllegalArgumentException("Incorrect password. Please check and try again.")
                }
            }
        }

    /**
     * Encrypts [sourceFile] with an open (user) password and writes the protected PDF atomically
     * to [outputFile]. Supports both locking an unprotected PDF and updating the password on an
     * already-protected PDF when [currentPassword] (or a valid session password) is available.
     */
    suspend fun setOpenPassword(
        sourceFile: File,
        outputFile: File,
        options: PdfProtectOptions,
        currentPassword: String? = null,
        keepUnlockedInSession: Boolean = true
    ): Result<PdfSecurityActionResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists()) { "Source PDF file not found." }
            require(options.userPassword.isNotEmpty()) { "Open password cannot be empty." }

            val effectiveOwnerPassword = options.ownerPassword.ifBlank { options.userPassword }
            val doc = try {
                PdfPasswordSession.loadDocument(sourceFile, currentPassword)
            } catch (_: InvalidPasswordException) {
                throw IllegalArgumentException("Current password is incorrect.")
            }

            doc.use { pdDoc ->
                val accessPermission = AccessPermission().apply {
                    setCanPrint(options.allowPrinting)
                    setCanPrintDegraded(options.allowPrinting)
                    setCanExtractContent(options.allowCopyingText)
                    setCanExtractForAccessibility(true)
                    setCanModify(options.allowModifying)
                    setCanModifyAnnotations(options.allowAnnotations)
                    setCanFillInForm(options.allowModifying || options.allowAnnotations)
                    setCanAssembleDocument(options.allowModifying)
                }

                val policy = StandardProtectionPolicy(
                    effectiveOwnerPassword,
                    options.userPassword,
                    accessPermission
                ).apply {
                    encryptionKeyLength = options.strength.keyLengthBits
                    isPreferAES = true
                }

                pdDoc.isAllSecurityToBeRemoved = false
                pdDoc.protect(policy)

                saveAtomically(pdDoc, outputFile)
            }

            // Confirm the saved PDF genuinely requires the new open password
            val requiresPasswordVerified = try {
                PDDocument.load(outputFile).use { false }
            } catch (_: InvalidPasswordException) {
                true
            }
            if (!requiresPasswordVerified) {
                error("PDF encryption verification failed.")
            }

            if (keepUnlockedInSession) {
                PdfPasswordSession.setPassword(outputFile, options.userPassword)
            } else {
                PdfPasswordSession.clearPassword(outputFile)
            }

            val base = sourceFile.nameWithoutExtension
                .substringAfter('_', sourceFile.nameWithoutExtension)
                .removeSuffix("_protected")
                .ifBlank { "document" }

            PdfSecurityActionResult(
                outputFilePath = outputFile.absolutePath,
                suggestedFileName = "${base}_protected.pdf",
                isNowProtected = true,
                encryptionKeyLengthBits = options.strength.keyLengthBits,
                summaryMessage = "Open password applied with ${options.strength.label} encryption."
            )
        }
    }

    /**
     * Removes open password protection and encryption from [sourceFile] using [currentPassword]
     * (or the active verified session password when [currentPassword] is null/blank) and writes
     * the unprotected PDF atomically to [outputFile].
     */
    suspend fun removeOpenPassword(
        sourceFile: File,
        outputFile: File,
        currentPassword: String? = null
    ): Result<PdfSecurityActionResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists()) { "Source PDF file not found." }
            val resolvedPassword = currentPassword?.takeIf { it.isNotEmpty() }
                ?: PdfPasswordSession.getPassword(sourceFile)
                ?: ""

            val doc = try {
                PDDocument.load(sourceFile, resolvedPassword)
            } catch (_: InvalidPasswordException) {
                throw IllegalArgumentException("Incorrect password. Enter the current open password to remove protection.")
            }

            doc.use { pdDoc ->
                pdDoc.isAllSecurityToBeRemoved = true
                saveAtomically(pdDoc, outputFile)
            }

            // Confirm the saved PDF now opens cleanly without any password
            PDDocument.load(outputFile).use { verified ->
                if (verified.isEncrypted) {
                    error("PDF still reports encryption after removal.")
                }
            }

            PdfPasswordSession.clearPassword(outputFile)
            if (outputFile.canonicalPath == sourceFile.canonicalPath) {
                PdfPasswordSession.clearPassword(sourceFile)
            }

            val base = sourceFile.nameWithoutExtension
                .substringAfter('_', sourceFile.nameWithoutExtension)
                .removeSuffix("_protected")
                .removeSuffix("_unlocked")
                .ifBlank { "document" }

            PdfSecurityActionResult(
                outputFilePath = outputFile.absolutePath,
                suggestedFileName = "${base}_unlocked.pdf",
                isNowProtected = false,
                encryptionKeyLengthBits = 0,
                summaryMessage = "Open password removed. The PDF now opens without a password."
            )
        }
    }

    private fun saveAtomically(doc: PDDocument, targetFile: File) {
        targetFile.parentFile?.mkdirs()
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.sec.tmp")
        if (tmpFile.exists()) tmpFile.delete()
        doc.save(tmpFile)
        if (targetFile.exists() && !targetFile.delete()) {
            // Copy overwrite fallback when target cannot be unlinked first
            tmpFile.copyTo(targetFile, overwrite = true)
            tmpFile.delete()
            return
        }
        if (!tmpFile.renameTo(targetFile)) {
            tmpFile.copyTo(targetFile, overwrite = true)
            tmpFile.delete()
        }
    }
}
