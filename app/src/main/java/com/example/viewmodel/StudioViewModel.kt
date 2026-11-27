package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.BatchOcrEngine
import com.example.engine.BookmarkRepository
import com.example.engine.FormFieldDetectorEngine
import com.example.engine.K2PdfReflowEngine
import com.example.engine.OcrEngine
import com.example.engine.PdfCompressionEngine
import com.example.engine.PdfDocumentEngine
import com.example.engine.PdfNUpEngine
import com.example.engine.PdfPasswordSession
import com.example.engine.PdfSecurityEngine
import com.example.engine.PdfSignatureEngine
import com.example.engine.ReflowBookExportEngine
import com.example.engine.ResourceExtractorEngine
import com.example.engine.SignatureRepository
import com.example.engine.StudioActionsCodec
import com.example.engine.XfaEngine
import com.example.model.AnnotationToolType
import com.example.model.AppStartupDestination
import com.example.model.AppStartupPreferences
import com.example.model.BatchOcrDocumentItem
import com.example.model.BatchOcrItemStatus
import com.example.model.BatchOcrOptions
import com.example.model.BatchOcrSessionState
import com.example.model.DetectedFormField
import com.example.model.FavoriteDocumentConfig
import com.example.model.FavoriteOpenAction
import com.example.model.NUpConfig
import com.example.model.NUpGenerationResult
import com.example.model.NUpMode
import com.example.model.NormalizedRect
import com.example.model.OcrPageResult
import com.example.model.OcrRegionExtractionResult
import com.example.model.OcrSearchMatch
import com.example.model.PdfAnnotationItem
import com.example.model.PdfBookmarkItem
import com.example.model.PdfCompressionAnalysis
import com.example.model.PdfCompressionOptions
import com.example.model.PdfCompressionPreset
import com.example.model.PdfCompressionResult
import com.example.model.PdfHighlightMetadataRecord
import com.example.model.PdfPageInfo
import com.example.model.PdfPageOrganizeEntry
import com.example.model.PdfProtectOptions
import com.example.model.PdfSecurityActionResult
import com.example.model.PdfSecurityStatus
import com.example.model.PdfSignResult
import com.example.model.PdfSignSaveMode
import com.example.model.PlacedSignature
import com.example.model.ReflowDocumentBook
import com.example.model.ReflowLivePreviewResult
import com.example.model.ReflowReaderPreferences
import com.example.model.ReflowSettings
import com.example.model.ReflowedPageOutput
import com.example.model.ResourceExtractionSummary
import com.example.model.SavedQuickActionType
import com.example.model.SavedRepeatableAction
import com.example.model.SavedSignature
import com.example.model.SignatureStroke
import com.example.model.StudioTab
import com.example.model.WorkspaceDocument
import com.example.model.XfaFormField
import com.example.model.XfaInspectionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private val Context.studioDataStore by preferencesDataStore(name = "folio_studio_prefs")

sealed interface ResourceUiState<out T> {
    data object Idle : ResourceUiState<Nothing>
    data object Loading : ResourceUiState<Nothing>
    data class Ready<T>(val data: T) : ResourceUiState<T>
    data class Error(val message: String) : ResourceUiState<Nothing>
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val pdfEngine = PdfDocumentEngine(appContext)
    private val xfaEngine = XfaEngine()
    private val resourceEngine = ResourceExtractorEngine(appContext)
    private val reflowEngine = K2PdfReflowEngine(appContext)
    private val ocrEngine = OcrEngine()
    private val bookmarkRepository = BookmarkRepository(appContext)
    private val formFieldDetector = FormFieldDetectorEngine()
    private val compressionEngine = PdfCompressionEngine(appContext)
    private val securityEngine = PdfSecurityEngine(appContext)
    private val nupEngine = PdfNUpEngine(appContext)
    private val signatureRepository = SignatureRepository(appContext)
    private val signatureEngine = PdfSignatureEngine(appContext)
    private val reflowBookEngine = ReflowBookExportEngine(appContext, ocrEngine)
    private val batchOcrEngine = BatchOcrEngine(appContext, pdfEngine, ocrEngine)

    private val _documents = MutableStateFlow<List<WorkspaceDocument>>(emptyList())
    val documents: StateFlow<List<WorkspaceDocument>> = _documents.asStateFlow()

    private val _activeDocument = MutableStateFlow<WorkspaceDocument?>(null)
    val activeDocument: StateFlow<WorkspaceDocument?> = _activeDocument.asStateFlow()

    private val _currentPageIndex = MutableStateFlow(0)
    val currentPageIndex: StateFlow<Int> = _currentPageIndex.asStateFlow()

    private val _pageInfos = MutableStateFlow<List<PdfPageInfo>>(emptyList())
    val pageInfos: StateFlow<List<PdfPageInfo>> = _pageInfos.asStateFlow()

    private val _renderedPageBitmap = MutableStateFlow<Bitmap?>(null)
    val renderedPageBitmap: StateFlow<Bitmap?> = _renderedPageBitmap.asStateFlow()

    private val _pageThumbnails = MutableStateFlow<Map<Int, Bitmap>>(emptyMap())
    val pageThumbnails: StateFlow<Map<Int, Bitmap>> = _pageThumbnails.asStateFlow()

    private val _annotations = MutableStateFlow<List<PdfAnnotationItem>>(emptyList())
    val annotations: StateFlow<List<PdfAnnotationItem>> = _annotations.asStateFlow()

    private val _highlightMetadata = MutableStateFlow<List<PdfHighlightMetadataRecord>>(emptyList())
    val highlightMetadata: StateFlow<List<PdfHighlightMetadataRecord>> = _highlightMetadata.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<PdfBookmarkItem>>(emptyList())
    val bookmarks: StateFlow<List<PdfBookmarkItem>> = _bookmarks.asStateFlow()

    private val undoStack = ArrayDeque<List<PdfAnnotationItem>>()
    private val redoStack = ArrayDeque<List<PdfAnnotationItem>>()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _hasUnsavedAnnotations = MutableStateFlow(false)
    val hasUnsavedAnnotations: StateFlow<Boolean> = _hasUnsavedAnnotations.asStateFlow()

    private val _selectedTool = MutableStateFlow(AnnotationToolType.PAN)
    val selectedTool: StateFlow<AnnotationToolType> = _selectedTool.asStateFlow()

    private val _selectedColorArgb = MutableStateFlow(0x88FFE14D.toInt())
    val selectedColorArgb: StateFlow<Int> = _selectedColorArgb.asStateFlow()

    private val _strokeWidthPt = MutableStateFlow(3.0f)
    val strokeWidthPt: StateFlow<Float> = _strokeWidthPt.asStateFlow()

    private val _highlightWidthPt = MutableStateFlow(16f)
    val highlightWidthPt: StateFlow<Float> = _highlightWidthPt.asStateFlow()

    private val _showOcrOverlayOnCanvas = MutableStateFlow(false)
    val showOcrOverlayOnCanvas: StateFlow<Boolean> = _showOcrOverlayOnCanvas.asStateFlow()

    private val _xfaState = MutableStateFlow<ResourceUiState<XfaInspectionResult>>(ResourceUiState.Idle)
    val xfaState: StateFlow<ResourceUiState<XfaInspectionResult>> = _xfaState.asStateFlow()

    private val _resourcesState = MutableStateFlow<ResourceUiState<ResourceExtractionSummary>>(ResourceUiState.Idle)
    val resourcesState: StateFlow<ResourceUiState<ResourceExtractionSummary>> = _resourcesState.asStateFlow()

    private val _ocrResults = MutableStateFlow<Map<Int, OcrPageResult>>(emptyMap())
    val ocrResults: StateFlow<Map<Int, OcrPageResult>> = _ocrResults.asStateFlow()

    private val _ocrSearchQuery = MutableStateFlow("")
    val ocrSearchQuery: StateFlow<String> = _ocrSearchQuery.asStateFlow()

    private val _ocrSearchMatches = MutableStateFlow<List<OcrSearchMatch>>(emptyList())
    val ocrSearchMatches: StateFlow<List<OcrSearchMatch>> = _ocrSearchMatches.asStateFlow()

    private val _activeSearchMatchIndex = MutableStateFlow(0)
    val activeSearchMatchIndex: StateFlow<Int> = _activeSearchMatchIndex.asStateFlow()

    private val _isRunningOcr = MutableStateFlow(false)
    val isRunningOcr: StateFlow<Boolean> = _isRunningOcr.asStateFlow()

    private val _isRunningRegionOcr = MutableStateFlow(false)
    val isRunningRegionOcr: StateFlow<Boolean> = _isRunningRegionOcr.asStateFlow()

    private val _latestRegionOcrResult = MutableStateFlow<OcrRegionExtractionResult?>(null)
    val latestRegionOcrResult: StateFlow<OcrRegionExtractionResult?> = _latestRegionOcrResult.asStateFlow()

    private val _regionOcrHistory = MutableStateFlow<List<OcrRegionExtractionResult>>(emptyList())
    val regionOcrHistory: StateFlow<List<OcrRegionExtractionResult>> = _regionOcrHistory.asStateFlow()

    private val _batchOcrSelectedDocIds = MutableStateFlow<Set<String>>(emptySet())
    val batchOcrSelectedDocIds: StateFlow<Set<String>> = _batchOcrSelectedDocIds.asStateFlow()

    private val _batchOcrState = MutableStateFlow(BatchOcrSessionState())
    val batchOcrState: StateFlow<BatchOcrSessionState> = _batchOcrState.asStateFlow()

    private var batchOcrJob: Job? = null

    private val _detectedFormFields = MutableStateFlow<List<DetectedFormField>>(emptyList())
    val detectedFormFields: StateFlow<List<DetectedFormField>> = _detectedFormFields.asStateFlow()

    private val _showDetectedFieldsOnCanvas = MutableStateFlow(true)
    val showDetectedFieldsOnCanvas: StateFlow<Boolean> = _showDetectedFieldsOnCanvas.asStateFlow()

    private val _isDetectingForms = MutableStateFlow(false)
    val isDetectingForms: StateFlow<Boolean> = _isDetectingForms.asStateFlow()

    private val _focusedFormFieldId = MutableStateFlow<String?>(null)
    val focusedFormFieldId: StateFlow<String?> = _focusedFormFieldId.asStateFlow()

    private val _reflowSettings = MutableStateFlow(ReflowSettings())
    val reflowSettings: StateFlow<ReflowSettings> = _reflowSettings.asStateFlow()

    private val _reflowOutputs = MutableStateFlow<List<ReflowedPageOutput>>(emptyList())
    val reflowOutputs: StateFlow<List<ReflowedPageOutput>> = _reflowOutputs.asStateFlow()

    private val _reflowProgress = MutableStateFlow<Float?>(null)
    val reflowProgress: StateFlow<Float?> = _reflowProgress.asStateFlow()

    private val _reflowLivePreview = MutableStateFlow<ReflowLivePreviewResult?>(null)
    val reflowLivePreview: StateFlow<ReflowLivePreviewResult?> = _reflowLivePreview.asStateFlow()

    private val _isUpdatingReflowPreview = MutableStateFlow(false)
    val isUpdatingReflowPreview: StateFlow<Boolean> = _isUpdatingReflowPreview.asStateFlow()

    private val _reflowLivePreviewEnabled = MutableStateFlow(true)
    val reflowLivePreviewEnabled: StateFlow<Boolean> = _reflowLivePreviewEnabled.asStateFlow()

    private val _hasReflowSettingsChangedSinceRun = MutableStateFlow(false)
    val hasReflowSettingsChangedSinceRun: StateFlow<Boolean> = _hasReflowSettingsChangedSinceRun.asStateFlow()

    private var reflowPreviewJob: Job? = null
    private var cachedPreviewSourceKey: String? = null
    private var cachedPreviewSourceBitmap: Bitmap? = null

    private val _reflowBook = MutableStateFlow<ReflowDocumentBook?>(null)
    val reflowBook: StateFlow<ReflowDocumentBook?> = _reflowBook.asStateFlow()

    private val _isExtractingReflowBook = MutableStateFlow(false)
    val isExtractingReflowBook: StateFlow<Boolean> = _isExtractingReflowBook.asStateFlow()

    private val _reflowBookProgress = MutableStateFlow<Float?>(null)
    val reflowBookProgress: StateFlow<Float?> = _reflowBookProgress.asStateFlow()

    private val _reflowReaderPrefs = MutableStateFlow(ReflowReaderPreferences())
    val reflowReaderPrefs: StateFlow<ReflowReaderPreferences> = _reflowReaderPrefs.asStateFlow()

    private var reflowBookJob: Job? = null
    private var lastReflowBookKey: String? = null

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _compressTargetDoc = MutableStateFlow<WorkspaceDocument?>(null)
    val compressTargetDoc: StateFlow<WorkspaceDocument?> = _compressTargetDoc.asStateFlow()

    private val _compressionAnalysis = MutableStateFlow<PdfCompressionAnalysis?>(null)
    val compressionAnalysis: StateFlow<PdfCompressionAnalysis?> = _compressionAnalysis.asStateFlow()

    private val _isAnalyzingForCompression = MutableStateFlow(false)
    val isAnalyzingForCompression: StateFlow<Boolean> = _isAnalyzingForCompression.asStateFlow()

    private val _isCompressingPdf = MutableStateFlow(false)
    val isCompressingPdf: StateFlow<Boolean> = _isCompressingPdf.asStateFlow()

    private val _compressionProgress = MutableStateFlow(0f)
    val compressionProgress: StateFlow<Float> = _compressionProgress.asStateFlow()

    private val _compressionProgressStep = MutableStateFlow("")
    val compressionProgressStep: StateFlow<String> = _compressionProgressStep.asStateFlow()

    private val _compressionResult = MutableStateFlow<PdfCompressionResult?>(null)
    val compressionResult: StateFlow<PdfCompressionResult?> = _compressionResult.asStateFlow()

    private var compressionJob: Job? = null

    private val _securityTargetDoc = MutableStateFlow<WorkspaceDocument?>(null)
    val securityTargetDoc: StateFlow<WorkspaceDocument?> = _securityTargetDoc.asStateFlow()

    private val _securityStatus = MutableStateFlow<PdfSecurityStatus?>(null)
    val securityStatus: StateFlow<PdfSecurityStatus?> = _securityStatus.asStateFlow()

    private val _isInspectingSecurity = MutableStateFlow(false)
    val isInspectingSecurity: StateFlow<Boolean> = _isInspectingSecurity.asStateFlow()

    private val _isUpdatingSecurity = MutableStateFlow(false)
    val isUpdatingSecurity: StateFlow<Boolean> = _isUpdatingSecurity.asStateFlow()

    private val _securityErrorMessage = MutableStateFlow<String?>(null)
    val securityErrorMessage: StateFlow<String?> = _securityErrorMessage.asStateFlow()

    private val _securityActionResult = MutableStateFlow<PdfSecurityActionResult?>(null)
    val securityActionResult: StateFlow<PdfSecurityActionResult?> = _securityActionResult.asStateFlow()

