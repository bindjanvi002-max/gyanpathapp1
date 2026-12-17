package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiErrorFormatter
import com.example.data.FirestoreChapterTestRepository
import com.example.data.GeminiChapterTestRepository
import com.example.model.AppLanguage
import com.example.model.AsyncUiState
import com.example.model.AttachedPaperPdf
import com.example.model.AttachedPaperPhoto
import com.example.model.ChapterTestPaper
import com.example.model.ChapterTestProgress
import com.example.model.ChapterTestScoringMode
import com.example.model.ChapterTestSection
import com.example.model.ChapterTestStage
import com.example.model.MAX_PAPER_BATCH_BYTES
import com.example.model.QuizDifficulty
import com.example.util.BitmapUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private const val TAG = "ChapterTestVM"

enum class ChapterMcqFilter {
    ALL,
    ANSWERED,
    UNANSWERED
}

data class ChapterTestDraftState(
    val chapterTitleHint: String = "",
    val subjectHint: String = "",
    val classOrExamHint: String = "",
    val difficulty: QuizDifficulty = QuizDifficulty.MIXED,
    val scoringMode: ChapterTestScoringMode = ChapterTestScoringMode.COMPETITIVE,
    val pdfs: List<AttachedPaperPdf> = emptyList(),
    val photos: List<AttachedPaperPhoto> = emptyList(),
    val pastedText: String = "",
    val isImportingFiles: Boolean = false,
    val isGenerating: Boolean = false,
    val progress: ChapterTestProgress = ChapterTestProgress(),
    val error: String? = null,
) {
    val totalAttachedBytes: Long
        get() = pdfs.sumOf { it.sizeBytes } + photos.sumOf { it.estimatedBytes }

    val isTopicOnlyMode: Boolean
        get() = pdfs.isEmpty() && photos.isEmpty() && pastedText.trim().length < 180

    val hasAnyInput: Boolean
        get() = chapterTitleHint.isNotBlank() ||
            subjectHint.isNotBlank() ||
            classOrExamHint.isNotBlank() ||
            pdfs.isNotEmpty() ||
            photos.isNotEmpty() ||
            pastedText.isNotBlank()
}

data class ChapterTestRunnerState(
    val activeTestId: String? = null,
    val selectedSection: ChapterTestSection = ChapterTestSection.A,
    val mcqFilter: ChapterMcqFilter = ChapterMcqFilter.ALL,
    val mcqAnswers: Map<String, Int> = emptyMap(),
    val textAnswers: Map<String, String> = emptyMap(),
    val expandedHintIds: Set<String> = emptySet(),
    val showAnswerKeyPreview: Boolean = false,
    val isGrading: Boolean = false,
    val isResetting: Boolean = false,
    val gradingError: String? = null,
)

