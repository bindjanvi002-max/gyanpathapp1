package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FirestorePaperAnalysisRepository
import com.example.data.GeminiPaperAnalysisRepository
import com.example.model.AppLanguage
import com.example.model.AsyncUiState
import com.example.model.AttachedPaperPdf
import com.example.model.AttachedPaperPhoto
import com.example.model.CompetitiveExam
import com.example.model.MAX_PAPER_BATCH_BYTES
import com.example.model.PaperAnalysisExamTrack
import com.example.model.PaperAnalysisProgress
import com.example.model.PaperAnalysisReport
import com.example.model.PaperAnalysisStage
import com.example.model.YearSpanPreset
import com.example.util.BitmapUtils
import com.example.util.PaperAnalysisUtils
import com.example.model.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private const val TAG = "PaperAnalysisVM"
private const val MAX_PREDICTED_QUESTIONS = 12

data class PaperAnalysisDraftState(
    val selectedExamTrack: PaperAnalysisExamTrack = PaperAnalysisExamTrack.JEE_ADV,
    val customExamName: String = "",
    val subjectFocus: String = "",
    val yearSpanPreset: YearSpanPreset = YearSpanPreset.FIVE_YEARS,
    val customYearSpan: String = "",
    val pdfs: List<AttachedPaperPdf> = emptyList(),
    val photos: List<AttachedPaperPhoto> = emptyList(),
    val pastedText: String = "",
    val planDays: Int = 30,
    val dailyHours: Int = 4,
    val isCameraOpen: Boolean = false,
    val hasInitializedExam: Boolean = false,
    val isImportingFiles: Boolean = false,
    val isAnalyzing: Boolean = false,
    val progress: PaperAnalysisProgress = PaperAnalysisProgress(),
    val error: String? = null,
) {
    val totalAttachedBytes: Long
        get() = pdfs.sumOf { it.sizeBytes } + photos.sumOf { it.estimatedBytes }

    val hasMediaOrText: Boolean
        get() = pdfs.isNotEmpty() || photos.isNotEmpty() || pastedText.isNotBlank()

    val hasAnyInput: Boolean
        get() = hasMediaOrText || subjectFocus.isNotBlank()

    val isCustomExamValid: Boolean
        get() = selectedExamTrack != PaperAnalysisExamTrack.CUSTOM || customExamName.isNotBlank()

    val canRunAnalysis: Boolean
        get() = isCustomExamValid && !isImportingFiles && !isAnalyzing
}