    private val _unlockPromptDoc = MutableStateFlow<WorkspaceDocument?>(null)
    val unlockPromptDoc: StateFlow<WorkspaceDocument?> = _unlockPromptDoc.asStateFlow()

    private val _isUnlockingPdf = MutableStateFlow(false)
    val isUnlockingPdf: StateFlow<Boolean> = _isUnlockingPdf.asStateFlow()

    private val _unlockErrorMessage = MutableStateFlow<String?>(null)
    val unlockErrorMessage: StateFlow<String?> = _unlockErrorMessage.asStateFlow()

    private var pendingUnlockOnSuccess: ((WorkspaceDocument) -> Unit)? = null
    private var securityJob: Job? = null

    // --- Favorites, Startup Page & Repeatable Actions State ---
    private val _favoriteDocIds = MutableStateFlow<Set<String>>(emptySet())
    val favoriteDocIds: StateFlow<Set<String>> = _favoriteDocIds.asStateFlow()

    private val _favoriteConfigs = MutableStateFlow<Map<String, FavoriteDocumentConfig>>(emptyMap())
    val favoriteConfigs: StateFlow<Map<String, FavoriteDocumentConfig>> = _favoriteConfigs.asStateFlow()

    private val _libraryFilterFavoritesOnly = MutableStateFlow(false)
    val libraryFilterFavoritesOnly: StateFlow<Boolean> = _libraryFilterFavoritesOnly.asStateFlow()

    private val _startupPreferences = MutableStateFlow(AppStartupPreferences())
    val startupPreferences: StateFlow<AppStartupPreferences> = _startupPreferences.asStateFlow()

    private val _lastOpenedDocId = MutableStateFlow<String?>(null)
    val lastOpenedDocId: StateFlow<String?> = _lastOpenedDocId.asStateFlow()

    private val _lastOpenedPageIndex = MutableStateFlow(0)
    val lastOpenedPageIndex: StateFlow<Int> = _lastOpenedPageIndex.asStateFlow()

    private val _requestedStudioTab = MutableStateFlow(StudioTab.EDITOR)
    val requestedStudioTab: StateFlow<StudioTab> = _requestedStudioTab.asStateFlow()

    private val _isStartupResolved = MutableStateFlow(false)
    val isStartupResolved: StateFlow<Boolean> = _isStartupResolved.asStateFlow()

    private val _savedActions = MutableStateFlow<List<SavedRepeatableAction>>(emptyList())
    val savedActions: StateFlow<List<SavedRepeatableAction>> = _savedActions.asStateFlow()

    // --- N-Up & Repeat Photo Studio State ---
    private val _nupConfig = MutableStateFlow(NUpConfig())
    val nupConfig: StateFlow<NUpConfig> = _nupConfig.asStateFlow()

    private val _nupPhotoPath = MutableStateFlow<String?>(null)
    val nupPhotoPath: StateFlow<String?> = _nupPhotoPath.asStateFlow()

    private val _nupPreviewBitmap = MutableStateFlow<Bitmap?>(null)
    val nupPreviewBitmap: StateFlow<Bitmap?> = _nupPreviewBitmap.asStateFlow()

    private val _isUpdatingNUpPreview = MutableStateFlow(false)
    val isUpdatingNUpPreview: StateFlow<Boolean> = _isUpdatingNUpPreview.asStateFlow()

    private val _isGeneratingNUp = MutableStateFlow(false)
    val isGeneratingNUp: StateFlow<Boolean> = _isGeneratingNUp.asStateFlow()

    private val _nupGenerationProgress = MutableStateFlow(0f)
    val nupGenerationProgress: StateFlow<Float> = _nupGenerationProgress.asStateFlow()

    private val _latestNUpResult = MutableStateFlow<NUpGenerationResult?>(null)
    val latestNUpResult: StateFlow<NUpGenerationResult?> = _latestNUpResult.asStateFlow()

    private var nupPreviewJob: Job? = null
    private var cachedNUpPhotoKey: String? = null
    private var cachedNUpPhotoBmp: Bitmap? = null
    private var cachedNUpPdfKey: String? = null
    private var cachedNUpPdfThumbs: List<Bitmap> = emptyList()

    // --- Digital Signatures State ---
    private val _savedSignatures = MutableStateFlow<List<SavedSignature>>(emptyList())
    val savedSignatures: StateFlow<List<SavedSignature>> = _savedSignatures.asStateFlow()

    private val _isSavingSignature = MutableStateFlow(false)
    val isSavingSignature: StateFlow<Boolean> = _isSavingSignature.asStateFlow()

    private val _isApplyingSignatures = MutableStateFlow(false)
    val isApplyingSignatures: StateFlow<Boolean> = _isApplyingSignatures.asStateFlow()

    private val seededKey = booleanPreferencesKey("has_seeded_sample_pdf")
    private val favoriteDocIdsKey = stringSetPreferencesKey("favorite_doc_ids")
    private val favoriteConfigsJsonKey = stringPreferencesKey("favorite_doc_configs_json")
    private val startupDestinationKey = stringPreferencesKey("startup_destination")
    private val startupTargetDocIdKey = stringPreferencesKey("startup_target_doc_id")
    private val startupPdfPageKey = intPreferencesKey("startup_pdf_page_number")
    private val lastOpenedDocIdKey = stringPreferencesKey("last_opened_doc_id")
    private val lastOpenedPageKey = intPreferencesKey("last_opened_page_index")
    private val savedActionsJsonKey = stringPreferencesKey("saved_repeatable_actions_json")

