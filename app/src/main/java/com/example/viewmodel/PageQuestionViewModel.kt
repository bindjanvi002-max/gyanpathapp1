package com.example.viewmodel

import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiErrorFormatter
import com.example.data.FirestorePageQuestionRepository
import com.example.data.GeminiPageQuestionRepository
import com.example.model.AppLanguage
import com.example.model.AsyncUiState
import com.example.model.CompetitiveExam
import com.example.model.PageExtractorProgress
import com.example.model.PageExtractorStage
import com.example.model.PageQuestionFilter
import com.example.model.PageSourceType
import com.example.model.TextbookPageAnalysis
import com.example.util.BitmapUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "PageQuestionVM"
private const val MAX_PDF_FILE_BYTES = 30L * 1024L * 1024L

data class PageExtractorDraftState(
    val examTrack: String = CompetitiveExam.NEET.shortName,
    val titleHint: String = "",
    val subjectHint: String = "",
    val sourceType: PageSourceType? = null,
    val sourceLabel: String = "",
    val previewBitmap: Bitmap? = null,
    val originalBitmap: Bitmap? = null,
    val isCameraOpen: Boolean = false,
    val isAdjustingCrop: Boolean = false,
    val pdfCachePath: String? = null,
    val pdfFileName: String = "",
    val pdfPageNumber: Int = 1,
    val pdfTotalPages: Int = 0,
    val isLoadingFile: Boolean = false,
    val isExtracting: Boolean = false,
    val progress: PageExtractorProgress = PageExtractorProgress(),
    val error: String? = null,
) {
    val hasPageReady: Boolean
        get() = previewBitmap != null && sourceType != null
}