class PaperAnalysisViewModel(
    private val userId: String,
    private val firestoreRepo: FirestorePaperAnalysisRepository,
    private val geminiRepo: GeminiPaperAnalysisRepository,
) : ViewModel() {

    private val _pendingLocalReports = MutableStateFlow<Map<String, PaperAnalysisReport>>(emptyMap())

    private val cloudReportsState = firestoreRepo.observeReports(userId)
        .map<List<PaperAnalysisReport>, AsyncUiState<List<PaperAnalysisReport>>> {
            AsyncUiState.Success(it)
        }
        .catch { error ->
            if (error is CancellationException) throw error
            emit(AsyncUiState.Error(error.localizedMessage ?: "Failed to load saved reports."))
        }

    val reportsState: StateFlow<AsyncUiState<List<PaperAnalysisReport>>> =
        combine(cloudReportsState, _pendingLocalReports) { cloudState, pendingMap ->
            val pendingList = pendingMap.values.sortedByDescending { it.createdAt?.seconds ?: 0L }
            when (cloudState) {
                is AsyncUiState.Success -> AsyncUiState.Success(pendingList + cloudState.data)
                is AsyncUiState.Loading -> if (pendingList.isNotEmpty()) AsyncUiState.Success(pendingList) else AsyncUiState.Loading
                is AsyncUiState.Error -> if (pendingList.isNotEmpty()) AsyncUiState.Success(pendingList) else cloudState
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = AsyncUiState.Loading
        )

    private val _draftState = MutableStateFlow(PaperAnalysisDraftState())
    val draftState: StateFlow<PaperAnalysisDraftState> = _draftState.asStateFlow()

    // Optimistic per-report completed task IDs override while Firestore write is in flight.
    private val _optimisticCompleted = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val optimisticCompleted: StateFlow<Map<String, List<String>>> = _optimisticCompleted.asStateFlow()

    private val _syncingReportIds = MutableStateFlow<Set<String>>(emptySet())
    val syncingReportIds: StateFlow<Set<String>> = _syncingReportIds.asStateFlow()

    private val _generatingPredictedIds = MutableStateFlow<Set<String>>(emptySet())
    val generatingPredictedIds: StateFlow<Set<String>> = _generatingPredictedIds.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun syncDefaultExamIfNeeded(profileExam: CompetitiveExam?, profileCustomName: String?) {
        _draftState.update { state ->
            if (state.hasInitializedExam) return@update state
            val mapped = PaperAnalysisExamTrack.defaultFromCompetitiveExam(profileExam)
            state.copy(
                selectedExamTrack = mapped,
                customExamName = if (mapped == PaperAnalysisExamTrack.CUSTOM) {
                    profileCustomName.orEmpty().take(50)
                } else {
                    state.customExamName
                },
                hasInitializedExam = true
            )
        }
    }

    fun selectExamTrack(track: PaperAnalysisExamTrack) {
        _draftState.update { it.copy(selectedExamTrack = track, hasInitializedExam = true, error = null) }
    }

    fun updateCustomExamName(text: String) {
        _draftState.update { it.copy(customExamName = text.take(50), error = null) }
    }

    fun updateSubjectFocus(text: String) {
        _draftState.update { it.copy(subjectFocus = text.take(140), error = null) }
    }

    fun selectYearSpan(preset: YearSpanPreset) {
        _draftState.update { it.copy(yearSpanPreset = preset, error = null) }
    }

    fun updateCustomYearSpan(text: String) {
        _draftState.update { it.copy(customYearSpan = text.take(40), error = null) }
    }

    fun updatePastedText(text: String) {
        _draftState.update { it.copy(pastedText = text.take(12_000), error = null) }
    }

    fun updatePlanDays(days: Int) {
        _draftState.update { it.copy(planDays = days.coerceIn(7, 180)) }
    }

    fun updateDailyHours(hours: Int) {
        _draftState.update { it.copy(dailyHours = hours.coerceIn(1, 12)) }
    }

    fun openCamera() {
        _draftState.update { it.copy(isCameraOpen = true, error = null) }
    }

    fun closeCamera() {
        _draftState.update { it.copy(isCameraOpen = false) }
    }

    fun addCapturedPhoto(bitmap: Bitmap, limitExceededMsg: String) {
        viewModelScope.launch {
            _draftState.update { it.copy(isCameraOpen = false, isImportingFiles = true, error = null) }
            val currentTotal = _draftState.value.totalAttachedBytes
            val photo = withContext(Dispatchers.IO) {
                try {
                    val jpegBytes = BitmapUtils.compressBitmapToJpeg(bitmap, maxDimension = 1400, quality = 78)
                    val actualBytes = jpegBytes.size.toLong()
                    if (currentTotal + actualBytes > MAX_PAPER_BATCH_BYTES) {
                        null
                    } else {
                        AttachedPaperPhoto(
                            id = UUID.randomUUID().toString(),
                            displayName = "camera_page_${System.currentTimeMillis() % 10000}.jpg",
                            bitmap = bitmap,
                            jpegBytes = jpegBytes,
                            estimatedBytes = actualBytes
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to process captured photo", e)
                    null
                }
            }
            if (photo == null) {
                _draftState.update { it.copy(isImportingFiles = false) }
                _snackbarMessage.value = limitExceededMsg
            } else {
                _draftState.update { state ->
                    state.copy(
                        photos = state.photos + photo,
                        isImportingFiles = false
                    )
                }
            }
        }
    }

    fun removePdf(id: String) {
        _draftState.update { state -> state.copy(pdfs = state.pdfs.filterNot { it.id == id }, error = null) }
    }

    fun removePhoto(id: String) {
        _draftState.update { state -> state.copy(photos = state.photos.filterNot { it.id == id }, error = null) }
    }

    fun clearDraftAttachments() {
        _draftState.update {
            it.copy(
                pdfs = emptyList(),
                photos = emptyList(),
                pastedText = "",
                subjectFocus = "",
                error = null
            )
        }
    }

    fun importPdfUris(context: Context, uris: List<Uri>, limitExceededMsg: String) {
        if (uris.isEmpty()) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            _draftState.update { it.copy(isImportingFiles = true, error = null) }
            var currentTotal = _draftState.value.totalAttachedBytes
            val added = mutableListOf<AttachedPaperPdf>()
            var hitLimit = false

            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    try {
                        val (name, knownSize) = queryFileMeta(appContext, uri)
                        val displayName = name ?: "paper_${added.size + 1}.pdf"

                        // Fast pre-check before loading bytes into memory to prevent OOM on huge files.
                        if (knownSize != null && knownSize > 0L && currentTotal + knownSize > MAX_PAPER_BATCH_BYTES) {
                            hitLimit = true
                            continue
                        }

                        val remainingBudget = (MAX_PAPER_BATCH_BYTES - currentTotal).coerceAtLeast(0L)
                        val bytes = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                            readStreamUpTo(stream, remainingBudget)
                        }
                        if (bytes == null) {
                            hitLimit = true
                            continue
                        }
                        if (bytes.isEmpty()) continue

                        val pageCount = geminiRepo.inspectPdfPageCount(appContext.cacheDir, bytes)
                        currentTotal += bytes.size
                        added.add(
                            AttachedPaperPdf(
                                id = UUID.randomUUID().toString(),
                                displayName = displayName,
                                bytes = bytes,
                                pageCount = pageCount
                            )
                        )
                    } catch (e: OutOfMemoryError) {
                        Log.e(TAG, "OOM while reading PDF URI", e)
                        hitLimit = true
                    } catch (e: SecurityException) {
                        Log.e(TAG, "Permission error reading PDF URI", e)
                        _snackbarMessage.value = "Cannot access one of the selected PDFs. Please re-pick the file."
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to read PDF URI", e)
                    }
                }
            }

            _draftState.update { state ->
                state.copy(
                    pdfs = state.pdfs + added,
                    isImportingFiles = false
                )
            }
            if (hitLimit) {
                _snackbarMessage.value = limitExceededMsg
            }
        }
    }

    fun importPhotoUris(context: Context, uris: List<Uri>, limitExceededMsg: String) {
        if (uris.isEmpty()) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            _draftState.update { it.copy(isImportingFiles = true, error = null) }
            var currentTotal = _draftState.value.totalAttachedBytes
            val added = mutableListOf<AttachedPaperPhoto>()
            var hitLimit = false

            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    try {
                        val bitmap = BitmapUtils.decodeDownscaledBitmap(appContext, uri) ?: continue
                        val jpegBytes = BitmapUtils.compressBitmapToJpeg(bitmap, maxDimension = 1400, quality = 78)
                        val actualBytes = jpegBytes.size.toLong()
                        if (currentTotal + actualBytes > MAX_PAPER_BATCH_BYTES) {
                            hitLimit = true
                            continue
                        }
                        currentTotal += actualBytes
                        val (queriedName, _) = queryFileMeta(appContext, uri)
                        val name = queriedName ?: "page_${added.size + 1}.jpg"
                        added.add(
                            AttachedPaperPhoto(
                                id = UUID.randomUUID().toString(),
                                displayName = name,
                                bitmap = bitmap,
                                jpegBytes = jpegBytes,
                                estimatedBytes = actualBytes
                            )
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to decode photo URI", e)
                    }
                }
            }

            _draftState.update { state ->
                state.copy(
                    photos = state.photos + added,
                    isImportingFiles = false
                )
            }
            if (hitLimit) {
                _snackbarMessage.value = limitExceededMsg
            }
        }
    }

    fun runAnalysis(
        cacheDir: File,
        language: AppLanguage,
        resolvedYearSpanLabel: String,
        deepReasoning: Boolean,
        onReportCreated: (String) -> Unit
    ) {
        val draft = _draftState.value
        if (!draft.canRunAnalysis) return
        val examTrack = draft.selectedExamTrack
        val examLabel = examTrack.displayLabel(draft.customExamName)
        val examDesc = examTrack.descriptionForPrompt(draft.customExamName)

        val sourceSummary = buildList {
            if (draft.pdfs.isNotEmpty()) {
                val totalPages = draft.pdfs.sumOf { it.pageCount }
                val pdfPart = "${draft.pdfs.size} PDF${if (draft.pdfs.size > 1) "s" else ""}"
                add(if (totalPages > 0) "$pdfPart ($totalPages pp)" else pdfPart)
            }
            if (draft.photos.isNotEmpty()) add("${draft.photos.size} photo${if (draft.photos.size > 1) "s" else ""}")
            if (draft.pastedText.isNotBlank()) add("Pasted text")
            if (draft.pdfs.isEmpty() && draft.photos.isEmpty() && draft.pastedText.isBlank()) {
                add("Exam Trend Search")
            }
            if (draft.subjectFocus.isNotBlank()) add(draft.subjectFocus.trim().take(40))
        }.joinToString(" · ").ifBlank { "Exam Trend Search" }

        viewModelScope.launch {
            _draftState.update {
                it.copy(
                    isAnalyzing = true,
                    progress = PaperAnalysisProgress(PaperAnalysisStage.PREPARING_FILES, 0, 1, 0.05f),
                    error = null
                )
            }
            try {
                val aiResult = geminiRepo.analyzePapers(
                    cacheDir = cacheDir,
                    examTrack = examTrack,
                    examName = examLabel,
                    examDescription = examDesc,
                    subjectFocus = draft.subjectFocus,
                    yearSpanLabel = resolvedYearSpanLabel,
                    planDays = draft.planDays,
                    dailyHours = draft.dailyHours,
                    pdfs = draft.pdfs,
                    photos = draft.photos,
                    pastedText = draft.pastedText,
                    language = language,
                    deepReasoning = deepReasoning,
                    onProgress = { progress ->
                        _draftState.update { it.copy(progress = progress) }
                    }
                )

                _draftState.update {
                    it.copy(
                        progress = PaperAnalysisProgress(
                            stage = PaperAnalysisStage.SAVING_REPORT,
                            currentStep = 1,
                            totalSteps = 1,
                            fraction = 0.95f
                        )
                    )
                }

                val saveRes = firestoreRepo.createReport(
                    examTrack = examLabel,
                    examKey = examTrack.name,
                    subjectFocus = draft.subjectFocus,
                    yearSpanLabel = resolvedYearSpanLabel,
                    sourceSummary = sourceSummary,
                    language = language,
                    planDays = draft.planDays,
                    dailyHours = draft.dailyHours,
                    aiResult = aiResult
                )
                saveRes.fold(
                    onSuccess = { newId ->
                        _draftState.update {
                            it.copy(
                                isAnalyzing = false,
                                progress = PaperAnalysisProgress(),
                                pdfs = emptyList(),
                                photos = emptyList(),
                                pastedText = "",
                                error = null
                            )
                        }
                        onReportCreated(newId)
                    },
                    onFailure = { e ->
                        Log.w(TAG, "Cloud save failed after analysis; opening pending local report", e)
                        val localId = "local_${UUID.randomUUID()}"
                        val nowTs = Timestamp.now()
                        val pendingReport = PaperAnalysisReport(
                            id = localId,
                            userId = userId,
                            examTrack = examLabel,
                            examKey = examTrack.name,
                            subjectFocus = draft.subjectFocus.trim(),
                            yearSpanLabel = resolvedYearSpanLabel,
                            sourceSummary = sourceSummary,
                            language = language.code,
                            planDays = draft.planDays,
                            dailyHours = draft.dailyHours,
                            executiveSummary = aiResult.executiveSummary,
                            topics = aiResult.topics,
                            difficultyEasyPct = aiResult.difficultyEasyPct,
                            difficultyMediumPct = aiResult.difficultyMediumPct,
                            difficultyHardPct = aiResult.difficultyHardPct,
                            questionTypes = aiResult.questionTypes,
                            commonTraps = aiResult.commonTraps,
                            predictedQuestions = aiResult.predictedQuestions,
                            expectedHotTopics = aiResult.expectedHotTopics,
                            strategyTips = aiResult.strategyTips,
                            studyPlanTasks = aiResult.studyPlanTasks,
                            completedTaskIds = emptyList(),
                            createdAt = nowTs,
                            updatedAt = nowTs
                        )
                        _pendingLocalReports.update { it + (localId to pendingReport) }
                        _draftState.update {
                            it.copy(
                                isAnalyzing = false,
                                progress = PaperAnalysisProgress(),
                                pdfs = emptyList(),
                                photos = emptyList(),
                                pastedText = "",
                                error = null
                            )
                        }
                        _snackbarMessage.value = "Report ready! Tap Retry Cloud Sync inside the report to save permanently."
                        onReportCreated(localId)
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Paper analysis timed out", e)
                _draftState.update {
                    it.copy(
                        isAnalyzing = false,
                        progress = PaperAnalysisProgress(),
                        error = PaperAnalysisUtils.humanizeAnalysisError(e, language)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Paper analysis failed", e)
                _draftState.update {
                    it.copy(
                        isAnalyzing = false,
                        progress = PaperAnalysisProgress(),
                        error = PaperAnalysisUtils.humanizeAnalysisError(e, language)
                    )
                }
            }
        }
    }

    fun toggleTaskCompleted(report: PaperAnalysisReport, taskId: String) {
        val currentIds = _optimisticCompleted.value[report.id] ?: report.completedTaskIds
        val updatedIds = if (taskId in currentIds) {
            currentIds.filterNot { it == taskId }
        } else {
            (currentIds + taskId).distinct()
        }

        if (report.isPendingLocalSync()) {
            _pendingLocalReports.update { map ->
                val existing = map[report.id] ?: return@update map
                map + (report.id to existing.copy(completedTaskIds = updatedIds, updatedAt = Timestamp.now()))
            }
            return
        }

        _optimisticCompleted.update { it + (report.id to updatedIds) }

        viewModelScope.launch {
            val res = firestoreRepo.updateCompletedTasks(report.id, updatedIds)
            if (res.isSuccess) {
                _optimisticCompleted.update { it - report.id }
            } else {
                _optimisticCompleted.update { it - report.id }
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage
                    ?: "Could not sync task progress."
            }
        }
    }

    fun retryPendingSync(
        report: PaperAnalysisReport,
        syncedMsg: String,
        onSynced: (String) -> Unit
    ) {
        if (!report.isPendingLocalSync()) return
        if (report.id in _syncingReportIds.value) return
        viewModelScope.launch {
            _syncingReportIds.update { it + report.id }
            val latest = _pendingLocalReports.value[report.id] ?: report
            val res = firestoreRepo.createReportFromReport(latest)
            _syncingReportIds.update { it - report.id }
            res.fold(
                onSuccess = { newCloudId ->
                    _pendingLocalReports.update { it - report.id }
                    _snackbarMessage.value = syncedMsg
                    onSynced(newCloudId)
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.localizedMessage
                        ?: "Cloud sync still unavailable. Please check your connection and try again."
                }
            )
        }
    }

    fun generateMorePredictedQuestions(
        report: PaperAnalysisReport,
        language: AppLanguage,
        addedMsg: String,
    ) {
        if (report.id in _generatingPredictedIds.value) return
        if (report.predictedQuestions.size >= MAX_PREDICTED_QUESTIONS) return
        viewModelScope.launch {
            _generatingPredictedIds.update { it + report.id }
            try {
                val fresh = geminiRepo.generateMorePredictedQuestions(
                    examTrackLabel = report.examTrack,
                    subjectFocus = report.subjectFocus,
                    topTopics = report.topics.take(6).map { "${it.name} (${it.weightagePercent}%)" },
                    questionTypes = report.questionTypes.map { it.questionType },
                    commonTraps = report.commonTraps,
                    existingQuestionTexts = report.predictedQuestions.map { it.questionText },
                    language = language,
                    existingCount = report.predictedQuestions.size
                )
                val merged = (report.predictedQuestions + fresh).take(MAX_PREDICTED_QUESTIONS)
                if (report.isPendingLocalSync()) {
                    _pendingLocalReports.update { map ->
                        val existing = map[report.id] ?: return@update map
                        map + (report.id to existing.copy(predictedQuestions = merged, updatedAt = Timestamp.now()))
                    }
                    _snackbarMessage.value = addedMsg
                } else {
                    val saveRes = firestoreRepo.updatePredictedQuestions(report.id, merged)
                    if (saveRes.isSuccess) {
                        _snackbarMessage.value = addedMsg
                    } else {
                        _snackbarMessage.value = saveRes.exceptionOrNull()?.localizedMessage
                            ?: "Generated questions, but failed to save to cloud."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed generating more predicted questions", e)
                _snackbarMessage.value = PaperAnalysisUtils.humanizeAnalysisError(e, language)
            } finally {
                _generatingPredictedIds.update { it - report.id }
            }
        }
    }

    fun deleteReport(reportId: String, deletedMsg: String) {
        if (reportId.startsWith("local_")) {
            _pendingLocalReports.update { it - reportId }
            _snackbarMessage.value = deletedMsg
            return
        }
        viewModelScope.launch {
            val res = firestoreRepo.deleteReport(reportId)
            if (res.isSuccess) {
                _snackbarMessage.value = deletedMsg
            } else {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage
                    ?: "Failed to delete report."
            }
        }
    }

    private fun queryFileMeta(context: Context, uri: Uri): Pair<String?, Long?> {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIdx >= 0 && !c.isNull(nameIdx)) c.getString(nameIdx) else null
                    val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else null
                    name to size
                } else {
                    null to null
                }
            } ?: (null to null)
        } catch (_: Exception) {
            null to null
        }
    }

    /** Reads stream into memory, aborting early and returning null if total bytes exceed [maxAllowedBytes]. */
    private fun readStreamUpTo(input: java.io.InputStream, maxAllowedBytes: Long): ByteArray? {
        val buffer = ByteArray(16 * 1024)
        val out = ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxAllowedBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