class ChapterTestViewModel(
    private val userId: String,
    private val firestoreRepo: FirestoreChapterTestRepository,
    private val geminiRepo: GeminiChapterTestRepository,
) : ViewModel() {

    val testsState: StateFlow<AsyncUiState<List<ChapterTestPaper>>> =
        firestoreRepo.observeTests(userId)
            .map<List<ChapterTestPaper>, AsyncUiState<List<ChapterTestPaper>>> {
                AsyncUiState.Success(it)
            }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(AsyncUiState.Error(error.localizedMessage ?: "Failed to load chapter tests."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = AsyncUiState.Loading
            )

    private val _draftState = MutableStateFlow(ChapterTestDraftState())
    val draftState: StateFlow<ChapterTestDraftState> = _draftState.asStateFlow()

    private val _runnerState = MutableStateFlow(ChapterTestRunnerState())
    val runnerState: StateFlow<ChapterTestRunnerState> = _runnerState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun updateChapterTitleHint(text: String) {
        _draftState.update { it.copy(chapterTitleHint = text.take(120), error = null) }
    }

    fun updateSubjectHint(text: String) {
        _draftState.update { it.copy(subjectHint = text.take(60), error = null) }
    }

    fun updateClassOrExamHint(text: String) {
        _draftState.update { it.copy(classOrExamHint = text.take(60), error = null) }
    }

    fun selectDifficulty(difficulty: QuizDifficulty) {
        _draftState.update { it.copy(difficulty = difficulty, error = null) }
    }

    fun selectScoringMode(scoringMode: ChapterTestScoringMode) {
        _draftState.update { it.copy(scoringMode = scoringMode, error = null) }
    }

    fun updatePastedText(text: String) {
        _draftState.update { it.copy(pastedText = text.take(12_000), error = null) }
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
                        val displayName = name ?: "chapter_${added.size + 1}.pdf"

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

                        currentTotal += bytes.size
                        added.add(
                            AttachedPaperPdf(
                                id = UUID.randomUUID().toString(),
                                displayName = displayName,
                                bytes = bytes
                            )
                        )
                    } catch (e: OutOfMemoryError) {
                        Log.e(TAG, "OOM while reading chapter PDF URI", e)
                        hitLimit = true
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to read chapter PDF URI", e)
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
                        Log.e(TAG, "Failed to decode chapter photo URI", e)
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

    fun generateChapterTest(
        cacheDir: File,
        language: AppLanguage,
        deepReasoning: Boolean,
        onTestCreated: (String) -> Unit
    ) {
        val draft = _draftState.value
        if (!draft.hasAnyInput || draft.isGenerating) return

        val sourceSummary = buildList {
            if (draft.pdfs.isNotEmpty()) add("${draft.pdfs.size} PDF${if (draft.pdfs.size > 1) "s" else ""}")
            if (draft.photos.isNotEmpty()) add("${draft.photos.size} photo${if (draft.photos.size > 1) "s" else ""}")
            if (draft.pastedText.isNotBlank()) add("Chapter notes")
            if (draft.pdfs.isEmpty() && draft.photos.isEmpty() && draft.pastedText.trim().length < 180) {
                val topicDesc = listOf(
                    draft.classOrExamHint.trim(),
                    draft.subjectHint.trim(),
                    draft.chapterTitleHint.trim()
                ).filter { it.isNotBlank() }.joinToString(" · ")
                add(if (topicDesc.isNotBlank()) "Syllabus Search: $topicDesc" else "Syllabus + Web Search")
            }
        }.joinToString(" · ").ifBlank { "Chapter Syllabus" }.take(300)

        viewModelScope.launch {
            _draftState.update {
                it.copy(
                    isGenerating = true,
                    progress = ChapterTestProgress(ChapterTestStage.PREPARING_FILES, 0, 1, 0.05f),
                    error = null
                )
            }
            try {
                val aiResult = geminiRepo.generateChapterTestPaper(
                    cacheDir = cacheDir,
                    chapterTitleHint = draft.chapterTitleHint,
                    subjectHint = draft.subjectHint,
                    classOrExamHint = draft.classOrExamHint,
                    difficulty = draft.difficulty,
                    scoringMode = draft.scoringMode,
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
                        progress = ChapterTestProgress(
                            stage = ChapterTestStage.SAVING_PAPER,
                            currentStep = 1,
                            totalSteps = 1,
                            fraction = 0.94f
                        )
                    )
                }

                val saveRes = firestoreRepo.createTestPaper(
                    sourceSummary = sourceSummary,
                    language = language,
                    difficulty = draft.difficulty,
                    aiResult = aiResult
                )
                saveRes.fold(
                    onSuccess = { newId ->
                        _draftState.update {
                            it.copy(
                                isGenerating = false,
                                progress = ChapterTestProgress(),
                                pdfs = emptyList(),
                                photos = emptyList(),
                                pastedText = "",
                                chapterTitleHint = "",
                                subjectHint = "",
                                classOrExamHint = "",
                                error = null
                            )
                        }
                        _runnerState.value = ChapterTestRunnerState(activeTestId = newId)
                        onTestCreated(newId)
                    },
                    onFailure = { e ->
                        _draftState.update {
                            it.copy(
                                isGenerating = false,
                                progress = ChapterTestProgress(),
                                error = e.localizedMessage ?: "Test generated, but failed to save to cloud."
                            )
                        }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chapter test generation timed out", e)
                _draftState.update {
                    it.copy(
                        isGenerating = false,
                        progress = ChapterTestProgress(),
                        error = AiErrorFormatter.format(e, language)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chapter test generation failed", e)
                _draftState.update {
                    it.copy(
                        isGenerating = false,
                        progress = ChapterTestProgress(),
                        error = AiErrorFormatter.format(e, language, "Could not generate 50-question MCQ test. Please retry.")
                    )
                }
            }
        }
    }

    fun openTestPaper(paper: ChapterTestPaper) {
        if (_runnerState.value.activeTestId == paper.id) return
        _runnerState.value = ChapterTestRunnerState(
            activeTestId = paper.id,
            selectedSection = ChapterTestSection.A,
            mcqFilter = ChapterMcqFilter.ALL,
            mcqAnswers = paper.submittedMcqAnswers,
            textAnswers = paper.submittedTextAnswers,
            expandedHintIds = emptySet(),
            showAnswerKeyPreview = false,
            isGrading = false,
            isResetting = false,
            gradingError = null
        )
    }

    fun selectRunnerSection(section: ChapterTestSection) {
        _runnerState.update { it.copy(selectedSection = section) }
    }

    fun selectMcqFilter(filter: ChapterMcqFilter) {
        _runnerState.update { it.copy(mcqFilter = filter) }
    }

    fun selectMcqOption(questionId: String, optionIndex: Int) {
        _runnerState.update { state ->
            state.copy(
                mcqAnswers = state.mcqAnswers + (questionId to optionIndex),
                gradingError = null
            )
        }
    }

    fun clearMcqOption(questionId: String) {
        _runnerState.update { state ->
            state.copy(
                mcqAnswers = state.mcqAnswers - questionId,
                gradingError = null
            )
        }
    }

    fun updateTextAnswer(questionId: String, text: String) {
        _runnerState.update { state ->
            state.copy(
                textAnswers = state.textAnswers + (questionId to text.take(3000)),
                gradingError = null
            )
        }
    }

    fun toggleHint(questionId: String) {
        _runnerState.update { state ->
            val updated = if (questionId in state.expandedHintIds) {
                state.expandedHintIds - questionId
            } else {
                state.expandedHintIds + questionId
            }
            state.copy(expandedHintIds = updated)
        }
    }

    fun toggleAnswerKeyPreview() {
        _runnerState.update { state ->
            state.copy(showAnswerKeyPreview = !state.showAnswerKeyPreview, gradingError = null)
        }
    }

    fun submitAndGrade(
        paper: ChapterTestPaper,
        language: AppLanguage,
        deepReasoning: Boolean,
        blankNotice: String
    ) {
        val currentRunner = _runnerState.value
        if (currentRunner.isGrading) return

        viewModelScope.launch {
            _runnerState.update { it.copy(isGrading = true, gradingError = null) }
            try {
                val gradingResult = geminiRepo.gradeTestSubmission(
                    paper = paper,
                    mcqAnswers = currentRunner.mcqAnswers,
                    textAnswers = currentRunner.textAnswers,
                    language = language,
                    deepReasoning = deepReasoning,
                    blankAnswerNotice = blankNotice
                )

                val saveRes = firestoreRepo.saveAttemptAndGrades(
                    testId = paper.id,
                    mcqAnswers = currentRunner.mcqAnswers,
                    textAnswers = currentRunner.textAnswers,
                    gradingResult = gradingResult,
                    maxTotalMarks = paper.totalMarks
                )
                saveRes.fold(
                    onSuccess = {
                        _runnerState.update {
                            it.copy(
                                isGrading = false,
                                showAnswerKeyPreview = false,
                                gradingError = null
                            )
                        }
                    },
                    onFailure = { e ->
                        _runnerState.update {
                            it.copy(
                                isGrading = false,
                                gradingError = e.localizedMessage ?: "Failed to save graded results."
                            )
                        }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Test grading timed out", e)
                _runnerState.update {
                    it.copy(
                        isGrading = false,
                        gradingError = AiErrorFormatter.format(e, language)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Test grading failed", e)
                _runnerState.update {
                    it.copy(
                        isGrading = false,
                        gradingError = AiErrorFormatter.format(e, language, "Could not score test answers. Please retry.")
                    )
                }
            }
        }
    }

    fun retakeTest(paper: ChapterTestPaper) {
        if (_runnerState.value.isResetting) return
        viewModelScope.launch {
            _runnerState.update { it.copy(isResetting = true, gradingError = null) }
            val res = firestoreRepo.resetAttempt(paper.id)
            res.fold(
                onSuccess = {
                    _runnerState.value = ChapterTestRunnerState(
                        activeTestId = paper.id,
                        selectedSection = ChapterTestSection.A,
                        mcqFilter = ChapterMcqFilter.ALL,
                        mcqAnswers = emptyMap(),
                        textAnswers = emptyMap(),
                        expandedHintIds = emptySet(),
                        showAnswerKeyPreview = false,
                        isGrading = false,
                        isResetting = false,
                        gradingError = null
                    )
                },
                onFailure = { e ->
                    _runnerState.update {
                        it.copy(
                            isResetting = false,
                            gradingError = e.localizedMessage ?: "Could not reset test attempt."
                        )
                    }
                }
            )
        }
    }

    fun deleteTestPaper(testId: String, deletedMsg: String) {
        viewModelScope.launch {
            val res = firestoreRepo.deleteTestPaper(testId)
            if (res.isSuccess) {
                if (_runnerState.value.activeTestId == testId) {
                    _runnerState.value = ChapterTestRunnerState()
                }
                _snackbarMessage.value = deletedMsg
            } else {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage
                    ?: "Failed to delete test paper."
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