class PageQuestionViewModel(
    private val userId: String,
    private val firestoreRepo: FirestorePageQuestionRepository,
    private val geminiRepo: GeminiPageQuestionRepository,
) : ViewModel() {

    val analysesState: StateFlow<AsyncUiState<List<TextbookPageAnalysis>>> =
        firestoreRepo.observePageAnalyses(userId)
            .map<List<TextbookPageAnalysis>, AsyncUiState<List<TextbookPageAnalysis>>> { AsyncUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(AsyncUiState.Error(error.localizedMessage ?: "Failed to load saved page analyses."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = AsyncUiState.Loading
            )

    private val _draftState = MutableStateFlow(PageExtractorDraftState())
    val draftState: StateFlow<PageExtractorDraftState> = _draftState.asStateFlow()

    private val _filterByPageId = MutableStateFlow<Map<String, PageQuestionFilter>>(emptyMap())
    val filterByPageId: StateFlow<Map<String, PageQuestionFilter>> = _filterByPageId.asStateFlow()

    private val _optimisticAnswersByPageId = MutableStateFlow<Map<String, Map<String, Int>>>(emptyMap())
    val optimisticAnswersByPageId: StateFlow<Map<String, Map<String, Int>>> = _optimisticAnswersByPageId.asStateFlow()

    private val _sourceBitmapByPageId = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val sourceBitmapByPageId: StateFlow<Map<String, Bitmap>> = _sourceBitmapByPageId.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun prefillExamIfDefault(examLabel: String?) {
        if (examLabel.isNullOrBlank()) return
        _draftState.update { cur ->
            if (cur.sourceType == null && cur.titleHint.isBlank()) {
                cur.copy(examTrack = examLabel.take(60))
            } else cur
        }
    }

    fun selectExamTrack(exam: String) {
        _draftState.update { it.copy(examTrack = exam.trim().ifBlank { "NEET" }.take(60), error = null) }
    }

    fun updateTitleHint(title: String) {
        _draftState.update { it.copy(titleHint = title.take(120), error = null) }
    }

    fun updateSubjectHint(subject: String) {
        _draftState.update { it.copy(subjectHint = subject.take(60), error = null) }
    }

    fun openCameraCapture() {
        _draftState.update { it.copy(isCameraOpen = true, isAdjustingCrop = false, error = null) }
    }

    fun closeCameraCapture() {
        _draftState.update { it.copy(isCameraOpen = false, error = null) }
    }

    fun onCameraCaptured(bitmap: Bitmap) {
        _draftState.update {
            it.copy(
                isCameraOpen = false,
                previewBitmap = bitmap,
                originalBitmap = bitmap,
                isAdjustingCrop = true,
                sourceType = PageSourceType.CAMERA,
                sourceLabel = "Camera Page Scan",
                pdfCachePath = null,
                pdfFileName = "",
                pdfPageNumber = 1,
                pdfTotalPages = 0,
                error = null
            )
        }
    }

    fun openCropAdjust() {
        _draftState.update { cur ->
            val orig = cur.originalBitmap ?: cur.previewBitmap ?: return@update cur
            cur.copy(originalBitmap = orig, isAdjustingCrop = true, error = null)
        }
    }

    fun cancelCropAdjust() {
        _draftState.update { it.copy(isAdjustingCrop = false, error = null) }
    }

    fun applyCropAdjust(adjusted: Bitmap) {
        _draftState.update {
            it.copy(
                previewBitmap = adjusted,
                isAdjustingCrop = false,
                error = null
            )
        }
    }

    fun clearSelectedPage() {
        _draftState.update {
            it.copy(
                sourceType = null,
                sourceLabel = "",
                previewBitmap = null,
                originalBitmap = null,
                isCameraOpen = false,
                isAdjustingCrop = false,
                pdfCachePath = null,
                pdfFileName = "",
                pdfPageNumber = 1,
                pdfTotalPages = 0,
                error = null
            )
        }
    }

    fun importPhotoUri(context: Context, uri: Uri, errorMsg: String) {
        viewModelScope.launch {
            _draftState.update { it.copy(isLoadingFile = true, error = null) }
            val result = withContext(Dispatchers.IO) {
                val bmp = BitmapUtils.decodeDownscaledBitmap(context, uri)
                val name = resolveDisplayName(context, uri, "Textbook Photo")
                bmp?.let { it to name }
            }
            if (result != null) {
                _draftState.update {
                    it.copy(
                        isLoadingFile = false,
                        sourceType = PageSourceType.GALLERY,
                        sourceLabel = result.second.take(150),
                        previewBitmap = result.first,
                        originalBitmap = result.first,
                        isAdjustingCrop = false,
                        pdfCachePath = null,
                        pdfFileName = "",
                        pdfPageNumber = 1,
                        pdfTotalPages = 0,
                        error = null
                    )
                }
            } else {
                _draftState.update { it.copy(isLoadingFile = false, error = errorMsg) }
            }
        }
    }

    fun importPdfUri(context: Context, uri: Uri, errorMsg: String) {
        viewModelScope.launch {
            _draftState.update { it.copy(isLoadingFile = true, error = null) }
            val outcome = withContext(Dispatchers.IO) {
                try {
                    val fileName = resolveDisplayName(context, uri, "textbook.pdf")
                    val cacheFile = File(context.cacheDir, "active_textbook_page.pdf")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(cacheFile).use { out ->
                            val buf = ByteArray(8192)
                            var total = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                total += read
                                if (total > MAX_PDF_FILE_BYTES) {
                                    throw IllegalStateException("PDF exceeds 30 MB limit.")
                                }
                                out.write(buf, 0, read)
                            }
                        }
                    } ?: return@withContext null

                    val rendered = renderPdfPageBitmap(cacheFile, requestedPage = 1)
                        ?: return@withContext null
                    Triple(cacheFile.absolutePath, fileName, rendered)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to import PDF", e)
                    null
                }
            }

            if (outcome != null) {
                val (path, fileName, rendered) = outcome
                val (bmp, pageNum, totalPages) = rendered
                _draftState.update {
                    it.copy(
                        isLoadingFile = false,
                        sourceType = PageSourceType.PDF_PAGE,
                        sourceLabel = "$fileName • Page $pageNum",
                        previewBitmap = bmp,
                        originalBitmap = bmp,
                        isAdjustingCrop = false,
                        pdfCachePath = path,
                        pdfFileName = fileName,
                        pdfPageNumber = pageNum,
                        pdfTotalPages = totalPages,
                        error = null
                    )
                }
            } else {
                _draftState.update { it.copy(isLoadingFile = false, error = errorMsg) }
            }
        }
    }

    fun selectPdfPage(pageNumber: Int, errorMsg: String) {
        val current = _draftState.value
        val cachePath = current.pdfCachePath ?: return
        if (current.isLoadingFile || current.pdfTotalPages <= 0) return
        val clamped = pageNumber.coerceIn(1, current.pdfTotalPages)
        if (clamped == current.pdfPageNumber && current.previewBitmap != null) return

        viewModelScope.launch {
            _draftState.update { it.copy(isLoadingFile = true, error = null) }
            val rendered = withContext(Dispatchers.IO) {
                renderPdfPageBitmap(File(cachePath), clamped)
            }
            if (rendered != null) {
                val (bmp, safePage, totalPages) = rendered
                _draftState.update {
                    it.copy(
                        isLoadingFile = false,
                        previewBitmap = bmp,
                        originalBitmap = bmp,
                        pdfPageNumber = safePage,
                        pdfTotalPages = totalPages,
                        sourceLabel = "${it.pdfFileName} • Page $safePage",
                        error = null
                    )
                }
            } else {
                _draftState.update { it.copy(isLoadingFile = false, error = errorMsg) }
            }
        }
    }

    fun analyzeCurrentPage(
        language: AppLanguage,
        deepReasoning: Boolean,
        noPageError: String,
        onCreated: (String) -> Unit,
    ) {
        val current = _draftState.value
        if (current.isExtracting) return
        val bitmap = current.previewBitmap
        val sourceType = current.sourceType
        if (bitmap == null || sourceType == null) {
            _draftState.update { it.copy(error = noPageError) }
            return
        }

        viewModelScope.launch {
            _draftState.update {
                it.copy(
                    isExtracting = true,
                    progress = PageExtractorProgress(PageExtractorStage.PREPARING_PAGE, current.sourceLabel),
                    error = null
                )
            }
            try {
                val aiResult = geminiRepo.extractQuestionsFromPage(
                    bitmap = bitmap,
                    examTrack = current.examTrack,
                    titleHint = current.titleHint,
                    subjectHint = current.subjectHint,
                    sourceLabel = current.sourceLabel,
                    language = language,
                    deepReasoning = deepReasoning,
                    onProgress = { progress ->
                        _draftState.update { it.copy(progress = progress) }
                    }
                )
                _draftState.update {
                    it.copy(progress = PageExtractorProgress(PageExtractorStage.SAVING_BANK, aiResult.detectedTitle))
                }

                val saveRes = firestoreRepo.createPageAnalysis(
                    examTrack = current.examTrack,
                    sourceType = sourceType,
                    sourceLabel = current.sourceLabel,
                    pdfPageNumber = if (sourceType == PageSourceType.PDF_PAGE) current.pdfPageNumber else 1,
                    language = language,
                    aiResult = aiResult
                )
                saveRes.fold(
                    onSuccess = { newId ->
                        _sourceBitmapByPageId.update { it + (newId to bitmap) }
                        _draftState.update {
                            it.copy(
                                isExtracting = false,
                                progress = PageExtractorProgress(PageExtractorStage.DONE),
                                titleHint = "",
                                previewBitmap = null,
                                originalBitmap = null,
                                sourceType = null,
                                sourceLabel = "",
                                error = null
                            )
                        }
                        onCreated(newId)
                    },
                    onFailure = { err ->
                        _draftState.update {
                            it.copy(
                                isExtracting = false,
                                progress = PageExtractorProgress(),
                                error = err.localizedMessage ?: "Extracted questions, but cloud save failed."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                _draftState.update { it.copy(isExtracting = false, progress = PageExtractorProgress()) }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Page extraction failed", e)
                _draftState.update {
                    it.copy(
                        isExtracting = false,
                        progress = PageExtractorProgress(),
                        error = AiErrorFormatter.format(e, language, "Could not analyze this page. Please retry with a clearer photo.")
                    )
                }
            }
        }
    }

    fun selectFilter(pageId: String, filter: PageQuestionFilter) {
        _filterByPageId.update { it + (pageId to filter) }
    }

    fun selectOption(analysis: TextbookPageAnalysis, questionId: String, optionIndex: Int) {
        val base = _optimisticAnswersByPageId.value[analysis.id] ?: analysis.attemptedAnswers
        val updated = base + (questionId to optionIndex)
        _optimisticAnswersByPageId.update { it + (analysis.id to updated) }
        viewModelScope.launch {
            firestoreRepo.updateAttemptedAnswers(analysis.id, updated).onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to sync quiz answer."
            }
        }
    }

    fun resetQuiz(analysis: TextbookPageAnalysis) {
        _optimisticAnswersByPageId.update { it + (analysis.id to emptyMap()) }
        viewModelScope.launch {
            firestoreRepo.updateAttemptedAnswers(analysis.id, emptyMap()).onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to reset quiz progress."
            }
        }
    }

    fun deleteAnalysis(pageId: String, deletedMsg: String) {
        viewModelScope.launch {
            firestoreRepo.deletePageAnalysis(pageId).fold(
                onSuccess = {
                    _sourceBitmapByPageId.update { it - pageId }
                    _optimisticAnswersByPageId.update { it - pageId }
                    _snackbarMessage.value = deletedMsg
                },
                onFailure = { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Could not delete page analysis."
                }
            )
        }
    }

    private fun renderPdfPageBitmap(file: File, requestedPage: Int): Triple<Bitmap, Int, Int>? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val total = renderer.pageCount
            if (total <= 0) return null
            val safePageNum = requestedPage.coerceIn(1, total)
            renderer.openPage(safePageNum - 1).use { page ->
                val maxSide = max(page.width, page.height).coerceAtLeast(1)
                val scale = (1800f / maxSide.toFloat()).coerceIn(1f, 3f)
                val targetW = (page.width * scale).roundToInt().coerceIn(400, 1920)
                val targetH = (page.height * scale).roundToInt().coerceIn(400, 2200)
                val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                Triple(bitmap, safePageNum, total)
            }
        } catch (e: Exception) {
            Log.e(TAG, "PdfRenderer failed", e)
            null
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri, fallback: String): String {
        var cursor: Cursor? = null
        return try {
            cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } ?: fallback else fallback
            } else fallback
        } catch (_: Exception) {
            fallback
        } finally {
            cursor?.close()
        }
    }
}