    init {
        viewModelScope.launch {
            initializeWorkspace()
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private suspend fun initializeWorkspace() {
        _isBusy.value = true
        try {
            val prefs = appContext.studioDataStore.data.first()
            val savedFavIds = prefs[favoriteDocIdsKey].orEmpty()
            val decodedConfigs = StudioActionsCodec.decodeFavoriteConfigs(prefs[favoriteConfigsJsonKey]).toMutableMap()
            savedFavIds.forEach { id ->
                decodedConfigs.putIfAbsent(id, FavoriteDocumentConfig(docId = id))
            }
            val mergedIds = savedFavIds + decodedConfigs.keys
            _favoriteDocIds.value = mergedIds
            _favoriteConfigs.value = decodedConfigs
            val parsedStartup = StudioActionsCodec.parseStartupPreferences(
                destinationKey = prefs[startupDestinationKey],
                targetDocId = prefs[startupTargetDocIdKey],
                startPageNumber = prefs[startupPdfPageKey]
            )
            _startupPreferences.value = parsedStartup
            _lastOpenedDocId.value = prefs[lastOpenedDocIdKey]
            _lastOpenedPageIndex.value = (prefs[lastOpenedPageKey] ?: 0).coerceAtLeast(0)
            _savedActions.value = StudioActionsCodec.decodeActions(prefs[savedActionsJsonKey])

            if (parsedStartup.destination == AppStartupDestination.FAVORITES) {
                _libraryFilterFavoritesOnly.value = true
            }

            val existingFiles = pdfEngine.workspaceDir.listFiles { f ->
                f.isFile && f.extension.equals("pdf", ignoreCase = true)
            }?.sortedByDescending { it.lastModified() }.orEmpty()

            if (existingFiles.isEmpty() && prefs[seededKey] != true) {
                runCatching {
                    pdfEngine.createSampleWorkshopPdf()
                    appContext.studioDataStore.edit { it[seededKey] = true }
                }
            }
            refreshWorkspaceListSync()
            _savedSignatures.value = signatureRepository.loadSavedSignatures()
        } finally {
            _isBusy.value = false
            _isStartupResolved.value = true
        }
    }

    private suspend fun refreshWorkspaceListSync(): List<WorkspaceDocument> {
        val files = pdfEngine.workspaceDir.listFiles { f ->
            f.isFile && f.extension.equals("pdf", ignoreCase = true)
        }?.sortedByDescending { it.lastModified() }.orEmpty()

        val summaries = files.mapNotNull { file ->
            val isSample = file.name == "Folio_Workshop_Sample.pdf" || file.name == "Canada_Book_Fund_XFA_Sample.pdf"
            val display = when (file.name) {
                "Folio_Workshop_Sample.pdf" -> "Folio Workshop Sample.pdf"
                "Canada_Book_Fund_XFA_Sample.pdf" -> "Canada Book Fund XFA Sample.pdf"
                else -> file.name.substringAfter('_', file.name)
            }
            val id = when (file.name) {
                "Folio_Workshop_Sample.pdf" -> "sample_folio"
                "Canada_Book_Fund_XFA_Sample.pdf" -> "sample_cbf_xfa"
                else -> file.name.substringBefore('_')
            }
            runCatching {
                pdfEngine.inspectDocumentSummary(id, display, file, isSample)
            }.getOrNull()
        }
        _documents.value = summaries
        return summaries
    }

    fun refreshWorkspaceList() {
        viewModelScope.launch {
            refreshWorkspaceListSync()
        }
    }

    fun loadSampleWorkshopPdf(onOpened: (WorkspaceDocument) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val doc = pdfEngine.createSampleWorkshopPdf()
                refreshWorkspaceList()
                openDocument(doc)
                onOpened(doc)
            }.onFailure {
                _statusMessage.value = "Failed to generate sample PDF: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun importPdfFromUri(uri: Uri, onOpened: (WorkspaceDocument) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val name = queryDisplayName(uri) ?: "Imported_${System.currentTimeMillis()}.pdf"
                val doc = pdfEngine.importFromUri(uri, name)
                refreshWorkspaceList()
                if (doc.isPasswordProtected && !doc.isUnlockedInSession) {
                    requestUnlockAndOpen(doc, onUnlocked = onOpened)
                } else {
                    openDocument(doc)
                    onOpened(doc)
                }
            }.onFailure {
                _statusMessage.value = "Could not import PDF: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun importPdfFromUrl(rawUrl: String, onOpened: (WorkspaceDocument) -> Unit = {}) {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true) &&
            !trimmed.startsWith("http://", ignoreCase = true)
        ) {
            _statusMessage.value = "Enter a valid http:// or https:// PDF URL."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val downloadedDoc = withContext(Dispatchers.IO) {
                    var currentUrl = trimmed
                    var connection: HttpURLConnection? = null
                    var redirects = 0
                    while (redirects < 5) {
                        val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                            instanceFollowRedirects = true
                            connectTimeout = 20_000
                            readTimeout = 30_000
                            requestMethod = "GET"
                            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; BananaPDF)")
                            setRequestProperty("Accept", "application/pdf,*/*")
                        }
                        val code = conn.responseCode
                        if (code in 300..399) {
                            val loc = conn.getHeaderField("Location")
                            conn.disconnect()
                            if (loc.isNullOrBlank()) error("Redirect without Location header.")
                            currentUrl = URL(URL(currentUrl), loc).toString()
                            redirects++
                        } else {
                            connection = conn
                            break
                        }
                    }
                    val activeConn = connection ?: error("Too many redirects while downloading PDF.")
                    try {
                        if (activeConn.responseCode !in 200..299) {
                            error("Server returned HTTP ${activeConn.responseCode}.")
                        }
                        val bytes = activeConn.inputStream.use { it.readBytes() }
                        val headerSlice = bytes.copyOfRange(0, bytes.size.coerceAtMost(1024))
                            .toString(Charsets.ISO_8859_1)
                        if (!headerSlice.contains("%PDF-")) {
                            error("URL did not return a valid PDF document.")
                        }

                        val rawName = URL(currentUrl).path.substringAfterLast('/')
                            .substringBefore('?')
                            .takeIf { it.isNotBlank() }
                            ?: "Downloaded_${System.currentTimeMillis()}.pdf"
                        val cleanDisplay = if (rawName.endsWith(".pdf", ignoreCase = true)) rawName else "$rawName.pdf"
                        val safeName = cleanDisplay.replace(Regex("[^A-Za-z0-9._\\-]"), "_")
                        val id = UUID.randomUUID().toString().take(8)
                        val destFile = File(pdfEngine.workspaceDir, "${id}_$safeName")
                        FileOutputStream(destFile).use { it.write(bytes) }
                        pdfEngine.inspectDocumentSummary(id, cleanDisplay, destFile, isSample = false)
                    } finally {
                        activeConn.disconnect()
                    }
                }
                refreshWorkspaceList()
                if (downloadedDoc.isPasswordProtected && !downloadedDoc.isUnlockedInSession) {
                    _statusMessage.value = "Downloaded password-protected \"${downloadedDoc.displayName}\"."
                    requestUnlockAndOpen(downloadedDoc, onUnlocked = onOpened)
                } else {
                    openDocument(downloadedDoc)
                    _statusMessage.value = "Downloaded \"${downloadedDoc.displayName}\" (${downloadedDoc.xfaPresence.label})."
                    onOpened(downloadedDoc)
                }
            }.onFailure { err ->
                _statusMessage.value = "Download failed: ${err.message ?: "Unable to fetch PDF"}"
            }
            _isBusy.value = false
        }
    }

    fun createSampleDynamicXfaPdf(onOpened: (WorkspaceDocument) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val file = File(pdfEngine.workspaceDir, "Canada_Book_Fund_XFA_Sample.pdf")
                xfaEngine.createSampleCanadaBookFundXfaPdf(file)
                val doc = pdfEngine.inspectDocumentSummary(
                    id = "sample_cbf_xfa",
                    displayName = "Canada Book Fund XFA Sample.pdf",
                    file = file,
                    isSample = true
                )
                refreshWorkspaceList()
                openDocument(doc)
                _statusMessage.value = "Created Dynamic XFA sample (multi-packet COSArray)."
                onOpened(doc)
            }.onFailure { err ->
                _statusMessage.value = "Failed to generate Dynamic XFA sample: ${err.message}"
            }
            _isBusy.value = false
        }
    }

    fun createBlankPdf(title: String, onOpened: (WorkspaceDocument) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val cleanTitle = if (title.endsWith(".pdf", ignoreCase = true)) title else "$title.pdf"
                val doc = pdfEngine.createBlankPdf(cleanTitle)
                refreshWorkspaceList()
                openDocument(doc)
                onOpened(doc)
            }.onFailure {
                _statusMessage.value = "Could not create PDF: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun deleteWorkspaceDocument(doc: WorkspaceDocument) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                File(doc.filePath).delete()
            }
            if (_activeDocument.value?.id == doc.id) {
                _activeDocument.value = null
            }
            if (_favoriteDocIds.value.contains(doc.id)) {
                val updatedFavs = _favoriteDocIds.value - doc.id
                _favoriteDocIds.value = updatedFavs
                appContext.studioDataStore.edit { it[favoriteDocIdsKey] = updatedFavs }
            }
            if (_startupPreferences.value.targetDocumentId == doc.id) {
                updateStartupPreferences(_startupPreferences.value.copy(targetDocumentId = null))
            }
            refreshWorkspaceList()
            _statusMessage.value = "Removed ${doc.displayName}"
        }
    }

    fun openDocument(doc: WorkspaceDocument, initialPageIndex: Int = 0) {
        _activeDocument.value = doc
        val clampedInitPage = initialPageIndex.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
        _currentPageIndex.value = clampedInitPage
        _lastOpenedDocId.value = doc.id
        _lastOpenedPageIndex.value = clampedInitPage
        viewModelScope.launch {
            appContext.studioDataStore.edit {
                it[lastOpenedDocIdKey] = doc.id
                it[lastOpenedPageKey] = clampedInitPage
            }
        }
        _ocrResults.value = emptyMap()
        _ocrSearchQuery.value = ""
        _ocrSearchMatches.value = emptyList()
        _activeSearchMatchIndex.value = 0
        _isRunningRegionOcr.value = false
        _latestRegionOcrResult.value = null
        _regionOcrHistory.value = emptyList()
        _reflowOutputs.value = emptyList()
        reflowPreviewJob?.cancel()
        _reflowLivePreview.value = null
        _isUpdatingReflowPreview.value = false
        _hasReflowSettingsChangedSinceRun.value = false
        cachedPreviewSourceKey = null
        cachedPreviewSourceBitmap = null
        reflowBookJob?.cancel()
        _reflowBook.value = null
        _isExtractingReflowBook.value = false
        _reflowBookProgress.value = null
        lastReflowBookKey = null
        _showOcrOverlayOnCanvas.value = false
        _detectedFormFields.value = emptyList()
        _focusedFormFieldId.value = null
        _showDetectedFieldsOnCanvas.value = true
        undoStack.clear()
        redoStack.clear()
        _canUndo.value = false
        _canRedo.value = false
        _hasUnsavedAnnotations.value = false
        reloadActiveDocumentDetails(preservePageIndex = clampedInitPage > 0)
    }

    private fun reloadActiveDocumentDetails(preservePageIndex: Boolean = true) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        if (!file.exists()) return

        viewModelScope.launch {
            _xfaState.value = ResourceUiState.Loading
            _resourcesState.value = ResourceUiState.Loading

            val updatedSummary = runCatching {
                pdfEngine.inspectDocumentSummary(doc.id, doc.displayName, file, doc.isSample)
            }.getOrDefault(doc)
            _activeDocument.value = updatedSummary

            val infos = runCatching { pdfEngine.getPageInfos(file) }.getOrDefault(emptyList())
            _pageInfos.value = infos

            val targetPage = if (preservePageIndex) {
                _currentPageIndex.value.coerceIn(0, (infos.size - 1).coerceAtLeast(0))
            } else 0
            _currentPageIndex.value = targetPage

            val loadedAnns = runCatching { pdfEngine.loadAnnotations(file) }.getOrDefault(emptyList())
            _annotations.value = loadedAnns
            _hasUnsavedAnnotations.value = false

            _highlightMetadata.value = runCatching { pdfEngine.loadHighlightMetadata(file) }.getOrDefault(emptyList())
            _bookmarks.value = runCatching { bookmarkRepository.loadBookmarks(file) }.getOrDefault(emptyList())

            renderCurrentPage(file, targetPage)
            loadThumbnails(file, infos.size)

            launch {
                _xfaState.value = runCatching {
                    ResourceUiState.Ready(xfaEngine.inspectXfa(file))
                }.getOrElse { ResourceUiState.Error(it.message ?: "XFA inspection failed") }
            }

            launch {
                _resourcesState.value = runCatching {
                    ResourceUiState.Ready(resourceEngine.extractAllResources(file, doc.id))
                }.getOrElse { ResourceUiState.Error(it.message ?: "Resource extraction failed") }
            }

            launch {
                val acroExisting = mutableListOf<DetectedFormField>()
                for (pIdx in 0 until infos.size) {
                    acroExisting += formFieldDetector.extractAcroFormFieldsForPage(file, pIdx)
                }
                if (acroExisting.isNotEmpty() && _detectedFormFields.value.isEmpty()) {
                    _detectedFormFields.value = acroExisting
                }
            }
        }
    }

    fun selectPage(index: Int) {
        val doc = _activeDocument.value ?: return
        val maxIdx = (_pageInfos.value.size - 1).coerceAtLeast(0)
        val clamped = index.coerceIn(0, maxIdx)
        _currentPageIndex.value = clamped
        recordLastOpenedPage(clamped)
        viewModelScope.launch {
            renderCurrentPage(File(doc.filePath), clamped)
        }
    }

    fun recordLastOpenedPage(pageIndex: Int) {
        val safe = pageIndex.coerceAtLeast(0)
        _lastOpenedPageIndex.value = safe
        viewModelScope.launch {
            appContext.studioDataStore.edit { it[lastOpenedPageKey] = safe }
        }
    }

    fun rescanActiveDocumentResources() {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        if (!file.exists()) return
        viewModelScope.launch {
            _resourcesState.value = ResourceUiState.Loading
            _resourcesState.value = runCatching {
                val summary = resourceEngine.extractAllResources(file, doc.id)
                _statusMessage.value = "Scanned ${summary.images.size} image(s), ${summary.fonts.size} font(s), ${summary.attachments.size} attachment(s)."
                ResourceUiState.Ready(summary)
            }.getOrElse { ResourceUiState.Error(it.message ?: "Resource extraction failed") }
        }
    }

    private suspend fun renderCurrentPage(file: File, pageIndex: Int) {
        runCatching {
            val bmp = pdfEngine.renderPageBitmap(file, pageIndex, targetWidthPx = 1440)
            _renderedPageBitmap.value = bmp
        }.onFailure {
            _statusMessage.value = "Render error: ${it.message}"
        }
    }

    private fun loadThumbnails(file: File, pageCount: Int) {
        viewModelScope.launch {
            val map = linkedMapOf<Int, Bitmap>()
            val limit = pageCount.coerceAtMost(24)
            for (i in 0 until limit) {
                runCatching {
                    map[i] = pdfEngine.renderPageBitmap(file, i, targetWidthPx = 220)
                }
            }
            _pageThumbnails.value = map
        }
    }

    // --- Annotation Tools ---

    fun toggleAnnotationTool(tool: AnnotationToolType) {
        if (tool != AnnotationToolType.PAN && _selectedTool.value == tool) {
            selectAnnotationTool(AnnotationToolType.PAN)
        } else {
            selectAnnotationTool(tool)
        }
    }

    fun selectAnnotationTool(tool: AnnotationToolType) {
        _selectedTool.value = tool
        _selectedColorArgb.value = when (tool) {
            AnnotationToolType.HIGHLIGHT, AnnotationToolType.FREEHAND_HIGHLIGHT -> AnnotationPalette.HIGHLIGHT_YELLOW
            AnnotationToolType.STRIKETHROUGH -> AnnotationPalette.INK_CRIMSON
            AnnotationToolType.NOTE -> AnnotationPalette.STICKY_CANARY
            AnnotationToolType.INK, AnnotationToolType.RECTANGLE,
            AnnotationToolType.UNDERLINE, AnnotationToolType.FREETEXT -> AnnotationPalette.INK_PRUSSIAN
            AnnotationToolType.PAN -> _selectedColorArgb.value
        }
    }

    fun setSelectedColor(argb: Int) {
        _selectedColorArgb.value = argb
    }

    fun setStrokeWidth(widthPt: Float) {
        _strokeWidthPt.value = widthPt
    }

    fun setHighlightWidth(widthPt: Float) {
        _highlightWidthPt.value = widthPt
    }

    fun addAnnotation(item: PdfAnnotationItem) {
        pushUndoState()
        _annotations.value = _annotations.value + item
        _hasUnsavedAnnotations.value = true
    }

    fun updateAnnotationText(id: String, newText: String, newColorArgb: Int? = null) {
        pushUndoState()
        _annotations.value = _annotations.value.map {
            if (it.id == id) {
                it.copy(
                    textContent = newText,
                    colorArgb = newColorArgb ?: it.colorArgb,
                    fromExistingPdf = false
                )
            } else it
        }
        _hasUnsavedAnnotations.value = true
    }

    fun moveStickyNote(id: String, newLeftNorm: Float, newTopNorm: Float) {
        val target = _annotations.value.firstOrNull { it.id == id } ?: return
        val w = target.boundsNorm.width.coerceAtLeast(0.08f)
        val h = target.boundsNorm.height.coerceAtLeast(0.05f)
        val clampedLeft = newLeftNorm.coerceIn(0.01f, (1f - w).coerceAtLeast(0.02f))
        val clampedTop = newTopNorm.coerceIn(0.01f, (1f - h).coerceAtLeast(0.02f))
        pushUndoState()
        _annotations.value = _annotations.value.map { item ->
            if (item.id == id) {
                item.copy(
                    boundsNorm = com.example.model.NormalizedRect(
                        left = clampedLeft,
                        top = clampedTop,
                        right = (clampedLeft + w).coerceAtMost(0.99f),
                        bottom = (clampedTop + h).coerceAtMost(0.99f)
                    ),
                    fromExistingPdf = false
                )
            } else item
        }
        _hasUnsavedAnnotations.value = true
    }

    fun deleteAnnotation(id: String) {
        pushUndoState()
        _annotations.value = _annotations.value.filterNot { it.id == id }
        _hasUnsavedAnnotations.value = true
    }

    fun undoAnnotation() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_annotations.value)
        _annotations.value = prev
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    fun redoAnnotation() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_annotations.value)
        _annotations.value = next
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun pushUndoState() {
        undoStack.addLast(_annotations.value)
        if (undoStack.size > 30) undoStack.removeFirst()
        redoStack.clear()
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = false
    }

    fun saveAnnotationsIntoPdf() {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        viewModelScope.launch {
            _isBusy.value = true
            pdfEngine.saveAnnotationsToPdf(file, _annotations.value)
                .onSuccess {
                    _hasUnsavedAnnotations.value = false
                    _statusMessage.value = "Annotations saved directly into PDF."
                    reloadActiveDocumentDetails(preservePageIndex = true)
                    refreshWorkspaceList()
                }
                .onFailure {
                    _statusMessage.value = "Failed to save annotations: ${it.message}"
                }
            _isBusy.value = false
        }
    }

    // --- Page Manipulation ---

    fun rotateCurrentPage(deltaDegrees: Int = 90) {
        val doc = _activeDocument.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            pdfEngine.rotatePage(File(doc.filePath), _currentPageIndex.value, deltaDegrees)
                .onSuccess {
                    _statusMessage.value = "Rotated page ${_currentPageIndex.value + 1}."
                    reloadActiveDocumentDetails(preservePageIndex = true)
                }
                .onFailure { _statusMessage.value = "Rotate failed: ${it.message}" }
            _isBusy.value = false
        }
    }

    fun addBlankPageAfterCurrent() {
        val doc = _activeDocument.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            pdfEngine.addBlankPage(File(doc.filePath), _currentPageIndex.value)
                .onSuccess {
                    _currentPageIndex.value = _currentPageIndex.value + 1
                    _statusMessage.value = "Inserted blank page."
                    reloadActiveDocumentDetails(preservePageIndex = true)
                    refreshWorkspaceList()
                }
                .onFailure { _statusMessage.value = "Add page failed: ${it.message}" }
            _isBusy.value = false
        }
    }

    fun deleteCurrentPage() {
        val doc = _activeDocument.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            pdfEngine.deletePage(File(doc.filePath), _currentPageIndex.value)
                .onSuccess {
                    _statusMessage.value = "Deleted page."
                    reloadActiveDocumentDetails(preservePageIndex = true)
                    refreshWorkspaceList()
                }
                .onFailure { _statusMessage.value = it.message ?: "Delete page failed" }
            _isBusy.value = false
        }
    }

    fun applyPageOrganization(
        entries: List<PdfPageOrganizeEntry>,
        focusPageIndex: Int? = null,
        onComplete: () -> Unit = {}
    ) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        viewModelScope.launch {
            _isBusy.value = true
            pdfEngine.applyPageOrganization(file, entries)
                .onSuccess { newCount ->
                    _ocrResults.value = emptyMap()
                    _detectedFormFields.value = emptyList()
                    val target = (focusPageIndex ?: _currentPageIndex.value)
                        .coerceIn(0, (newCount - 1).coerceAtLeast(0))
                    _currentPageIndex.value = target
                    _statusMessage.value = "Saved page changes ($newCount page${if (newCount == 1) "" else "s"})."
                    reloadActiveDocumentDetails(preservePageIndex = true)
                    refreshWorkspaceList()
                    onComplete()
                }
                .onFailure { err ->
                    _statusMessage.value = "Page update failed: ${err.message ?: "Unknown error"}"
                }
            _isBusy.value = false
        }
    }

    suspend fun renderThumbnailForActiveDoc(pageIndex: Int): Bitmap? {
        val doc = _activeDocument.value ?: return null
        val file = File(doc.filePath)
        if (!file.exists()) return null
        return runCatching {
            pdfEngine.renderPageBitmap(file, pageIndex, targetWidthPx = 280)
        }.getOrNull()
    }

    fun mergeExternalPdf(uri: Uri) {
        val doc = _activeDocument.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            pdfEngine.mergePdfUri(File(doc.filePath), uri)
                .onSuccess {
                    _statusMessage.value = "Merged PDF pages successfully."
                    reloadActiveDocumentDetails(preservePageIndex = true)
                    refreshWorkspaceList()
                }
                .onFailure { _statusMessage.value = "Merge failed: ${it.message}" }
            _isBusy.value = false
        }
    }

    fun extractPagesToWorkspace(
        sourceFile: File,
        pageIndices: List<Int>,
        outputFileName: String,
        onCreated: (WorkspaceDocument) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            pdfEngine.extractPagesToWorkspace(sourceFile, pageIndices, outputFileName)
                .onSuccess { newDoc ->
                    refreshWorkspaceList()
                    _statusMessage.value = "Saved \"${newDoc.displayName}\" (${newDoc.pageCount} page${if (newDoc.pageCount == 1) "" else "s"}) to library."
                    onCreated(newDoc)
                }
                .onFailure { err ->
                    _statusMessage.value = "Extract pages failed: ${err.message}"
                }
            _isBusy.value = false
        }
    }

    fun extractPagesToUri(
        sourceFile: File,
        pageIndices: List<Int>,
        destUri: Uri,
        documentTitle: String = "Extracted Pages"
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            pdfEngine.extractPagesToUri(sourceFile, pageIndices, destUri, documentTitle)
                .onSuccess { count ->
                    _statusMessage.value = "Saved $count extracted page${if (count == 1) "" else "s"} as new PDF."
                }
                .onFailure { err ->
                    _statusMessage.value = "Failed to save extracted PDF: ${err.message}"
                }
            _isBusy.value = false
        }
    }

    // --- Bookmarks ---

    fun addBookmark(pageIndex: Int, customName: String) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        viewModelScope.launch {
            _bookmarks.value = bookmarkRepository.addBookmark(file, pageIndex, customName)
            _statusMessage.value = "Saved bookmark \"$customName\" on page ${pageIndex + 1}."
        }
    }

    fun renameBookmark(bookmarkId: String, newName: String) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        viewModelScope.launch {
            _bookmarks.value = bookmarkRepository.renameBookmark(file, bookmarkId, newName)
            _statusMessage.value = "Renamed bookmark to \"$newName\"."
        }
    }

    fun deleteBookmark(bookmark: PdfBookmarkItem) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        viewModelScope.launch {
            _bookmarks.value = bookmarkRepository.deleteBookmark(file, bookmark.id)
            _statusMessage.value = "Removed bookmark \"${bookmark.customName}\"."
        }
    }

    // --- XFA Editing ---

    fun saveXfaFields(updatedFields: List<XfaFormField>) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        viewModelScope.launch {
            _isBusy.value = true
            xfaEngine.applyFieldEdits(file, updatedFields)
                .onSuccess {
                    _statusMessage.value = "XFA <datasets> updated and saved to PDF."
                    _xfaState.value = ResourceUiState.Ready(xfaEngine.inspectXfa(file))
                    refreshWorkspaceList()
                }
                .onFailure {
                    _statusMessage.value = "XFA update failed: ${it.message}"
                }
            _isBusy.value = false
        }
    }

    fun saveRawXfaXml(rawXml: String) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        viewModelScope.launch {
            _isBusy.value = true
            xfaEngine.applyRawXdpXml(file, rawXml)
                .onSuccess {
                    _statusMessage.value = "Raw XDP XML validated and written to PDF."
                    _xfaState.value = ResourceUiState.Ready(xfaEngine.inspectXfa(file))
                    refreshWorkspaceList()
                }
                .onFailure {
                    _statusMessage.value = "XML validation failed: ${it.message}"
                }
            _isBusy.value = false
        }
    }

    fun flattenXfaToWorkspace(
        filledFields: List<XfaFormField>,
        inspectionOverride: XfaInspectionResult? = null,
        onCreated: (WorkspaceDocument) -> Unit = {}
    ) {
        val doc = _activeDocument.value ?: return
        val inspection = inspectionOverride ?: (_xfaState.value as? ResourceUiState.Ready)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val baseName = doc.displayName.removeSuffix(".pdf")
            val displayName = "${baseName}_Flattened.pdf"
            val safeName = displayName.replace(Regex("[^A-Za-z0-9._\\-]"), "_")
            val id = UUID.randomUUID().toString().take(8)
            val destFile = File(pdfEngine.workspaceDir, "${id}_$safeName")

            xfaEngine.flattenXfaToStandardPdf(inspection, filledFields, destFile)
                .onSuccess { outFile ->
                    val newDoc = pdfEngine.inspectDocumentSummary(id, displayName, outFile, isSample = false)
                    refreshWorkspaceList()
                    _statusMessage.value = "Saved flattened standard PDF \"$displayName\" (${newDoc.pageCount} pg) to library."
                    onCreated(newDoc)
                }
                .onFailure { err ->
                    _statusMessage.value = "Flatten XFA failed: ${err.message}"
                }
            _isBusy.value = false
        }
    }

    // --- k2pdfopt Reflow & Live Preview ---

    fun updateReflowSettings(transform: (ReflowSettings) -> ReflowSettings) {
        val next = transform(_reflowSettings.value)
        _reflowSettings.value = next
        if (_reflowOutputs.value.isNotEmpty()) {
            _hasReflowSettingsChangedSinceRun.value = true
        }
        if (_reflowLivePreviewEnabled.value) {
            scheduleReflowLivePreview(debounceMs = 65L)
        }
    }

    fun toggleReflowLivePreview(enabled: Boolean) {
        _reflowLivePreviewEnabled.value = enabled
        if (enabled) {
            scheduleReflowLivePreview(debounceMs = 0L)
        } else {
            reflowPreviewJob?.cancel()
            _isUpdatingReflowPreview.value = false
        }
    }

    fun requestReflowLivePreview(immediate: Boolean = false) {
        if (!_reflowLivePreviewEnabled.value) return
        scheduleReflowLivePreview(debounceMs = if (immediate) 0L else 50L)
    }

    private fun scheduleReflowLivePreview(debounceMs: Long) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        if (!file.exists()) return
        val pageCount = _pageInfos.value.size.coerceAtLeast(doc.pageCount).coerceAtLeast(1)
        val pageIdx = _currentPageIndex.value.coerceIn(0, pageCount - 1)
        val settings = _reflowSettings.value

        reflowPreviewJob?.cancel()
        reflowPreviewJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            _isUpdatingReflowPreview.value = true
            runCatching {
                val sourceKey = "${doc.id}:${file.lastModified()}:$pageIdx"
                val srcBmp = if (cachedPreviewSourceKey == sourceKey && cachedPreviewSourceBitmap != null) {
                    cachedPreviewSourceBitmap!!
                } else {
                    pdfEngine.renderPageBitmap(file, pageIdx, targetWidthPx = 860).also { fresh ->
                        cachedPreviewSourceKey = sourceKey
                        cachedPreviewSourceBitmap = fresh
                    }
                }
                val preview = reflowEngine.generateLivePreview(
                    srcBitmap = srcBmp,
                    srcPageIndex = pageIdx,
                    settings = settings,
                    previewWidthPx = 540,
                    previewHeightPx = 760
                )
                _reflowLivePreview.value = preview
            }
            _isUpdatingReflowPreview.value = false
        }
    }

    fun runK2PdfReflow() {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        val settings = _reflowSettings.value
        val pageCount = _pageInfos.value.size.coerceAtLeast(1)

        viewModelScope.launch {
            _reflowProgress.value = 0.05f
            runCatching {
                val targetIndices = if (settings.allPages) {
                    (0 until pageCount).toList()
                } else {
                    listOf(_currentPageIndex.value.coerceIn(0, pageCount - 1))
                }

                val highResPages = targetIndices.mapIndexed { idx, pIdx ->
                    _reflowProgress.value = (idx.toFloat() / targetIndices.size.toFloat()) * 0.35f
                    pIdx to pdfEngine.renderPageBitmap(file, pIdx, targetWidthPx = 1600)
                }

                val outputs = reflowEngine.reflowPages(
                    docId = doc.id,
                    sourcePages = highResPages,
                    settings = settings,
                    onProgress = { p -> _reflowProgress.value = 0.35f + p * 0.65f }
                )
                highResPages.forEach { it.second.recycle() }
                _reflowOutputs.value = outputs
                _hasReflowSettingsChangedSinceRun.value = false
                _statusMessage.value = "Reflowed into ${outputs.size} mobile page(s)."
            }.onFailure {
                _statusMessage.value = "Reflow failed: ${it.message}"
            }
            _reflowProgress.value = null
        }
    }

    fun exportReflowedPdfToUri(destUri: Uri) {
        val outputs = _reflowOutputs.value
        if (outputs.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val tempPdf = File(appContext.cacheDir, "reflow_export_${System.currentTimeMillis()}.pdf")
            reflowEngine.exportReflowedPdf(outputs, tempPdf)
                .onSuccess {
                    withContext(Dispatchers.IO) {
                        appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                            tempPdf.inputStream().use { inp -> inp.copyTo(out) }
                        }
                    }
                    tempPdf.delete()
                    _statusMessage.value = "Exported reflowed PDF."
                }
                .onFailure {
                    _statusMessage.value = "Reflow export failed: ${it.message}"
                }
            _isBusy.value = false
        }
    }

    fun updateReflowReaderPrefs(transform: (ReflowReaderPreferences) -> ReflowReaderPreferences) {
        val prev = _reflowReaderPrefs.value
        val next = transform(prev)
        _reflowReaderPrefs.value = next
        if (prev.stripRunningHeaders != next.stripRunningHeaders) {
            extractReflowBookForActiveDoc(forceRefresh = true)
        }
    }

    fun extractReflowBookForActiveDoc(forceRefresh: Boolean = false) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        if (!file.exists()) return
        val pageCount = _pageInfos.value.size.coerceAtLeast(doc.pageCount).coerceAtLeast(1)
        val allPages = _reflowSettings.value.allPages
        val currentPage = _currentPageIndex.value.coerceIn(0, pageCount - 1)
        val stripHeaders = _reflowReaderPrefs.value.stripRunningHeaders
        val requestKey = "${doc.id}:${file.lastModified()}:$allPages:$currentPage:$stripHeaders"

        if (!forceRefresh && lastReflowBookKey == requestKey && _reflowBook.value != null) {
            return
        }

        reflowBookJob?.cancel()
        reflowBookJob = viewModelScope.launch {
            _isExtractingReflowBook.value = true
            _reflowBookProgress.value = 0.08f
            val indices = if (allPages) (0 until pageCount).toList() else listOf(currentPage)
            reflowBookEngine.extractReflowBook(
                pdfFile = file,
                fallbackTitle = doc.displayName.removeSuffix(".pdf"),
                pageIndices = indices,
                stripRunningHeaders = stripHeaders,
                allowOcrFallback = true,
                onProgress = { p -> _reflowBookProgress.value = p }
            ).onSuccess { book ->
                lastReflowBookKey = requestKey
                _reflowBook.value = book
            }.onFailure { err ->
                _statusMessage.value = "Reader text extraction failed: ${err.message}"
            }
            _isExtractingReflowBook.value = false
            _reflowBookProgress.value = null
        }
    }

    fun buildReflowPlainText(book: ReflowDocumentBook): String {
        return reflowBookEngine.buildPlainText(
            book = book,
            includePageHeaders = _reflowReaderPrefs.value.includePageHeadersInExport
        )
    }

    fun exportReflowedTxtToUri(destUri: Uri) {
        val book = _reflowBook.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val plain = buildReflowPlainText(book)
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        out.write(plain.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Unable to open destination file.")
                }
            }.onSuccess {
                _statusMessage.value = "Exported reflowed text (.txt)."
            }.onFailure { err ->
                _statusMessage.value = "TXT export failed: ${err.message}"
            }
            _isBusy.value = false
        }
    }

    fun exportReflowedEpubToUri(destUri: Uri) {
        val book = _reflowBook.value ?: return
        val prefs = _reflowReaderPrefs.value
        val theme = _reflowSettings.value.readerTheme
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        reflowBookEngine.writeEpubToStream(book, prefs, theme, out)
                    } ?: error("Unable to open destination EPUB file.")
                }
            }.onSuccess {
                _statusMessage.value = "Exported e-book (.epub) with ${book.chapters.size} chapter${if (book.chapters.size == 1) "" else "s"}."
            }.onFailure { err ->
                _statusMessage.value = "EPUB export failed: ${err.message}"
            }
            _isBusy.value = false
        }
    }

    fun prepareReflowEpubForSharing(onReady: (filePath: String) -> Unit) {
        val doc = _activeDocument.value ?: return
        val book = _reflowBook.value ?: return
        val prefs = _reflowReaderPrefs.value
        val theme = _reflowSettings.value.readerTheme
        viewModelScope.launch {
            _isBusy.value = true
            val safeBase = doc.displayName.removeSuffix(".pdf").replace(Regex("[^A-Za-z0-9._\\-]"), "_")
            val outFile = File(appContext.cacheDir, "reflow_exports/${safeBase}.epub")
            reflowBookEngine.writeEpubFile(book, prefs, theme, outFile)
                .onSuccess { written ->
                    onReady(written.absolutePath)
                }
                .onFailure { err ->
                    _statusMessage.value = "Unable to prepare EPUB for sharing: ${err.message}"
                }
            _isBusy.value = false
        }
    }

    // --- On-Device OCR ---

    fun toggleOcrOverlay(enabled: Boolean) {
        _showOcrOverlayOnCanvas.value = enabled
        if (enabled && !_ocrResults.value.containsKey(_currentPageIndex.value)) {
            runOcrOnCurrentPage()
        }
    }

    fun runOcrOnCurrentPage() {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        val pageIdx = _currentPageIndex.value

        viewModelScope.launch {
            _isRunningOcr.value = true
            runCatching {
                val hiRes = pdfEngine.renderPageBitmap(file, pageIdx, targetWidthPx = 1650)
                val result = ocrEngine.recognizePage(pageIdx, hiRes)
                hiRes.recycle()
                _ocrResults.value = _ocrResults.value + (pageIdx to result)
                recomputeOcrSearchMatches()
                _statusMessage.value = "OCR recognized ${result.blocks.size} text block(s) in ${result.durationMs}ms."
            }.onFailure {
                _statusMessage.value = "OCR error: ${it.message}"
            }
            _isRunningOcr.value = false
        }
    }

    fun runOcrAllPages() {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        val count = _pageInfos.value.size
        viewModelScope.launch {
            _isRunningOcr.value = true
            runCatching {
                val updated = _ocrResults.value.toMutableMap()
                for (pIdx in 0 until count) {
                    val hiRes = pdfEngine.renderPageBitmap(file, pIdx, targetWidthPx = 1550)
                    updated[pIdx] = ocrEngine.recognizePage(pIdx, hiRes)
                    hiRes.recycle()
                }
                _ocrResults.value = updated
                recomputeOcrSearchMatches()
                _statusMessage.value = "Completed OCR across $count page(s)."
            }.onFailure {
                _statusMessage.value = "Batch OCR failed: ${it.message}"
            }
            _isRunningOcr.value = false
        }
    }

    fun updateOcrSearchQuery(query: String) {
        _ocrSearchQuery.value = query
        _activeSearchMatchIndex.value = 0
        recomputeOcrSearchMatches()
    }

    fun runOcrSearchAcrossDocument(onJumpToPage: (Int) -> Unit = {}) {
        val doc = _activeDocument.value ?: return
        val query = _ocrSearchQuery.value.trim()
        if (query.isEmpty()) return
        val file = File(doc.filePath)
        val count = _pageInfos.value.size

        viewModelScope.launch {
            _isRunningOcr.value = true
            runCatching {
                val updated = _ocrResults.value.toMutableMap()
                for (pIdx in 0 until count) {
                    if (!updated.containsKey(pIdx)) {
                        val hiRes = pdfEngine.renderPageBitmap(file, pIdx, targetWidthPx = 1550)
                        updated[pIdx] = ocrEngine.recognizePage(pIdx, hiRes)
                        hiRes.recycle()
                    }
                }
                _ocrResults.value = updated
                val matches = OcrEngine.searchInOcrResults(query, updated)
                _ocrSearchMatches.value = matches
                if (matches.isNotEmpty()) {
                    _activeSearchMatchIndex.value = 0
                    selectPage(matches.first().pageIndex)
                    onJumpToPage(matches.first().pageIndex)
                    _statusMessage.value = "Found ${matches.size} match(es) for \"$query\"."
                } else {
                    _statusMessage.value = "No OCR matches found for \"$query\"."
                }
            }.onFailure {
                _statusMessage.value = "OCR search failed: ${it.message}"
            }
            _isRunningOcr.value = false
        }
    }

    fun selectOcrSearchMatch(index: Int) {
        val matches = _ocrSearchMatches.value
        if (matches.isEmpty()) return
        val wrapped = ((index % matches.size) + matches.size) % matches.size
        _activeSearchMatchIndex.value = wrapped
        selectPage(matches[wrapped].pageIndex)
    }

    private fun recomputeOcrSearchMatches() {
        val query = _ocrSearchQuery.value
        val matches = OcrEngine.searchInOcrResults(query, _ocrResults.value)
        _ocrSearchMatches.value = matches
        if (matches.isEmpty()) {
            _activeSearchMatchIndex.value = 0
        } else {
            _activeSearchMatchIndex.value = _activeSearchMatchIndex.value.coerceIn(0, matches.lastIndex)
        }
    }

    fun embedOcrLayerIntoPdf() {
        val doc = _activeDocument.value ?: return
        val results = _ocrResults.value
        if (results.isEmpty()) {
            _statusMessage.value = "Run OCR first before embedding searchable text."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            ocrEngine.embedSearchableTextLayer(File(doc.filePath), results)
                .onSuccess { linesCount ->
                    _statusMessage.value = "Embedded $linesCount invisible searchable text line(s) into PDF."
                    reloadActiveDocumentDetails(preservePageIndex = true)
                }
                .onFailure {
                    _statusMessage.value = "Embedding OCR text failed: ${it.message}"
                }
            _isBusy.value = false
        }
    }

    // --- Region-Selective On-Device OCR ---

    fun runRegionOcr(pageIndex: Int, regionNorm: NormalizedRect) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        if (!file.exists() || _isRunningRegionOcr.value) return
        val maxIdx = (_pageInfos.value.size - 1).coerceAtLeast(0)
        val clampedPage = pageIndex.coerceIn(0, maxIdx)

        viewModelScope.launch {
            _isRunningRegionOcr.value = true
            var hiRes: Bitmap? = null
            try {
                hiRes = pdfEngine.renderPageBitmap(file, clampedPage, targetWidthPx = 1900)
                val result = ocrEngine.recognizeRegion(clampedPage, hiRes, regionNorm)
                _latestRegionOcrResult.value = result
                _regionOcrHistory.value = (listOf(result) + _regionOcrHistory.value).take(20)
                _statusMessage.value = if (result.extractedText.isNotBlank()) {
                    val unit = if (result.wordCount == 1) "word" else "words"
                    "Extracted ${result.wordCount} $unit from selected area in ${result.durationMs}ms."
                } else {
                    "No text detected in selected area."
                }
            } catch (e: Exception) {
                _statusMessage.value = "Region OCR failed: ${e.message ?: "Unknown error"}"
            } finally {
                hiRes?.recycle()
                _isRunningRegionOcr.value = false
            }
        }
    }

    fun selectRegionOcrHistoryItem(item: OcrRegionExtractionResult) {
        _latestRegionOcrResult.value = item
        if (item.pageIndex != _currentPageIndex.value) {
            selectPage(item.pageIndex)
        }
    }

    fun clearRegionOcrHistory() {
        _regionOcrHistory.value = emptyList()
        _latestRegionOcrResult.value = null
    }

    // --- OCR-Powered Form Field Detection ---

    fun toggleDetectedFieldsOverlay(enabled: Boolean) {
        _showDetectedFieldsOnCanvas.value = enabled
    }

    fun setFocusedFormField(fieldId: String?) {
        _focusedFormFieldId.value = fieldId
    }

    fun detectFormFieldsOnCurrentPage(onDone: (Int) -> Unit = {}) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        val pageIdx = _currentPageIndex.value
        if (_isDetectingForms.value) return

        viewModelScope.launch {
            _isDetectingForms.value = true
            var hiRes: Bitmap? = null
            try {
                hiRes = pdfEngine.renderPageBitmap(file, pageIdx, targetWidthPx = 1650)
                val ocrResult = _ocrResults.value[pageIdx] ?: ocrEngine.recognizePage(pageIdx, hiRes).also { res ->
                    _ocrResults.value = _ocrResults.value + (pageIdx to res)
                    recomputeOcrSearchMatches()
                }
                val pageFields = formFieldDetector.detectFieldsOnPage(
                    pdfFile = file,
                    pageIndex = pageIdx,
                    pageBitmap = hiRes,
                    ocrResult = ocrResult
                )
                val merged = _detectedFormFields.value.filterNot { it.pageIndex == pageIdx } + pageFields
                _detectedFormFields.value = merged.sortedWith(
                    compareBy<DetectedFormField> { it.pageIndex }
                        .thenBy { it.boundsNorm.top }
                        .thenBy { it.boundsNorm.left }
                )
                _showDetectedFieldsOnCanvas.value = true
                _statusMessage.value = if (pageFields.isNotEmpty()) {
                    "Detected ${pageFields.size} form field${if (pageFields.size == 1) "" else "s"} on page ${pageIdx + 1} via OCR."
                } else {
                    "No fillable form fields detected on page ${pageIdx + 1}."
                }
                onDone(pageFields.size)
            } catch (e: Exception) {
                _statusMessage.value = "Form detection failed: ${e.message ?: "Unknown error"}"
            } finally {
                hiRes?.recycle()
                _isDetectingForms.value = false
            }
        }
    }

    fun detectFormFieldsAllPages(onDone: (Int) -> Unit = {}) {
        val doc = _activeDocument.value ?: return
        val file = File(doc.filePath)
        val count = _pageInfos.value.size
        if (_isDetectingForms.value || count <= 0) return

        viewModelScope.launch {
            _isDetectingForms.value = true
            try {
                val updatedOcr = _ocrResults.value.toMutableMap()
                val allDetected = mutableListOf<DetectedFormField>()
                for (pIdx in 0 until count) {
                    var hiRes: Bitmap? = null
                    try {
                        hiRes = pdfEngine.renderPageBitmap(file, pIdx, targetWidthPx = 1550)
                        val ocrRes = updatedOcr[pIdx] ?: ocrEngine.recognizePage(pIdx, hiRes).also {
                            updatedOcr[pIdx] = it
                        }
                        allDetected += formFieldDetector.detectFieldsOnPage(
                            pdfFile = file,
                            pageIndex = pIdx,
                            pageBitmap = hiRes,
                            ocrResult = ocrRes
                        )
                    } finally {
                        hiRes?.recycle()
                    }
                }
                _ocrResults.value = updatedOcr
                recomputeOcrSearchMatches()
                _detectedFormFields.value = allDetected.sortedWith(
                    compareBy<DetectedFormField> { it.pageIndex }
                        .thenBy { it.boundsNorm.top }
                        .thenBy { it.boundsNorm.left }
                )
                _showDetectedFieldsOnCanvas.value = true
                _statusMessage.value = "Detected ${allDetected.size} form field${if (allDetected.size == 1) "" else "s"} across $count page(s)."
                onDone(allDetected.size)
            } catch (e: Exception) {
                _statusMessage.value = "Document form detection failed: ${e.message ?: "Unknown error"}"
            } finally {
                _isDetectingForms.value = false
            }
        }
    }

    fun updateDetectedFormField(
        fieldId: String,
        value: String,
        label: String? = null,
        isChecked: Boolean? = null
    ) {
        _detectedFormFields.value = _detectedFormFields.value.map { field ->
            if (field.id == fieldId) {
                field.copy(
                    label = label ?: field.label,
                    value = value,
                    isChecked = isChecked ?: field.isChecked
                )
            } else {
                field
            }
        }
    }

    fun deleteDetectedFormField(fieldId: String) {
        if (_focusedFormFieldId.value == fieldId) {
            _focusedFormFieldId.value = null
        }
        _detectedFormFields.value = _detectedFormFields.value.filterNot { it.id == fieldId }
    }

    fun saveDetectedFormFieldsToPdf() {
        val doc = _activeDocument.value ?: return
        val fields = _detectedFormFields.value
        if (fields.isEmpty()) {
            _statusMessage.value = "Detect form fields first before saving to PDF."
            return
        }
        val file = File(doc.filePath)
        viewModelScope.launch {
            _isBusy.value = true
            formFieldDetector.embedDetectedFormFieldsIntoPdf(file, fields, stampVisualValues = true)
                .onSuccess { count ->
                    _statusMessage.value = "Embedded $count interactive AcroForm field${if (count == 1) "" else "s"} into PDF."
                    reloadActiveDocumentDetails(preservePageIndex = true)
                    refreshWorkspaceList()
                }
                .onFailure { err ->
                    _statusMessage.value = "Saving form fields failed: ${err.message}"
                }
            _isBusy.value = false
        }
    }

    // --- SAF File Exports ---

    fun exportActivePdfToUri(destUri: Uri) {
        val doc = _activeDocument.value ?: return
        val srcFile = File(doc.filePath)
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                if (_hasUnsavedAnnotations.value) {
                    pdfEngine.saveAnnotationsToPdf(srcFile, _annotations.value).getOrThrow()
                    _hasUnsavedAnnotations.value = false
                }
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        srcFile.inputStream().use { inp -> inp.copyTo(out) }
                    } ?: error("Cannot write to destination URI.")
                }
                _statusMessage.value = "Exported PDF successfully."
                reloadActiveDocumentDetails(preservePageIndex = true)
            }.onFailure {
                _statusMessage.value = "Export failed: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun exportCachedFileToUri(sourcePath: String, destUri: Uri, label: String) {
        viewModelScope.launch {
            runCatching {
                val src = File(sourcePath)
                if (!src.exists()) error("Resource file no longer cached.")
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        src.inputStream().use { inp -> inp.copyTo(out) }
                    } ?: error("Unable to open output stream.")
                }
                _statusMessage.value = "Saved $label"
            }.onFailure {
                _statusMessage.value = "Save failed: ${it.message}"
            }
        }
    }

    fun exportTextToUri(text: String, destUri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output stream.")
                }
                _statusMessage.value = "Exported OCR text file."
            }.onFailure {
                _statusMessage.value = "Export failed: ${it.message}"
            }
        }
    }

    // --- PDF Compression Utility ---

    fun openCompressionUtility(doc: WorkspaceDocument) {
        if (doc.isPasswordProtected && !doc.isUnlockedInSession) {
            requestUnlockAndOpen(doc, openInStudio = false) { unlockedDoc ->
                openCompressionUtility(unlockedDoc)
            }
            return
        }
        compressionJob?.cancel()
        _compressTargetDoc.value = doc
        _compressionAnalysis.value = null
        _compressionResult.value = null
        _compressionProgress.value = 0f
        _compressionProgressStep.value = ""
        _isCompressingPdf.value = false
        _isAnalyzingForCompression.value = true

        compressionJob = viewModelScope.launch {
            runCatching {
                compressionEngine.analyzePdf(File(doc.filePath))
            }.onSuccess { analysis ->
                _compressionAnalysis.value = analysis
            }.onFailure { err ->
                _statusMessage.value = "Could not inspect PDF: ${err.message}"
            }
            _isAnalyzingForCompression.value = false
        }
    }

    fun dismissCompressionUtility() {
        if (_isCompressingPdf.value) return
        compressionJob?.cancel()
        _compressTargetDoc.value = null
        _compressionAnalysis.value = null
        _compressionResult.value = null
        _compressionProgress.value = 0f
        _compressionProgressStep.value = ""
        _isAnalyzingForCompression.value = false
    }

    fun runPdfCompression(options: PdfCompressionOptions) {
        val targetDoc = _compressTargetDoc.value ?: return
        val sourceFile = File(targetDoc.filePath)
        if (!sourceFile.exists()) {
            _statusMessage.value = "Source PDF file is no longer available."
            return
        }

        compressionJob?.cancel()
        _isCompressingPdf.value = true
        _compressionProgress.value = 0.04f
        _compressionProgressStep.value = "Preparing PDF optimizer..."

        compressionJob = viewModelScope.launch {
            runCatching {
                // Ensure pending annotations on the active doc are persisted before compressing
                if (_activeDocument.value?.id == targetDoc.id && _hasUnsavedAnnotations.value) {
                    pdfEngine.saveAnnotationsToPdf(sourceFile, _annotations.value).getOrThrow()
                    _hasUnsavedAnnotations.value = false
                }

                val outDir = File(appContext.cacheDir, "compressed_pdfs").apply { mkdirs() }
                val cleanBase = targetDoc.displayName
                    .removeSuffix(".pdf")
                    .removeSuffix(".PDF")
                    .replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
                    .trim()
                    .ifBlank { "document" }
                val suggestedName = "${cleanBase}_compressed.pdf"
                val outFile = File(outDir, "${targetDoc.id}_${System.currentTimeMillis()}_compressed.pdf")

                compressionEngine.compressPdf(
                    sourceFile = sourceFile,
                    outputFile = outFile,
                    options = options,
                    suggestedFileName = suggestedName,
                    onProgress = { pct, step ->
                        _compressionProgress.value = pct
                        _compressionProgressStep.value = step
                    }
                ).getOrThrow()
            }.onSuccess { res ->
                _compressionResult.value = res
                _statusMessage.value = if (res.wasAlreadyOptimal) {
                    "PDF is already compact (${PdfCompressionEngine.formatByteSize(res.compressedSizeBytes)})."
                } else {
                    "Reduced to ${PdfCompressionEngine.formatByteSize(res.compressedSizeBytes)} (-${"%.1f".format(res.reductionPercent)}%)."
                }
            }.onFailure { err ->
                _statusMessage.value = "Compression failed: ${err.message ?: "Unknown error"}"
            }
            _isCompressingPdf.value = false
        }
    }

    fun saveCompressedCopyToLibrary(onSaved: (WorkspaceDocument) -> Unit = {}) {
        val result = _compressionResult.value ?: return
        val compressedFile = File(result.outputFilePath)
        if (!compressedFile.exists()) {
            _statusMessage.value = "Compressed file expired. Please run compression again."
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val id = UUID.randomUUID().toString().take(8)
                val safeName = result.suggestedFileName
                    .replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
                    .let { if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf" }
                val destFile = File(pdfEngine.workspaceDir, "${id}_$safeName")
                withContext(Dispatchers.IO) {
                    compressedFile.copyTo(destFile, overwrite = true)
                }
                pdfEngine.inspectDocumentSummary(id, safeName, destFile, isSample = false)
            }.onSuccess { newDoc ->
                refreshWorkspaceList()
                dismissCompressionUtility()
                _statusMessage.value = "Saved ${newDoc.displayName} (${PdfCompressionEngine.formatByteSize(newDoc.fileSizeBytes)}) to library."
                onSaved(newDoc)
            }.onFailure { err ->
                _statusMessage.value = "Could not save copy: ${err.message}"
            }
            _isBusy.value = false
        }
    }

    fun replaceTargetWithCompressed(onReplaced: (WorkspaceDocument) -> Unit = {}) {
        val targetDoc = _compressTargetDoc.value ?: return
        val result = _compressionResult.value ?: return
        val compressedFile = File(result.outputFilePath)
        val destFile = File(targetDoc.filePath)
        if (!compressedFile.exists()) {
            _statusMessage.value = "Compressed file expired. Please run compression again."
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                withContext(Dispatchers.IO) {
                    val tmpFile = File(destFile.parentFile, "${destFile.name}.compress_replace.tmp")
                    compressedFile.copyTo(tmpFile, overwrite = true)
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }
                }
                pdfEngine.inspectDocumentSummary(
                    id = targetDoc.id,
                    displayName = targetDoc.displayName,
                    file = destFile,
                    isSample = targetDoc.isSample
                )
            }.onSuccess { updatedDoc ->
                if (_activeDocument.value?.id == updatedDoc.id) {
                    _activeDocument.value = updatedDoc
                    reloadActiveDocumentDetails(preservePageIndex = true)
                }
                refreshWorkspaceList()
                dismissCompressionUtility()
                _statusMessage.value = "Replaced ${updatedDoc.displayName} with compressed version (${PdfCompressionEngine.formatByteSize(updatedDoc.fileSizeBytes)})."
                onReplaced(updatedDoc)
            }.onFailure { err ->
                _statusMessage.value = "Could not replace PDF: ${err.message}"
            }
            _isBusy.value = false
        }
    }

    fun exportCompressedPdfToUri(compressedPath: String, destUri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val src = File(compressedPath)
                if (!src.exists()) error("Compressed PDF file not found.")
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        src.inputStream().use { inp -> inp.copyTo(out) }
                    } ?: error("Unable to open destination URI.")
                }
                _statusMessage.value = "Saved compressed PDF to device."
            }.onFailure { err ->
                _statusMessage.value = "Save failed: ${err.message}"
            }
            _isBusy.value = false
        }
    }

    // --- PDF Security & Open Password Protection ---

    fun requestUnlockAndOpen(
        doc: WorkspaceDocument,
        openInStudio: Boolean = true,
        initialPageIndex: Int = 0,
        onUnlocked: (WorkspaceDocument) -> Unit
    ) {
        if (doc.isPasswordProtected && !doc.isUnlockedInSession) {
            _unlockPromptDoc.value = doc
            _unlockErrorMessage.value = null
            _isUnlockingPdf.value = false
            pendingUnlockOnSuccess = { unlocked ->
                if (openInStudio) openDocument(unlocked, initialPageIndex = initialPageIndex)
                onUnlocked(unlocked)
            }
        } else {
            if (openInStudio) openDocument(doc, initialPageIndex = initialPageIndex)
            onUnlocked(doc)
        }
    }

    fun dismissUnlockDialog() {
        if (_isUnlockingPdf.value) return
        _unlockPromptDoc.value = null
        _unlockErrorMessage.value = null
        pendingUnlockOnSuccess = null
    }

    fun submitUnlockPassword(password: String) {
        val doc = _unlockPromptDoc.value ?: return
        val file = File(doc.filePath)
        viewModelScope.launch {
            _isUnlockingPdf.value = true
            _unlockErrorMessage.value = null
            securityEngine.verifyAndUnlock(file, password)
                .onSuccess {
                    val refreshed = runCatching {
                        pdfEngine.inspectDocumentSummary(doc.id, doc.displayName, file, doc.isSample)
                    }.getOrElse { doc.copy(isUnlockedInSession = true) }
                    val callback = pendingUnlockOnSuccess
                    pendingUnlockOnSuccess = null
                    _unlockPromptDoc.value = null
                    _isUnlockingPdf.value = false
                    refreshWorkspaceList()
                    callback?.invoke(refreshed)
                }
                .onFailure { err ->
                    _unlockErrorMessage.value = err.message ?: "Incorrect password."
                    _isUnlockingPdf.value = false
                }
        }
    }

    fun openSecurityUtility(doc: WorkspaceDocument) {
        securityJob?.cancel()
        _securityTargetDoc.value = doc
        _securityStatus.value = null
        _securityErrorMessage.value = null
        _securityActionResult.value = null
        _isUpdatingSecurity.value = false
        _isInspectingSecurity.value = true

        securityJob = viewModelScope.launch {
            runCatching {
                securityEngine.inspectSecurity(File(doc.filePath))
            }.onSuccess { status ->
                _securityStatus.value = status
            }.onFailure { err ->
                _securityErrorMessage.value = "Unable to inspect PDF security: ${err.message}"
            }
            _isInspectingSecurity.value = false
        }
    }

    fun dismissSecurityUtility() {
        if (_isUpdatingSecurity.value) return
        securityJob?.cancel()
        _securityTargetDoc.value = null
        _securityStatus.value = null
        _securityErrorMessage.value = null
        _securityActionResult.value = null
        _isInspectingSecurity.value = false
    }

    fun clearSecurityError() {
        _securityErrorMessage.value = null
    }

    fun applyOpenPassword(
        options: PdfProtectOptions,
        currentPassword: String?,
        saveAsCopy: Boolean
    ) {
        val targetDoc = _securityTargetDoc.value ?: return
        val sourceFile = File(targetDoc.filePath)
        if (!sourceFile.exists()) {
            _securityErrorMessage.value = "Source PDF file is no longer available."
            return
        }

        securityJob?.cancel()
        _isUpdatingSecurity.value = true
        _securityErrorMessage.value = null

        securityJob = viewModelScope.launch {
            runCatching {
                if (!saveAsCopy && _activeDocument.value?.id == targetDoc.id && _hasUnsavedAnnotations.value) {
                    pdfEngine.saveAnnotationsToPdf(sourceFile, _annotations.value).getOrThrow()
                    _hasUnsavedAnnotations.value = false
                }

                val destFile = if (saveAsCopy) {
                    val newId = UUID.randomUUID().toString().take(8)
                    val base = targetDoc.displayName
                        .removeSuffix(".pdf")
                        .removeSuffix(".PDF")
                        .replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
                        .trim()
                        .ifBlank { "document" }
                    File(pdfEngine.workspaceDir, "${newId}_${base}_protected.pdf")
                } else {
                    sourceFile
                }

                val actionRes = securityEngine.setOpenPassword(
                    sourceFile = sourceFile,
                    outputFile = destFile,
                    options = options,
                    currentPassword = currentPassword,
                    keepUnlockedInSession = !saveAsCopy
                ).getOrThrow()

                val updatedSummary = if (!saveAsCopy) {
                    pdfEngine.inspectDocumentSummary(
                        id = targetDoc.id,
                        displayName = targetDoc.displayName,
                        file = destFile,
                        isSample = targetDoc.isSample
                    )
                } else {
                    null
                }
                val newStatus = securityEngine.inspectSecurity(sourceFile)
                Triple(actionRes, updatedSummary, newStatus)
            }.onSuccess { (actionRes, updatedSummary, newStatus) ->
                _securityActionResult.value = actionRes
                _securityStatus.value = newStatus
                if (updatedSummary != null) {
                    _securityTargetDoc.value = updatedSummary
                    if (_activeDocument.value?.id == updatedSummary.id) {
                        _activeDocument.value = updatedSummary
                        reloadActiveDocumentDetails(preservePageIndex = true)
                    }
                }
                refreshWorkspaceList()
                _statusMessage.value = if (saveAsCopy) {
                    "Saved password-protected copy to library (${options.strength.label})."
                } else {
                    "Open password set on \"${targetDoc.displayName}\" (${options.strength.label})."
                }
            }.onFailure { err ->
                _securityErrorMessage.value = err.message ?: "Failed to apply open password."
            }
            _isUpdatingSecurity.value = false
        }
    }

    fun removeOpenPassword(
        currentPassword: String?,
        saveAsCopy: Boolean
    ) {
        val targetDoc = _securityTargetDoc.value ?: return
        val sourceFile = File(targetDoc.filePath)
        if (!sourceFile.exists()) {
            _securityErrorMessage.value = "Source PDF file is no longer available."
            return
        }

        securityJob?.cancel()
        _isUpdatingSecurity.value = true
        _securityErrorMessage.value = null

        securityJob = viewModelScope.launch {
            runCatching {
                val destFile = if (saveAsCopy) {
                    val newId = UUID.randomUUID().toString().take(8)
                    val base = targetDoc.displayName
                        .removeSuffix(".pdf")
                        .removeSuffix(".PDF")
                        .removeSuffix("_protected")
                        .replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
                        .trim()
                        .ifBlank { "document" }
                    File(pdfEngine.workspaceDir, "${newId}_${base}_unlocked.pdf")
                } else {
                    sourceFile
                }

                val actionRes = securityEngine.removeOpenPassword(
                    sourceFile = sourceFile,
                    outputFile = destFile,
                    currentPassword = currentPassword
                ).getOrThrow()

                val updatedSummary = if (!saveAsCopy) {
                    pdfEngine.inspectDocumentSummary(
                        id = targetDoc.id,
                        displayName = targetDoc.displayName,
                        file = destFile,
                        isSample = targetDoc.isSample
                    )
                } else {
                    null
                }
                val newStatus = securityEngine.inspectSecurity(sourceFile)
                Triple(actionRes, updatedSummary, newStatus)
            }.onSuccess { (actionRes, updatedSummary, newStatus) ->
                _securityActionResult.value = actionRes
                _securityStatus.value = newStatus
                if (updatedSummary != null) {
                    _securityTargetDoc.value = updatedSummary
                    if (_activeDocument.value?.id == updatedSummary.id) {
                        _activeDocument.value = updatedSummary
                        reloadActiveDocumentDetails(preservePageIndex = true)
                    }
                }
                refreshWorkspaceList()
                _statusMessage.value = if (saveAsCopy) {
                    "Saved unlocked copy to library."
                } else {
                    "Open password removed from \"${targetDoc.displayName}\"."
                }
            }.onFailure { err ->
                _securityErrorMessage.value = err.message ?: "Failed to remove open password."
            }
            _isUpdatingSecurity.value = false
        }
    }

    fun lockSecuritySessionForTarget(onLockedActiveDoc: () -> Unit = {}) {
        val targetDoc = _securityTargetDoc.value ?: return
        val file = File(targetDoc.filePath)
        PdfPasswordSession.clearPassword(file)
        val wasActive = _activeDocument.value?.id == targetDoc.id
        if (wasActive) {
            _activeDocument.value = null
        }
        dismissSecurityUtility()
        refreshWorkspaceList()
        _statusMessage.value = "\"${targetDoc.displayName}\" is now locked. Password required to reopen."
        if (wasActive) {
            onLockedActiveDoc()
        }
    }

    fun exportSecurityPdfToUri(sourcePath: String, destUri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val src = File(sourcePath)
                if (!src.exists()) error("PDF file not found.")
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        src.inputStream().use { inp -> inp.copyTo(out) }
                    } ?: error("Unable to open destination URI.")
                }
                _statusMessage.value = "Saved PDF to device."
            }.onFailure { err ->
                _statusMessage.value = "Save failed: ${err.message}"
            }
            _isBusy.value = false
        }
    }

    // --- Favorites & Startup Page Preferences ---

    fun toggleFavorite(doc: WorkspaceDocument, pinnedPageIndex: Int? = null) {
        val current = _favoriteDocIds.value
        val isRemoving = current.contains(doc.id)
        val nextIds = if (isRemoving) current - doc.id else current + doc.id
        val nextConfigs = _favoriteConfigs.value.toMutableMap()
        if (isRemoving) {
            nextConfigs.remove(doc.id)
        } else {
            val maxPage = doc.pageCount.coerceAtLeast(1)
            val initialPage = ((pinnedPageIndex ?: 0) + 1).coerceIn(1, maxPage)
            nextConfigs[doc.id] = FavoriteDocumentConfig(
                docId = doc.id,
                openPageNumber = initialPage,
                defaultAction = FavoriteOpenAction.OPEN_READER,
                printOnlyPinnedPage = false
            )
        }
        _favoriteDocIds.value = nextIds
        _favoriteConfigs.value = nextConfigs
        _statusMessage.value = if (!isRemoving) {
            val pinned = nextConfigs[doc.id]?.openPageNumber ?: 1
            "Pinned \"${doc.displayName}\" to Favorites (Page $pinned)."
        } else {
            "Removed \"${doc.displayName}\" from Favorites."
        }
        viewModelScope.launch {
            persistFavoriteState(nextIds, nextConfigs)
        }
    }

    fun updateFavoriteConfig(config: FavoriteDocumentConfig) {
        val nextIds = _favoriteDocIds.value + config.docId
        val nextConfigs = _favoriteConfigs.value + (config.docId to config)
        _favoriteDocIds.value = nextIds
        _favoriteConfigs.value = nextConfigs
        val summary = when (config.defaultAction) {
            FavoriteOpenAction.PRINT_NOW -> if (config.printOnlyPinnedPage && config.openPageNumber >= 1) {
                "Favorite set to print Page ${config.openPageNumber}."
            } else {
                "Favorite set to print full PDF."
            }
            FavoriteOpenAction.OPEN_STUDIO -> if (config.openPageNumber >= 1) {
                "Favorite set to edit on Page ${config.openPageNumber}."
            } else {
                "Favorite set to edit on last opened page."
            }
            FavoriteOpenAction.OPEN_READER -> if (config.openPageNumber >= 1) {
                "Favorite set to open on Page ${config.openPageNumber}."
            } else {
                "Favorite set to resume last opened page."
            }
        }
        _statusMessage.value = summary
        viewModelScope.launch {
            persistFavoriteState(nextIds, nextConfigs)
        }
    }

    fun resolveFavoritePageIndex(
        doc: WorkspaceDocument,
        overrideConfig: FavoriteDocumentConfig? = null
    ): Int {
        val cfg = overrideConfig ?: _favoriteConfigs.value[doc.id] ?: return 0
        val maxIdx = (doc.pageCount - 1).coerceAtLeast(0)
        return if (cfg.openPageNumber <= 0) {
            if (_lastOpenedDocId.value == doc.id) {
                _lastOpenedPageIndex.value.coerceIn(0, maxIdx)
            } else {
                0
            }
        } else {
            (cfg.openPageNumber - 1).coerceIn(0, maxIdx)
        }
    }

    fun resolveFavoritePrintPageIndex(
        doc: WorkspaceDocument,
        overrideConfig: FavoriteDocumentConfig? = null
    ): Int? {
        val cfg = overrideConfig ?: _favoriteConfigs.value[doc.id] ?: return null
        if (!cfg.printOnlyPinnedPage || cfg.openPageNumber <= 0) return null
        val maxIdx = (doc.pageCount - 1).coerceAtLeast(0)
        return (cfg.openPageNumber - 1).coerceIn(0, maxIdx)
    }

    private suspend fun persistFavoriteState(
        ids: Set<String>,
        configs: Map<String, FavoriteDocumentConfig>
    ) {
        val encoded = StudioActionsCodec.encodeFavoriteConfigs(configs)
        appContext.studioDataStore.edit { store ->
            store[favoriteDocIdsKey] = ids
            store[favoriteConfigsJsonKey] = encoded
        }
    }

    fun setLibraryFavoritesFilter(favoritesOnly: Boolean) {
        _libraryFilterFavoritesOnly.value = favoritesOnly
    }

    fun setRequestedStudioTab(tab: StudioTab) {
        _requestedStudioTab.value = tab
    }

    fun updateStartupPreferences(prefs: AppStartupPreferences) {
        _startupPreferences.value = prefs
        viewModelScope.launch {
            appContext.studioDataStore.edit { store ->
                store[startupDestinationKey] = prefs.destination.key
                if (prefs.targetDocumentId.isNullOrBlank()) {
                    store.remove(startupTargetDocIdKey)
                } else {
                    store[startupTargetDocIdKey] = prefs.targetDocumentId
                }
                store[startupPdfPageKey] = prefs.startPdfPageNumber.coerceAtLeast(0)
            }
        }
        _statusMessage.value = "Startup page set to ${prefs.destination.label}."
    }

    fun resolveStartupDocument(): WorkspaceDocument? {
        val docs = _documents.value
        if (docs.isEmpty()) return null
        val prefs = _startupPreferences.value
        prefs.targetDocumentId?.let { explicitId ->
            docs.firstOrNull { it.id == explicitId }?.let { return it }
        }
        _lastOpenedDocId.value?.let { lastId ->
            docs.firstOrNull { it.id == lastId }?.let { return it }
        }
        val favs = _favoriteDocIds.value
        docs.firstOrNull { favs.contains(it.id) }?.let { return it }
        return docs.first()
    }

    fun resolveStartupPageIndex(doc: WorkspaceDocument): Int {
        val prefs = _startupPreferences.value
        val maxIdx = (doc.pageCount - 1).coerceAtLeast(0)
        return if (prefs.startPdfPageNumber <= 0) {
            if (_lastOpenedDocId.value == doc.id) {
                _lastOpenedPageIndex.value.coerceIn(0, maxIdx)
            } else {
                _favoriteConfigs.value[doc.id]?.let { resolveFavoritePageIndex(doc, it) } ?: 0
            }
        } else {
            (prefs.startPdfPageNumber - 1).coerceIn(0, maxIdx)
        }
    }

    // --- N-Up PDF & Repeat Photo Across Page with Live Preview ---

    fun updateNUpConfig(transform: (NUpConfig) -> NUpConfig) {
        _nupConfig.value = transform(_nupConfig.value)
        _latestNUpResult.value = null
        scheduleNUpLivePreview(debounceMs = 45L)
    }

    fun importPhotoForNUp(uri: Uri) {
        viewModelScope.launch {
            _isUpdatingNUpPreview.value = true
            runCatching {
                val photoDir = File(appContext.filesDir, "nup_photos")
                val localFile = nupEngine.importPhotoToLocalCache(uri, photoDir)
                _nupPhotoPath.value = localFile.absolutePath
                _nupConfig.value = _nupConfig.value.copy(mode = NUpMode.REPEAT_PHOTO)
                _latestNUpResult.value = null
                _statusMessage.value = "Photo loaded into Repeat Photo grid."
                scheduleNUpLivePreview(debounceMs = 0L)
            }.onFailure { err ->
                _statusMessage.value = "Could not load photo: ${err.message}"
                _isUpdatingNUpPreview.value = false
            }
        }
    }

    fun useExtractedImageForNUp(cachedImagePath: String) {
        val file = File(cachedImagePath)
        if (!file.exists()) {
            _statusMessage.value = "Image file is no longer cached."
            return
        }
        viewModelScope.launch {
            runCatching {
                val photoDir = File(appContext.filesDir, "nup_photos").apply { mkdirs() }
                val copied = File(photoDir, "extracted_${System.currentTimeMillis()}_${file.name}")
                withContext(Dispatchers.IO) { file.copyTo(copied, overwrite = true) }
                _nupPhotoPath.value = copied.absolutePath
                _nupConfig.value = _nupConfig.value.copy(mode = NUpMode.REPEAT_PHOTO)
                _latestNUpResult.value = null
                scheduleNUpLivePreview(debounceMs = 0L)
            }.onFailure {
                _statusMessage.value = "Could not load extracted image: ${it.message}"
            }
        }
    }

    fun refreshNUpPreview(immediate: Boolean = false) {
        scheduleNUpLivePreview(debounceMs = if (immediate) 0L else 45L)
    }

    private fun scheduleNUpLivePreview(debounceMs: Long) {
        val cfg = _nupConfig.value
        val activeDoc = _activeDocument.value
        val photoPath = _nupPhotoPath.value
        val currentPage = _currentPageIndex.value

        nupPreviewJob?.cancel()
        nupPreviewJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            _isUpdatingNUpPreview.value = true
            runCatching {
                val photoBmp = if (cfg.mode == NUpMode.REPEAT_PHOTO && !photoPath.isNullOrBlank()) {
                    if (cachedNUpPhotoKey == photoPath && cachedNUpPhotoBmp != null && !cachedNUpPhotoBmp!!.isRecycled) {
                        cachedNUpPhotoBmp
                    } else {
                        nupEngine.loadPreviewPhotoBitmap(photoPath, maxDimensionPx = 760)?.also { loaded ->
                            cachedNUpPhotoBmp?.takeIf { !it.isRecycled }?.recycle()
                            cachedNUpPhotoKey = photoPath
                            cachedNUpPhotoBmp = loaded
                        }
                    }
                } else {
                    null
                }

                val pdfThumbs = if (cfg.mode == NUpMode.PDF_PAGES_NUP && activeDoc != null) {
                    val file = File(activeDoc.filePath)
                    val neededSlots = if (cfg.repeatSinglePdfPage) {
                        (currentPage + 1).coerceAtMost(activeDoc.pageCount.coerceAtLeast(1))
                    } else {
                        cfg.cellsPerSheet.coerceAtMost(activeDoc.pageCount.coerceAtLeast(1)).coerceAtMost(16)
                    }
                    val cacheKey = "${activeDoc.id}:${file.lastModified()}:$neededSlots:${cfg.repeatSinglePdfPage}:$currentPage"
                    if (cachedNUpPdfKey == cacheKey && cachedNUpPdfThumbs.isNotEmpty()) {
                        cachedNUpPdfThumbs
                    } else {
                        val list = mutableListOf<Bitmap>()
                        if (file.exists()) {
                            val totalPages = activeDoc.pageCount.coerceAtLeast(1)
                            if (cfg.repeatSinglePdfPage) {
                                val target = currentPage.coerceIn(0, totalPages - 1)
                                val bmp = runCatching {
                                    pdfEngine.renderPageBitmap(file, target, targetWidthPx = 420)
                                }.getOrNull()
                                if (bmp != null) {
                                    for (i in 0..target) {
                                        list += bmp
                                    }
                                }
                            } else {
                                for (i in 0 until neededSlots) {
                                    runCatching {
                                        pdfEngine.renderPageBitmap(file, i, targetWidthPx = 360)
                                    }.getOrNull()?.let { list += it }
                                }
                            }
                        }
                        cachedNUpPdfKey = cacheKey
                        cachedNUpPdfThumbs = list
                        list
                    }
                } else {
                    emptyList()
                }

                val preview = nupEngine.renderLivePreviewBitmap(
                    config = cfg,
                    pdfPageThumbnails = pdfThumbs,
                    currentPdfPageIndex = currentPage,
                    photoBitmap = photoBmp,
                    previewMaxEdgePx = 860
                )
                _nupPreviewBitmap.value = preview
            }
            _isUpdatingNUpPreview.value = false
        }
    }

    fun clearLatestNUpResult() {
        _latestNUpResult.value = null
    }

    fun generateNUpOrPhotoPdf(onSuccess: (NUpGenerationResult) -> Unit = {}) {
        if (_isGeneratingNUp.value) return
        val cfg = _nupConfig.value
        viewModelScope.launch {
            _isGeneratingNUp.value = true
            _nupGenerationProgress.value = 0.08f
            runCatching {
                val id = UUID.randomUUID().toString().take(8)
                when (cfg.mode) {
                    NUpMode.PDF_PAGES_NUP -> {
                        val doc = _activeDocument.value
                            ?: error("Open or select a PDF document first for N-Up layout.")
                        val srcFile = File(doc.filePath)
                        if (!srcFile.exists()) error("Active PDF file is missing.")
                        val baseName = doc.displayName.removeSuffix(".pdf")
                        val suffix = if (cfg.repeatSinglePdfPage) {
                            "${cfg.columns}x${cfg.rows}_Repeat_P${_currentPageIndex.value + 1}"
                        } else {
                            "${cfg.columns}x${cfg.rows}_NUp"
                        }
                        val displayName = "${baseName}_${suffix}.pdf"
                        val safeName = displayName.replace(Regex("[^A-Za-z0-9._\\-]"), "_")
                        val destFile = File(pdfEngine.workspaceDir, "${id}_$safeName")

                        val sheetCount = nupEngine.generateNUpPdf(
                            sourcePdfFile = srcFile,
                            config = cfg,
                            selectedPageIndex = _currentPageIndex.value,
                            outputFile = destFile,
                            onProgress = { p -> _nupGenerationProgress.value = p.coerceIn(0.1f, 0.96f) }
                        ).getOrThrow()

                        val created = pdfEngine.inspectDocumentSummary(id, displayName, destFile, isSample = false)
                        refreshWorkspaceListSync()
                        NUpGenerationResult(
                            outputDocument = created,
                            outputSheetCount = sheetCount,
                            summaryMessage = "Created \"$displayName\" ($sheetCount ${cfg.pageSize.label} sheet${if (sheetCount == 1) "" else "s"})."
                        )
                    }
                    NUpMode.REPEAT_PHOTO -> {
                        val photoPath = _nupPhotoPath.value
                            ?: error("Pick a photo first to tile across the page.")
                        val photoFile = File(photoPath)
                        if (!photoFile.exists()) error("Selected photo is no longer available.")
                        val displayName = "PhotoGrid_${cfg.columns}x${cfg.rows}_${cfg.pageSize.label.replace(" ", "")}.pdf"
                        val safeName = displayName.replace(Regex("[^A-Za-z0-9._\\-]"), "_")
                        val destFile = File(pdfEngine.workspaceDir, "${id}_$safeName")

                        val sheetCount = nupEngine.generateRepeatedPhotoPdf(
                            photoFile = photoFile,
                            config = cfg,
                            outputFile = destFile
                        ).getOrThrow()

                        val created = pdfEngine.inspectDocumentSummary(id, displayName, destFile, isSample = false)
                        refreshWorkspaceListSync()
                        NUpGenerationResult(
                            outputDocument = created,
                            outputSheetCount = sheetCount,
                            summaryMessage = "Created \"$displayName\" (${cfg.effectiveRepeatCount} copies on ${cfg.pageSize.label})."
                        )
                    }
                }
            }.onSuccess { result ->
                _nupGenerationProgress.value = 1f
                _latestNUpResult.value = result
                _statusMessage.value = result.summaryMessage
                onSuccess(result)
            }.onFailure { err ->
                _statusMessage.value = "Generation failed: ${err.message ?: "Unknown error"}"
            }
            _isGeneratingNUp.value = false
        }
    }

    // --- Saved Repeatable Actions (Run Again in the Future) ---

    fun saveCurrentNUpAsRepeatableAction(rawName: String) {
        val cfg = _nupConfig.value
        val type = if (cfg.mode == NUpMode.REPEAT_PHOTO) {
            SavedQuickActionType.REPEAT_PHOTO
        } else {
            SavedQuickActionType.NUP_PDF
        }
        val defaultName = if (cfg.mode == NUpMode.REPEAT_PHOTO) {
            "${cfg.columns}×${cfg.rows} Repeat Photo (${cfg.pageSize.label})"
        } else if (cfg.repeatSinglePdfPage) {
            "${cfg.columns}×${cfg.rows} Repeat Page (${cfg.orientation.label})"
        } else {
            "${cfg.columns}×${cfg.rows} N-Up (${cfg.pageSize.label})"
        }
        val cleanName = rawName.trim().ifBlank { defaultName }

        viewModelScope.launch {
            var persistedPhoto: String? = null
            if (cfg.mode == NUpMode.REPEAT_PHOTO) {
                val srcPath = _nupPhotoPath.value
                if (!srcPath.isNullOrBlank()) {
                    val srcFile = File(srcPath)
                    if (srcFile.exists()) {
                        val actionPhotosDir = File(appContext.filesDir, "saved_action_photos").apply { mkdirs() }
                        val savedCopy = File(actionPhotosDir, "action_${UUID.randomUUID().toString().take(8)}.jpg")
                        withContext(Dispatchers.IO) { srcFile.copyTo(savedCopy, overwrite = true) }
                        persistedPhoto = savedCopy.absolutePath
                    }
                }
            }

            val action = SavedRepeatableAction(
                id = UUID.randomUUID().toString().take(8),
                name = cleanName,
                actionType = type,
                nupConfig = cfg,
                savedPhotoPath = persistedPhoto
            )
            val updated = listOf(action) + _savedActions.value
            persistSavedActions(updated)
            _statusMessage.value = "Saved action \"$cleanName\" to repeat anytime."
        }
    }

    fun saveQuickWorkflowAction(
        name: String,
        type: SavedQuickActionType,
        compressionPresetName: String? = null
    ) {
        val cleanName = name.trim().ifBlank { type.label }
        val action = SavedRepeatableAction(
            id = UUID.randomUUID().toString().take(8),
            name = cleanName,
            actionType = type,
            compressionPresetName = compressionPresetName
        )
        viewModelScope.launch {
            persistSavedActions(listOf(action) + _savedActions.value)
            _statusMessage.value = "Saved reusable action \"$cleanName\"."
        }
    }

    fun loadSavedActionIntoComposer(action: SavedRepeatableAction) {
        action.nupConfig?.let { cfg ->
            _nupConfig.value = cfg
        }
        if (!action.savedPhotoPath.isNullOrBlank() && File(action.savedPhotoPath).exists()) {
            _nupPhotoPath.value = action.savedPhotoPath
        }
        _latestNUpResult.value = null
        scheduleNUpLivePreview(debounceMs = 0L)
    }

    fun runSavedRepeatableAction(
        action: SavedRepeatableAction,
        targetDoc: WorkspaceDocument? = null,
        onOpenComposer: () -> Unit = {},
        onOpenStudioOcr: () -> Unit = {}
    ) {
        val now = System.currentTimeMillis()
        val bumped = _savedActions.value.map {
            if (it.id == action.id) it.copy(runCount = it.runCount + 1, lastUsedMillis = now) else it
        }
        viewModelScope.launch { persistSavedActions(bumped) }

        val effectiveDoc = targetDoc ?: _activeDocument.value ?: resolveStartupDocument()

        when (action.actionType) {
            SavedQuickActionType.NUP_PDF -> {
                if (effectiveDoc != null && _activeDocument.value?.id != effectiveDoc.id) {
                    openDocument(effectiveDoc)
                }
                loadSavedActionIntoComposer(action)
                onOpenComposer()
                _statusMessage.value = "Loaded \"${action.name}\" with live preview."
            }
            SavedQuickActionType.REPEAT_PHOTO -> {
                loadSavedActionIntoComposer(action)
                onOpenComposer()
                _statusMessage.value = "Loaded \"${action.name}\" photo grid."
            }
            SavedQuickActionType.COMPRESS_PDF -> {
                if (effectiveDoc == null) {
                    _statusMessage.value = "Open or import a PDF first to run \"${action.name}\"."
                    return
                }
                openCompressionUtility(effectiveDoc)
                val preset = PdfCompressionPreset.entries.firstOrNull {
                    it.name == action.compressionPresetName
                } ?: PdfCompressionPreset.BALANCED
                runPdfCompression(PdfCompressionOptions.forPreset(preset))
            }
            SavedQuickActionType.OCR_ALL_PAGES -> {
                if (effectiveDoc == null) {
                    _statusMessage.value = "Open or import a PDF first to run \"${action.name}\"."
                    return
                }
                if (_activeDocument.value?.id != effectiveDoc.id) {
                    openDocument(effectiveDoc)
                }
                setRequestedStudioTab(StudioTab.OCR)
                onOpenStudioOcr()
                runOcrAllPages()
            }
        }
    }

    fun deleteSavedAction(actionId: String) {
        val target = _savedActions.value.firstOrNull { it.id == actionId }
        val next = _savedActions.value.filterNot { it.id == actionId }
        viewModelScope.launch {
            target?.savedPhotoPath?.let { path ->
                runCatching { File(path).delete() }
            }
            persistSavedActions(next)
            _statusMessage.value = "Removed saved action."
        }
    }

    private suspend fun persistSavedActions(actions: List<SavedRepeatableAction>) {
        _savedActions.value = actions
        val encoded = StudioActionsCodec.encodeActions(actions)
        appContext.studioDataStore.edit { it[savedActionsJsonKey] = encoded }
    }

    // --- Digital Signatures (Drawing Pad & Uploaded Image) ---

    suspend fun prepareSignatureUploadPreview(
        uri: Uri,
        removeWhiteBackground: Boolean,
        threshold: Int = 228
    ): Bitmap? {
        return signatureRepository.preparePreviewBitmapFromUri(
            uri = uri,
            removeWhiteBackground = removeWhiteBackground,
            backgroundThreshold = threshold
        )
    }

    fun saveDrawnSignature(
        strokes: List<SignatureStroke>,
        label: String,
        onCreated: (SavedSignature) -> Unit = {}
    ) {
        if (_isSavingSignature.value) return
        viewModelScope.launch {
            _isSavingSignature.value = true
            signatureRepository.saveDrawnSignature(
                strokes = strokes,
                label = label
            ).onSuccess { created ->
                _savedSignatures.value = signatureRepository.loadSavedSignatures()
                _statusMessage.value = "Saved drawn signature \"${created.label}\"."
                onCreated(created)
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Unable to save drawn signature."
            }
            _isSavingSignature.value = false
        }
    }

    fun saveUploadedSignature(
        uri: Uri,
        label: String,
        removeWhiteBackground: Boolean,
        threshold: Int = 228,
        onCreated: (SavedSignature) -> Unit = {}
    ) {
        if (_isSavingSignature.value) return
        viewModelScope.launch {
            _isSavingSignature.value = true
            signatureRepository.importSignatureImageFromUri(
                uri = uri,
                label = label,
                removeWhiteBackground = removeWhiteBackground,
                backgroundThreshold = threshold
            ).onSuccess { created ->
                _savedSignatures.value = signatureRepository.loadSavedSignatures()
                _statusMessage.value = "Saved uploaded signature \"${created.label}\"."
                onCreated(created)
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Unable to import signature image."
            }
            _isSavingSignature.value = false
        }
    }

    fun deleteSavedSignature(signatureId: String) {
        viewModelScope.launch {
            _savedSignatures.value = signatureRepository.deleteSignature(signatureId)
            _statusMessage.value = "Removed saved signature."
        }
    }

    fun applySignaturesToActivePdf(
        placements: List<PlacedSignature>,
        saveMode: PdfSignSaveMode,
        signerName: String,
        onSuccess: (PdfSignResult) -> Unit = {}
    ) {
        val doc = _activeDocument.value ?: return
        if (placements.isEmpty() || _isApplyingSignatures.value) return
        val sourceFile = File(doc.filePath)
        val firstSignedPage = placements.minOfOrNull { it.pageIndex } ?: _currentPageIndex.value

        viewModelScope.launch {
            _isApplyingSignatures.value = true
            runCatching {
                when (saveMode) {
                    PdfSignSaveMode.OVERWRITE_ORIGINAL -> {
                        val count = signatureEngine.applySignaturesToPdf(
                            sourcePdf = sourceFile,
                            outputPdf = sourceFile,
                            placements = placements,
                            signerName = signerName
                        ).getOrThrow()
                        val updatedDoc = pdfEngine.inspectDocumentSummary(
                            id = doc.id,
                            displayName = doc.displayName,
                            file = sourceFile,
                            isSample = doc.isSample
                        )
                        _activeDocument.value = updatedDoc
                        refreshWorkspaceListSync()
                        reloadActiveDocumentDetails(preservePageIndex = true)
                        PdfSignResult(
                            outputDocument = updatedDoc,
                            signatureCount = count,
                            pagesSigned = placements.map { it.pageIndex + 1 }.distinct().sorted(),
                            summaryMessage = "Embedded $count signature${if (count == 1) "" else "s"} into \"${updatedDoc.displayName}\"."
                        )
                    }
                    PdfSignSaveMode.SAVE_SIGNED_COPY -> {
                        val newId = UUID.randomUUID().toString().take(8)
                        val baseName = doc.displayName.removeSuffix(".pdf")
                        val displayName = "${baseName}_signed.pdf"
                        val safeName = displayName.replace(Regex("[^A-Za-z0-9._\\-]"), "_")
                        val destFile = File(pdfEngine.workspaceDir, "${newId}_$safeName")

                        val count = signatureEngine.applySignaturesToPdf(
                            sourcePdf = sourceFile,
                            outputPdf = destFile,
                            placements = placements,
                            signerName = signerName
                        ).getOrThrow()

                        val created = pdfEngine.inspectDocumentSummary(
                            id = newId,
                            displayName = displayName,
                            file = destFile,
                            isSample = false
                        )
                        refreshWorkspaceListSync()
                        openDocument(created, initialPageIndex = firstSignedPage)
                        PdfSignResult(
                            outputDocument = created,
                            signatureCount = count,
                            pagesSigned = placements.map { it.pageIndex + 1 }.distinct().sorted(),
                            summaryMessage = "Saved signed copy \"$displayName\" ($count signature${if (count == 1) "" else "s"})."
                        )
                    }
                }
            }.onSuccess { res ->
                _statusMessage.value = res.summaryMessage
                onSuccess(res)
            }.onFailure { err ->
                _statusMessage.value = "Signing failed: ${err.message ?: "Unknown error"}"
            }
            _isApplyingSignatures.value = false
        }
    }

    // --- Multi-PDF Batch OCR Processing Mode ---

    fun toggleBatchOcrSelection(docId: String) {
        val current = _batchOcrSelectedDocIds.value
        _batchOcrSelectedDocIds.value = if (current.contains(docId)) {
            current - docId
        } else {
            current + docId
        }
    }

    fun selectAllForBatchOcr() {
        _batchOcrSelectedDocIds.value = _documents.value
            .filter { !it.isPasswordProtected || it.isUnlockedInSession }
            .map { it.id }
            .toSet()
    }

    fun clearBatchOcrSelection() {
        _batchOcrSelectedDocIds.value = emptySet()
    }

    fun preselectActiveDocumentForBatchOcr() {
        val active = _activeDocument.value ?: return
        if (!active.isPasswordProtected || active.isUnlockedInSession) {
            _batchOcrSelectedDocIds.value = _batchOcrSelectedDocIds.value + active.id
        }
    }

    fun updateBatchOcrOptions(transform: (BatchOcrOptions) -> BatchOcrOptions) {
        if (_batchOcrState.value.isRunning) return
        _batchOcrState.value = _batchOcrState.value.copy(
            options = transform(_batchOcrState.value.options)
        )
    }

    fun importMultiplePdfsForBatchOcr(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val importedIds = mutableSetOf<String>()
            var failedCount = 0
            for (uri in uris) {
                runCatching {
                    val name = queryDisplayName(uri) ?: "Imported_${System.currentTimeMillis()}.pdf"
                    pdfEngine.importFromUri(uri, name)
                }.onSuccess { doc ->
                    if (!doc.isPasswordProtected || doc.isUnlockedInSession) {
                        importedIds += doc.id
                    }
                }.onFailure {
                    failedCount++
                }
            }
            refreshWorkspaceListSync()
            if (importedIds.isNotEmpty()) {
                _batchOcrSelectedDocIds.value = _batchOcrSelectedDocIds.value + importedIds
            }
            _statusMessage.value = when {
                importedIds.isNotEmpty() && failedCount == 0 ->
                    "Added ${importedIds.size} PDF${if (importedIds.size == 1) "" else "s"} to Batch OCR queue."
                importedIds.isNotEmpty() ->
                    "Added ${importedIds.size} PDF(s); $failedCount could not be imported."
                else ->
                    "Could not import selected PDF file(s)."
            }
            _isBusy.value = false
        }
    }

    fun startBatchOcr(retryFailedOnly: Boolean = false) {
        if (_batchOcrState.value.isRunning) return

        val docsById = _documents.value.associateBy { it.id }
        val targetDocs: List<WorkspaceDocument> = if (retryFailedOnly) {
            _batchOcrState.value.items
                .filter { it.status == BatchOcrItemStatus.FAILED || it.status == BatchOcrItemStatus.CANCELLED }
                .mapNotNull { docsById[it.doc.id] ?: it.doc }
        } else {
            val selectedIds = _batchOcrSelectedDocIds.value
            _documents.value.filter { selectedIds.contains(it.id) }
        }

        if (targetDocs.isEmpty()) {
            _statusMessage.value = "Select at least one PDF document to run Batch OCR."
            return
        }

        val existingCompletedById = if (retryFailedOnly) {
            _batchOcrState.value.items
                .filter { it.status == BatchOcrItemStatus.COMPLETED }
                .associateBy { it.doc.id }
        } else {
            emptyMap()
        }

        val options = _batchOcrState.value.options
        val startedAt = System.currentTimeMillis()

        batchOcrJob?.cancel()
        batchOcrJob = viewModelScope.launch {
            val initialItems = if (retryFailedOnly) {
                _batchOcrState.value.items.map { item ->
                    if (item.status == BatchOcrItemStatus.COMPLETED) item
                    else BatchOcrDocumentItem(
                        doc = docsById[item.doc.id] ?: item.doc,
                        status = BatchOcrItemStatus.QUEUED,
                        totalPages = (docsById[item.doc.id] ?: item.doc).pageCount
                    )
                }
            } else {
                targetDocs.map { doc ->
                    BatchOcrDocumentItem(
                        doc = doc,
                        status = BatchOcrItemStatus.QUEUED,
                        totalPages = doc.pageCount
                    )
                }
            }

            _batchOcrState.value = _batchOcrState.value.copy(
                isRunning = true,
                isCancelling = false,
                items = initialItems,
                activeDocId = targetDocs.firstOrNull()?.id,
                startedAtMillis = startedAt,
                finishedAtMillis = 0L
            )

            try {
                batchOcrEngine.processBatch(
                    documents = targetDocs,
                    options = options,
                    onStateUpdate = { updatedSubList, activeDocId ->
                        val updatedById = updatedSubList.associateBy { it.doc.id }
                        val merged = if (retryFailedOnly) {
                            _batchOcrState.value.items.map { prev ->
                                updatedById[prev.doc.id] ?: existingCompletedById[prev.doc.id] ?: prev
                            }
                        } else {
                            updatedSubList
                        }
                        _batchOcrState.value = _batchOcrState.value.copy(
                            items = merged,
                            activeDocId = activeDocId
                        )
                    }
                )
                refreshWorkspaceListSync()
                val finalState = _batchOcrState.value.copy(
                    isRunning = false,
                    isCancelling = false,
                    activeDocId = null,
                    finishedAtMillis = System.currentTimeMillis()
                )
                _batchOcrState.value = finalState
                _statusMessage.value = if (finalState.failedCount == 0) {
                    "Batch OCR completed ${finalState.completedCount} PDF(s) (${finalState.totalWords} words)."
                } else {
                    "Batch OCR finished: ${finalState.completedCount} succeeded, ${finalState.failedCount} failed."
                }
            } catch (_: CancellationException) {
                refreshWorkspaceListSync()
                val current = _batchOcrState.value
                val normalized = current.items.map { item ->
                    if (item.status == BatchOcrItemStatus.QUEUED ||
                        item.status == BatchOcrItemStatus.SCANNING ||
                        item.status == BatchOcrItemStatus.EMBEDDING
                    ) {
                        item.copy(status = BatchOcrItemStatus.CANCELLED, errorMessage = "Cancelled by user.")
                    } else {
                        item
                    }
                }
                _batchOcrState.value = current.copy(
                    isRunning = false,
                    isCancelling = false,
                    items = normalized,
                    activeDocId = null,
                    finishedAtMillis = System.currentTimeMillis()
                )
                _statusMessage.value = "Batch OCR cancelled (${normalized.count { it.status == BatchOcrItemStatus.COMPLETED }} completed)."
            }
        }
    }

    fun cancelBatchOcr() {
        if (!_batchOcrState.value.isRunning) return
        _batchOcrState.value = _batchOcrState.value.copy(isCancelling = true)
        batchOcrJob?.cancel()
    }

    fun resetBatchOcrResults() {
        if (_batchOcrState.value.isRunning) return
        _batchOcrState.value = BatchOcrSessionState(options = _batchOcrState.value.options)
    }

    fun buildCombinedBatchOcrText(): String {
        return batchOcrEngine.buildCombinedBatchText(_batchOcrState.value.items)
    }

    fun exportBatchOcrZipToUri(destUri: Uri) {
        val items = _batchOcrState.value.items
        if (items.none { it.status == BatchOcrItemStatus.COMPLETED }) {
            _statusMessage.value = "No completed OCR documents to export."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val count = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        batchOcrEngine.writeBatchZipToStream(items, out)
                    } ?: error("Unable to open destination file.")
                }
                _statusMessage.value = "Exported Batch OCR ZIP ($count files)."
            }.onFailure { err ->
                _statusMessage.value = "ZIP export failed: ${err.message}"
            }
            _isBusy.value = false
        }
    }

    fun prepareBatchZipForSharing(onReady: (String) -> Unit) {
        val items = _batchOcrState.value.items
        if (items.none { it.status == BatchOcrItemStatus.COMPLETED }) {
            _statusMessage.value = "No completed OCR documents to share."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val zipFile = withContext(Dispatchers.IO) {
                    val outDir = File(appContext.cacheDir, "batch_ocr_exports").apply { mkdirs() }
                    val file = File(outDir, "BananaPDF_Batch_OCR_${System.currentTimeMillis()}.zip")
                    FileOutputStream(file).use { fos ->
                        batchOcrEngine.writeBatchZipToStream(items, fos)
                    }
                    file
                }
                onReady(zipFile.absolutePath)
            }.onFailure { err ->
                _statusMessage.value = "Unable to prepare ZIP: ${err.message}"
            }
            _isBusy.value = false
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }
}
