package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiErrorFormatter
import com.example.data.FirestoreStudyRepository
import com.example.data.GeminiHomeworkRepository
import com.example.model.AppLanguage
import com.example.model.AsyncUiState
import com.example.model.CompetitiveExam
import com.example.model.DoubtQuestionContext
import com.example.model.ExamMockQuestion
import com.example.model.FollowUpMessage
import com.example.model.InputSource
import com.example.model.McqQuestion
import com.example.model.PyqPracticeQuestion
import com.example.model.QuizDifficulty
import com.example.model.QuizSource
import com.example.model.ShortNotes
import com.example.model.SolvedQuestionResult
import com.example.model.StudyItem
import com.example.model.ThemeMode
import com.example.model.UserPreferences
import com.example.util.TutorVoicePlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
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

private const val TAG = "GyanPathViewModel"

data class SolverUiState(
    val pendingBitmap: Bitmap? = null,
    val originalPendingBitmap: Bitmap? = null,
    val isAdjustingCrop: Boolean = false,
    val hasAppliedCropOnce: Boolean = false,
    val pendingSource: InputSource = InputSource.CAMERA,
    val pendingExamLabel: String? = null,
    val pendingExamDescription: String? = null,
    val isSolving: Boolean = false,
    val solveStage: String = "",
    val verifyWithSearch: Boolean = false,
    val solveError: String? = null,
)

data class DetailUiState(
    val isGeneratingNotes: Boolean = false,
    val generatingNotesForItemId: String? = null,
    val notesErrorByItemId: Map<String, String> = emptyMap(),
    val localShortNotesByItemId: Map<String, ShortNotes> = emptyMap(),
    val isGeneratingMcqs: Boolean = false,
    val mcqStage: String = "",
    val mcqGeneratedCount: Int = 0,
    val mcqTargetCount: Int = 0,
    val mcqsError: String? = null,
    val mcqSourcesByItemId: Map<String, List<QuizSource>> = emptyMap(),
    val isReExplaining: Boolean = false,
    val reExplainError: String? = null,
    val isVerifyingWithSearch: Boolean = false,
    val searchVerifyError: String? = null,
    val isSendingFollowUp: Boolean = false,
    val streamingFollowUp: String = "",
    val followUpError: String? = null,
    val followUpHistoryByItem: Map<String, List<FollowUpMessage>> = emptyMap(),
    val lastFailedFollowUpPromptByItem: Map<String, String> = emptyMap(),
) {
    fun notesErrorFor(itemId: String): String? = notesErrorByItemId[itemId]
    fun localNotesFor(itemId: String): ShortNotes? = localShortNotesByItemId[itemId]
}

data class LibraryFilterState(
    val query: String = "",
    val selectedSubject: String? = null,
    val bookmarkedOnly: Boolean = false,
    val examOnly: Boolean = false,
)

data class PyqUiState(
    val isGenerating: Boolean = false,
    val pyqStage: String = "",
    val generatedCount: Int = 0,
    val targetCount: Int = 0,
    val error: String? = null,
    val topic: String = "",
    val examLabel: String = "",
    val questionCount: Int = 10,
    val useWebSearch: Boolean = true,
    val questions: List<PyqPracticeQuestion> = emptyList(),
    val sources: List<QuizSource> = emptyList(),
    val selectedAnswers: Map<Int, Int> = emptyMap(),
)

data class TopicQuizUiState(
    val isGenerating: Boolean = false,
    val stage: String = "",
    val generatedCount: Int = 0,
    val targetCount: Int = 0,
    val error: String? = null,
    val topic: String = "",
    val subject: String = "Auto",
    val difficulty: QuizDifficulty = QuizDifficulty.MEDIUM,
    val useWebSearch: Boolean = true,
    val mcqs: List<McqQuestion> = emptyList(),
    val sources: List<QuizSource> = emptyList(),
    val selectedAnswers: Map<Int, Int> = emptyMap(),
    val submitted: Boolean = false,
)

data class TimedMockUiState(
    val isGenerating: Boolean = false,
    val stage: String = "",
    val generatedCount: Int = 0,
    val targetCount: Int = 0,
    val error: String? = null,
    val exam: CompetitiveExam = CompetitiveExam.JEE,
    val examLabel: String = "JEE",
    val topic: String = "",
    val difficulty: QuizDifficulty = QuizDifficulty.MIXED,
    val useWebSearch: Boolean = true,
    val questions: List<ExamMockQuestion> = emptyList(),
    val sources: List<QuizSource> = emptyList(),
    val selectedAnswers: Map<Int, Int> = emptyMap(),
    val totalSeconds: Int = 0,
    val remainingSeconds: Int = 0,
    val submitted: Boolean = false,
    val timedOut: Boolean = false,
)

data class VoiceAssistantUiState(
    val speechLanguage: AppLanguage = AppLanguage.EN,
    val autoReadReplies: Boolean = true,
    val isPreparingSpeech: Boolean = false,
    val isSpeaking: Boolean = false,
    val activeSpeechId: String? = null,
    val isAssistantOpen: Boolean = false,
    val doubtContext: DoubtQuestionContext? = null,
    val historyByQuestionId: Map<String, List<FollowUpMessage>> = emptyMap(),
    val lastPromptByQuestionId: Map<String, String?> = emptyMap(),
    val isSendingDoubt: Boolean = false,
    val streamingReply: String = "",
    val error: String? = null,
)

class GyanPathViewModel(
    private val userId: String,
    private val studyRepository: FirestoreStudyRepository,
    private val geminiRepository: GeminiHomeworkRepository,
    private val voicePlayer: TutorVoicePlayer,
) : ViewModel() {

    val itemsState: StateFlow<AsyncUiState<List<StudyItem>>> =
        studyRepository.observeStudyItems(userId)
            .map<List<StudyItem>, AsyncUiState<List<StudyItem>>> { AsyncUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(AsyncUiState.Error(error.localizedMessage ?: "Failed to load saved questions."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = AsyncUiState.Loading
            )

    private val _localLanguageOverride = MutableStateFlow<AppLanguage?>(null)
    private val _localThemeOverride = MutableStateFlow<ThemeMode?>(null)
    private val _localExamOverride = MutableStateFlow<Pair<CompetitiveExam, String?>?>(null)

    val preferencesState: StateFlow<UserPreferences> =
        studyRepository.observePreferences(userId)
            .catch { error ->
                if (error is CancellationException) throw error
                emit(UserPreferences(userId = userId))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UserPreferences(userId = userId)
            )

    val activeLanguage: StateFlow<AppLanguage> = combine(preferencesState, _localLanguageOverride) { prefs, override ->
        override ?: prefs.appLanguage()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppLanguage.EN)

    val activeTheme: StateFlow<ThemeMode> = combine(preferencesState, _localThemeOverride) { prefs, override ->
        override ?: prefs.themeModeEnum()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    val activeTargetExam: StateFlow<CompetitiveExam?> = combine(preferencesState, _localExamOverride) { prefs, override ->
        override?.first ?: prefs.targetExamEnum()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val activeCustomExamName: StateFlow<String?> = combine(preferencesState, _localExamOverride) { prefs, override ->
        override?.second ?: prefs.customExamName
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _solverState = MutableStateFlow(SolverUiState())
    val solverState: StateFlow<SolverUiState> = _solverState.asStateFlow()

    private val _detailState = MutableStateFlow(DetailUiState())
    val detailState: StateFlow<DetailUiState> = _detailState.asStateFlow()

    private val _filterState = MutableStateFlow(LibraryFilterState())
    val filterState: StateFlow<LibraryFilterState> = _filterState.asStateFlow()

    private val _pyqState = MutableStateFlow(PyqUiState())
    val pyqState: StateFlow<PyqUiState> = _pyqState.asStateFlow()

    private val _topicQuizState = MutableStateFlow(TopicQuizUiState())
    val topicQuizState: StateFlow<TopicQuizUiState> = _topicQuizState.asStateFlow()

    private val _mockState = MutableStateFlow(TimedMockUiState())
    val mockState: StateFlow<TimedMockUiState> = _mockState.asStateFlow()

    private var mockTimerJob: Job? = null

    private val _deepReasoningMode = MutableStateFlow(false)
    val deepReasoningMode: StateFlow<Boolean> = _deepReasoningMode.asStateFlow()

    private val _voiceState = MutableStateFlow(VoiceAssistantUiState())
    val voiceState: StateFlow<VoiceAssistantUiState> = _voiceState.asStateFlow()

    private var userSelectedSpeechLang = false
    private var speechPrepJob: Job? = null
    private var doubtJob: Job? = null

    init {
        viewModelScope.launch {
            voicePlayer.status.collect { tts ->
                _voiceState.update { cur ->
                    cur.copy(
                        isSpeaking = tts.isSpeaking,
                        activeSpeechId = if (cur.isPreparingSpeech) cur.activeSpeechId else tts.activeSpeechId
                    )
                }
            }
        }
        viewModelScope.launch {
            activeLanguage.collect { appLang ->
                if (!userSelectedSpeechLang) {
                    _voiceState.update { it.copy(speechLanguage = appLang) }
                }
            }
        }
    }

    fun setDeepReasoningMode(enabled: Boolean) {
        _deepReasoningMode.value = enabled
    }

    fun setVerifyWithSearch(enabled: Boolean) {
        _solverState.update { it.copy(verifyWithSearch = enabled) }
    }

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun setLanguage(language: AppLanguage) {
        val currentTheme = activeTheme.value
        val currentExam = activeTargetExam.value?.name
        val currentCustom = activeCustomExamName.value
        _localLanguageOverride.value = language
        viewModelScope.launch {
            val result = studyRepository.savePreferences(language, currentTheme, currentExam, currentCustom)
            if (result.isSuccess) {
                _localLanguageOverride.value = null
            } else {
                _snackbarMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Could not sync language preference."
            }
        }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        val currentLang = activeLanguage.value
        val currentExam = activeTargetExam.value?.name
        val currentCustom = activeCustomExamName.value
        _localThemeOverride.value = themeMode
        viewModelScope.launch {
            val result = studyRepository.savePreferences(currentLang, themeMode, currentExam, currentCustom)
            if (result.isSuccess) {
                _localThemeOverride.value = null
            } else {
                _snackbarMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Could not sync theme preference."
            }
        }
    }

    fun saveTargetExam(exam: CompetitiveExam, customName: String?) {
        val cleanCustom = if (exam == CompetitiveExam.CUSTOM) customName?.trim()?.take(60) else null
        _localExamOverride.value = exam to cleanCustom
        viewModelScope.launch {
            val result = studyRepository.savePreferences(
                language = activeLanguage.value,
                themeMode = activeTheme.value,
                targetExam = exam.name,
                customExamName = cleanCustom
            )
            if (result.isSuccess) {
                _localExamOverride.value = null
            } else {
                _snackbarMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Could not sync target exam."
            }
        }
    }

    // --- Library filters ---
    fun updateSearchQuery(query: String) {
        _filterState.update { it.copy(query = query) }
    }

    fun selectSubjectFilter(subject: String?) {
        _filterState.update { it.copy(selectedSubject = subject) }
    }

    fun setBookmarkedOnly(bookmarkedOnly: Boolean) {
        _filterState.update { it.copy(bookmarkedOnly = bookmarkedOnly) }
    }

    fun setExamOnly(examOnly: Boolean) {
        _filterState.update { it.copy(examOnly = examOnly) }
    }

    // --- Pending image capture / pick ---
    fun setPendingExamContext(examLabel: String?, examDescription: String?) {
        _solverState.update {
            it.copy(
                pendingExamLabel = examLabel,
                pendingExamDescription = examDescription,
                solveError = null
            )
        }
    }

    fun setPendingImage(bitmap: Bitmap, source: InputSource) {
        _solverState.update {
            it.copy(
                pendingBitmap = bitmap,
                originalPendingBitmap = bitmap,
                isAdjustingCrop = true,
                hasAppliedCropOnce = false,
                pendingSource = source,
                solveError = null
            )
        }
    }

    fun applyAdjustedBitmap(adjusted: Bitmap) {
        _solverState.update {
            it.copy(
                pendingBitmap = adjusted,
                isAdjustingCrop = false,
                hasAppliedCropOnce = true,
                solveError = null
            )
        }
    }

    fun openCropAdjust() {
        _solverState.update {
            if (it.originalPendingBitmap != null || it.pendingBitmap != null) {
                it.copy(
                    originalPendingBitmap = it.originalPendingBitmap ?: it.pendingBitmap,
                    isAdjustingCrop = true,
                    solveError = null
                )
            } else {
                it
            }
        }
    }

    fun cancelCropAdjust() {
        val current = _solverState.value
        if (current.hasAppliedCropOnce && current.pendingBitmap != null) {
            _solverState.update { it.copy(isAdjustingCrop = false, solveError = null) }
        } else {
            clearPendingImage()
        }
    }

    fun clearPendingImage() {
        _solverState.update {
            it.copy(
                pendingBitmap = null,
                originalPendingBitmap = null,
                isAdjustingCrop = false,
                hasAppliedCropOnce = false,
                solveError = null
            )
        }
    }

    fun clearSolveError() {
        _solverState.update { it.copy(solveError = null) }
    }

    fun solvePendingImage(
        hint: String,
        language: AppLanguage,
        onSolved: (String) -> Unit
    ) {
        val state = _solverState.value
        val bitmap = state.pendingBitmap ?: return
        val source = state.pendingSource
        val examLabel = state.pendingExamLabel
        val examDesc = state.pendingExamDescription
        viewModelScope.launch {
            _solverState.update { it.copy(isSolving = true, solveStage = "READING_IMAGE", solveError = null) }
            try {
                val deep = _deepReasoningMode.value
                val useSearch = state.verifyWithSearch
                val stageCallback: (String) -> Unit = { st ->
                    _solverState.update { it.copy(solveStage = st) }
                }
                val solved = if (!examLabel.isNullOrBlank() && !examDesc.isNullOrBlank()) {
                    geminiRepository.solveCompetitiveDoubt(
                        bitmap = bitmap,
                        hint = hint.takeIf { it.isNotBlank() },
                        examName = examLabel,
                        examDescription = examDesc,
                        language = language,
                        deepReasoning = deep,
                        verifyWithSearch = useSearch,
                        onStage = stageCallback
                    )
                } else {
                    geminiRepository.solveQuestion(
                        bitmap = bitmap,
                        hint = hint.takeIf { it.isNotBlank() },
                        language = language,
                        deepReasoning = deep,
                        verifyWithSearch = useSearch,
                        onStage = stageCallback
                    )
                }
                val saveResult = studyRepository.createStudyItem(
                    solved = solved,
                    inputSource = source,
                    language = language,
                    examTrack = examLabel
                )
                saveResult.fold(
                    onSuccess = { newId ->
                        _solverState.update {
                            it.copy(
                                isSolving = false,
                                solveStage = "",
                                pendingBitmap = null,
                                originalPendingBitmap = null,
                                isAdjustingCrop = false,
                                hasAppliedCropOnce = false,
                                pendingExamLabel = null,
                                pendingExamDescription = null,
                                solveError = null
                            )
                        }
                        onSolved(newId)
                        triggerAutoShortNotes(
                            itemId = newId,
                            solved = solved,
                            language = language,
                            examTrack = examLabel
                        )
                    },
                    onFailure = { e ->
                        _solverState.update {
                            it.copy(
                                isSolving = false,
                                solveStage = "",
                                solveError = e.localizedMessage ?: "Solved, but failed to save to cloud."
                            )
                        }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Image solve timed out after fallback", e)
                _solverState.update {
                    it.copy(
                        isSolving = false,
                        solveStage = "",
                        solveError = AiErrorFormatter.format(e, language)
                    )
                }
            } catch (e: CancellationException) {
                _solverState.update { it.copy(isSolving = false, solveStage = "") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image solve failed", e)
                _solverState.update {
                    it.copy(
                        isSolving = false,
                        solveStage = "",
                        solveError = AiErrorFormatter.format(e, language, "Failed to solve question.")
                    )
                }
            }
        }
    }

    fun solveTypedQuestion(
        questionText: String,
        subjectHint: String?,
        language: AppLanguage,
        examLabel: String? = null,
        examDescription: String? = null,
        onSolved: (String) -> Unit
    ) {
        if (questionText.isBlank()) return
        viewModelScope.launch {
            _solverState.update { it.copy(isSolving = true, solveStage = "VERIFYING_STEPS", solveError = null) }
            try {
                val deep = _deepReasoningMode.value
                val useSearch = _solverState.value.verifyWithSearch
                val stageCallback: (String) -> Unit = { st ->
                    _solverState.update { it.copy(solveStage = st) }
                }
                val solved = if (!examLabel.isNullOrBlank() && !examDescription.isNullOrBlank()) {
                    geminiRepository.solveCompetitiveDoubt(
                        typedQuestion = questionText.trim(),
                        preferredSubject = subjectHint,
                        examName = examLabel,
                        examDescription = examDescription,
                        language = language,
                        deepReasoning = deep,
                        verifyWithSearch = useSearch,
                        onStage = stageCallback
                    )
                } else {
                    geminiRepository.solveQuestion(
                        typedQuestion = questionText.trim(),
                        preferredSubject = subjectHint,
                        language = language,
                        deepReasoning = deep,
                        verifyWithSearch = useSearch,
                        onStage = stageCallback
                    )
                }
                val saveResult = studyRepository.createStudyItem(
                    solved = solved,
                    inputSource = InputSource.TEXT,
                    language = language,
                    examTrack = examLabel
                )
                saveResult.fold(
                    onSuccess = { newId ->
                        _solverState.update {
                            it.copy(
                                isSolving = false,
                                solveStage = "",
                                pendingExamLabel = null,
                                pendingExamDescription = null,
                                solveError = null
                            )
                        }
                        onSolved(newId)
                        triggerAutoShortNotes(
                            itemId = newId,
                            solved = solved,
                            language = language,
                            examTrack = examLabel
                        )
                    },
                    onFailure = { e ->
                        _solverState.update {
                            it.copy(
                                isSolving = false,
                                solveStage = "",
                                solveError = e.localizedMessage ?: "Solved, but failed to save to cloud."
                            )
                        }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Typed solve timed out after fallback", e)
                _solverState.update {
                    it.copy(
                        isSolving = false,
                        solveStage = "",
                        solveError = AiErrorFormatter.format(e, language)
                    )
                }
            } catch (e: CancellationException) {
                _solverState.update { it.copy(isSolving = false, solveStage = "") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Typed solve failed", e)
                _solverState.update {
                    it.copy(
                        isSolving = false,
                        solveStage = "",
                        solveError = AiErrorFormatter.format(e, language, "Failed to solve question.")
                    )
                }
            }
        }
    }

    // --- Detail workspace actions ---
    fun toggleBookmark(item: StudyItem, savedMsg: String, removedMsg: String) {
        val next = !item.bookmarked
        viewModelScope.launch {
            val res = studyRepository.toggleBookmark(item.id, next)
            res.fold(
                onSuccess = { _snackbarMessage.value = if (next) savedMsg else removedMsg },
                onFailure = { e ->
                    _snackbarMessage.value = e.localizedMessage ?: "Failed to update bookmark."
                }
            )
        }
    }

    fun deleteItem(itemId: String, deletedMsg: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val res = studyRepository.deleteStudyItem(itemId)
            res.fold(
                onSuccess = {
                    _snackbarMessage.value = deletedMsg
                    onDeleted()
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.localizedMessage ?: "Failed to delete item."
                }
            )
        }
    }

    private fun triggerAutoShortNotes(
        itemId: String,
        solved: SolvedQuestionResult,
        language: AppLanguage,
        examTrack: String?
    ) {
        val seedItem = StudyItem(
            id = itemId,
            userId = userId,
            questionText = solved.questionText,
            subject = solved.subject,
            language = language.name,
            difficulty = solved.difficulty.name,
            finalAnswer = solved.finalAnswer,
            steps = solved.steps,
            keyConcept = solved.keyConcept,
            examTrack = examTrack
        )
        generateShortNotes(seedItem)
    }

    fun generateShortNotes(item: StudyItem) {
        val current = _detailState.value
        if (current.isGeneratingNotes && current.generatingNotesForItemId == item.id) return
        viewModelScope.launch {
            _detailState.update {
                it.copy(
                    isGeneratingNotes = true,
                    generatingNotesForItemId = item.id,
                    notesErrorByItemId = it.notesErrorByItemId - item.id
                )
            }
            try {
                val notes = geminiRepository.generateShortNotes(
                    item = item,
                    language = item.appLanguage(),
                    deepReasoning = _deepReasoningMode.value
                )
                _detailState.update { state ->
                    state.copy(
                        localShortNotesByItemId = state.localShortNotesByItemId + (item.id to notes),
                        notesErrorByItemId = state.notesErrorByItemId - item.id,
                        isGeneratingNotes = if (state.generatingNotesForItemId == item.id) false else state.isGeneratingNotes,
                        generatingNotesForItemId = if (state.generatingNotesForItemId == item.id) null else state.generatingNotesForItemId
                    )
                }

                var saveRes = studyRepository.saveShortNotes(item.id, notes)
                if (saveRes.isFailure) {
                    delay(450L)
                    saveRes = studyRepository.saveShortNotes(item.id, notes)
                }
                saveRes.onFailure { e ->
                    Log.w(TAG, "Cloud save for short notes deferred/failed; showing in-memory notes", e)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Short notes timed out", e)
                _detailState.update {
                    if (it.generatingNotesForItemId == item.id) {
                        it.copy(
                            isGeneratingNotes = false,
                            generatingNotesForItemId = null,
                            notesErrorByItemId = it.notesErrorByItemId + (item.id to AiErrorFormatter.format(e, item.appLanguage()))
                        )
                    } else it
                }
            } catch (e: CancellationException) {
                _detailState.update {
                    if (it.generatingNotesForItemId == item.id) {
                        it.copy(isGeneratingNotes = false, generatingNotesForItemId = null)
                    } else it
                }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Short notes failed", e)
                _detailState.update {
                    if (it.generatingNotesForItemId == item.id) {
                        it.copy(
                            isGeneratingNotes = false,
                            generatingNotesForItemId = null,
                            notesErrorByItemId = it.notesErrorByItemId + (item.id to AiErrorFormatter.format(e, item.appLanguage(), "Failed to generate notes."))
                        )
                    } else it
                }
            }
        }
    }

    fun generateMcqs(
        item: StudyItem,
        count: Int = 5,
        difficulty: QuizDifficulty = QuizDifficulty.MEDIUM,
        useWebSearch: Boolean = false
    ) {
        if (_detailState.value.isGeneratingMcqs) return
        val safeCount = count.coerceIn(1, 50)
        viewModelScope.launch {
            _detailState.update {
                it.copy(
                    isGeneratingMcqs = true,
                    mcqStage = if (useWebSearch) "SEARCHING" else "GENERATING",
                    mcqGeneratedCount = 0,
                    mcqTargetCount = safeCount,
                    mcqsError = null
                )
            }
            try {
                val result = geminiRepository.generateMcqs(
                    item = item,
                    language = item.appLanguage(),
                    count = safeCount,
                    difficulty = difficulty,
                    useWebSearch = useWebSearch,
                    deepReasoning = _deepReasoningMode.value,
                    onStage = { stage ->
                        _detailState.update { it.copy(mcqStage = stage) }
                    },
                    onProgress = { generated, total ->
                        _detailState.update {
                            it.copy(mcqGeneratedCount = generated, mcqTargetCount = total)
                        }
                    }
                )
                val saveRes = studyRepository.saveMcqs(item.id, result.mcqs)
                saveRes.onFailure { e ->
                    _detailState.update {
                        it.copy(mcqsError = e.localizedMessage ?: "Failed to save MCQs.")
                    }
                }
                _detailState.update { state ->
                    state.copy(
                        isGeneratingMcqs = false,
                        mcqStage = "",
                        mcqGeneratedCount = 0,
                        mcqTargetCount = 0,
                        mcqSourcesByItemId = state.mcqSourcesByItemId + (item.id to result.sources)
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "MCQ generation timed out", e)
                _detailState.update {
                    it.copy(
                        isGeneratingMcqs = false,
                        mcqStage = "",
                        mcqGeneratedCount = 0,
                        mcqTargetCount = 0,
                        mcqsError = AiErrorFormatter.format(e, item.appLanguage())
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "MCQ generation failed", e)
                _detailState.update {
                    it.copy(
                        isGeneratingMcqs = false,
                        mcqStage = "",
                        mcqGeneratedCount = 0,
                        mcqTargetCount = 0,
                        mcqsError = AiErrorFormatter.format(e, item.appLanguage(), "Failed to generate MCQs.")
                    )
                }
            }
        }
    }

    fun recordQuizScore(itemId: String, score: Int, total: Int) {
        viewModelScope.launch {
            val res = studyRepository.saveQuizScore(itemId, score, total)
            res.onFailure { e ->
                _snackbarMessage.value = e.localizedMessage ?: "Could not save quiz score."
            }
        }
    }

    fun reExplainInLanguage(item: StudyItem, targetLanguage: AppLanguage) {
        if (item.appLanguage() == targetLanguage || _detailState.value.isReExplaining) return
        viewModelScope.launch {
            _detailState.update { it.copy(isReExplaining = true, reExplainError = null) }
            try {
                val deep = _deepReasoningMode.value
                val solved = if (item.isCompetitive()) {
                    val label = item.examTrack!!
                    val matchedExam = activeTargetExam.value?.takeIf {
                        it.displayLabel(activeCustomExamName.value).equals(label, ignoreCase = true) ||
                            it.shortName.equals(label, ignoreCase = true) ||
                            it.name.equals(label, ignoreCase = true)
                    } ?: CompetitiveExam.entries.firstOrNull {
                        it.shortName.equals(label, ignoreCase = true) || it.name.equals(label, ignoreCase = true)
                    }
                    val fullDesc = matchedExam?.promptDescription(activeCustomExamName.value) ?: label
                    geminiRepository.solveCompetitiveDoubt(
                        typedQuestion = item.questionText,
                        preferredSubject = item.subject,
                        examName = label,
                        examDescription = fullDesc,
                        language = targetLanguage,
                        deepReasoning = deep
                    )
                } else {
                    geminiRepository.solveQuestion(
                        typedQuestion = item.questionText,
                        preferredSubject = item.subject,
                        language = targetLanguage,
                        deepReasoning = deep
                    )
                }
                val res = studyRepository.updateReExplainedItem(item.id, solved, targetLanguage)
                res.fold(
                    onSuccess = {
                        _detailState.update {
                            it.copy(
                                isReExplaining = false,
                                localShortNotesByItemId = it.localShortNotesByItemId - item.id,
                                notesErrorByItemId = it.notesErrorByItemId - item.id
                            )
                        }
                        triggerAutoShortNotes(
                            itemId = item.id,
                            solved = solved,
                            language = targetLanguage,
                            examTrack = item.examTrack
                        )
                    },
                    onFailure = { e ->
                        _detailState.update {
                            it.copy(
                                isReExplaining = false,
                                reExplainError = e.localizedMessage ?: "Could not update language."
                            )
                        }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Re-explain timed out", e)
                _detailState.update {
                    it.copy(isReExplaining = false, reExplainError = AiErrorFormatter.format(e, targetLanguage))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Re-explain failed", e)
                _detailState.update {
                    it.copy(isReExplaining = false, reExplainError = AiErrorFormatter.format(e, targetLanguage, "Could not translate solution."))
                }
            }
        }
    }

    // --- PYQ-Style Interactive MCQ Practice (5–50 + Web Search) ---
    fun generatePyqPractice(
        exam: CompetitiveExam,
        customName: String?,
        topic: String,
        difficultyFilter: String,
        questionCount: Int = 10,
        useWebSearch: Boolean = true,
        language: AppLanguage
    ) {
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() || _pyqState.value.isGenerating) return
        val safeCount = questionCount.coerceIn(5, 50)
        val label = exam.displayLabel(customName)
        viewModelScope.launch {
            _pyqState.update {
                it.copy(
                    isGenerating = true,
                    pyqStage = if (useWebSearch) "SEARCHING" else "GENERATING",
                    generatedCount = 0,
                    targetCount = safeCount,
                    error = null,
                    topic = cleanTopic,
                    examLabel = label,
                    questionCount = safeCount,
                    useWebSearch = useWebSearch,
                    selectedAnswers = emptyMap(),
                    sources = emptyList()
                )
            }
            try {
                val result = geminiRepository.generatePyqPractice(
                    examName = label,
                    examDescription = exam.promptDescription(customName),
                    topic = cleanTopic,
                    questionCount = safeCount,
                    difficultyFilter = difficultyFilter,
                    useWebSearch = useWebSearch,
                    language = language,
                    deepReasoning = _deepReasoningMode.value,
                    onStage = { st -> _pyqState.update { it.copy(pyqStage = st) } },
                    onProgress = { gen, total ->
                        _pyqState.update { it.copy(generatedCount = gen, targetCount = total) }
                    }
                )
                _pyqState.update {
                    it.copy(
                        isGenerating = false,
                        pyqStage = "",
                        generatedCount = 0,
                        targetCount = 0,
                        questions = result.questions,
                        sources = result.sources,
                        selectedAnswers = emptyMap(),
                        error = null
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "PYQ generation timed out", e)
                _pyqState.update {
                    it.copy(
                        isGenerating = false,
                        pyqStage = "",
                        generatedCount = 0,
                        targetCount = 0,
                        error = AiErrorFormatter.format(e, language)
                    )
                }
            } catch (e: CancellationException) {
                _pyqState.update { it.copy(isGenerating = false, pyqStage = "", generatedCount = 0, targetCount = 0) }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "PYQ generation failed", e)
                _pyqState.update {
                    it.copy(
                        isGenerating = false,
                        pyqStage = "",
                        generatedCount = 0,
                        targetCount = 0,
                        error = AiErrorFormatter.format(e, language, "Failed to generate PYQ MCQs.")
                    )
                }
            }
        }
    }

    fun selectPyqOption(questionIndex: Int, optionIndex: Int) {
        _pyqState.update { state ->
            state.copy(selectedAnswers = state.selectedAnswers + (questionIndex to optionIndex))
        }
    }

    fun clearPyqOption(questionIndex: Int) {
        _pyqState.update { state ->
            state.copy(selectedAnswers = state.selectedAnswers - questionIndex)
        }
    }

    fun resetPyqAnswers() {
        _pyqState.update { it.copy(selectedAnswers = emptyMap()) }
    }

    fun savePyqToLibrary(pyq: PyqPracticeQuestion, examLabel: String, savedMsg: String) {
        if (pyq.savedToLibrary) return
        viewModelScope.launch {
            val resolvedKeyConcept = pyq.explanation.ifBlank { "${pyq.yearTag} — ${pyq.topic}" }
            val solved = SolvedQuestionResult(
                questionText = pyq.questionText,
                subject = pyq.topic.ifBlank { examLabel },
                difficulty = pyq.difficulty,
                finalAnswer = pyq.finalAnswer,
                steps = pyq.steps,
                keyConcept = resolvedKeyConcept,
                shortcutMethod = pyq.shortcutMethod.takeIf { it.isNotBlank() },
                commonTraps = pyq.commonTrap.takeIf { it.isNotBlank() }?.let { listOf(it) },
                verificationNote = pyq.verificationNote.takeIf { it.isNotBlank() }
            )
            val res = studyRepository.createStudyItem(
                solved = solved,
                inputSource = InputSource.TEXT,
                language = activeLanguage.value,
                examTrack = examLabel
            )
            res.fold(
                onSuccess = {
                    _pyqState.update { state ->
                        state.copy(
                            questions = state.questions.map {
                                if (it.id == pyq.id) it.copy(savedToLibrary = true) else it
                            }
                        )
                    }
                    _snackbarMessage.value = savedMsg
                },
                onFailure = { e ->
                    _snackbarMessage.value = e.localizedMessage ?: "Failed to save question."
                }
            )
        }
    }

    // --- Standalone Topic / Chapter Quiz Generator ---
    fun generateTopicQuiz(
        topic: String,
        subject: String,
        difficulty: QuizDifficulty,
        count: Int,
        useWebSearch: Boolean,
        language: AppLanguage
    ) {
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() || _topicQuizState.value.isGenerating) return
        val safeCount = count.coerceIn(1, 50)
        viewModelScope.launch {
            _topicQuizState.update {
                it.copy(
                    isGenerating = true,
                    stage = if (useWebSearch) "SEARCHING" else "GENERATING",
                    generatedCount = 0,
                    targetCount = safeCount,
                    error = null,
                    topic = cleanTopic,
                    subject = subject,
                    difficulty = difficulty,
                    useWebSearch = useWebSearch
                )
            }
            try {
                val result = geminiRepository.generateTopicQuiz(
                    topic = cleanTopic,
                    subjectHint = subject,
                    difficulty = difficulty,
                    count = safeCount,
                    language = language,
                    useWebSearch = useWebSearch,
                    deepReasoning = _deepReasoningMode.value,
                    onStage = { stage ->
                        _topicQuizState.update { it.copy(stage = stage) }
                    },
                    onProgress = { generated, total ->
                        _topicQuizState.update {
                            it.copy(generatedCount = generated, targetCount = total)
                        }
                    }
                )
                _topicQuizState.update {
                    it.copy(
                        isGenerating = false,
                        stage = "",
                        generatedCount = 0,
                        targetCount = 0,
                        error = null,
                        mcqs = result.mcqs,
                        sources = result.sources,
                        selectedAnswers = emptyMap(),
                        submitted = false
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Topic quiz timed out", e)
                _topicQuizState.update {
                    it.copy(
                        isGenerating = false,
                        stage = "",
                        error = AiErrorFormatter.format(e, language)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Topic quiz failed", e)
                _topicQuizState.update {
                    it.copy(
                        isGenerating = false,
                        stage = "",
                        error = AiErrorFormatter.format(e, language, "Failed to generate topic quiz.")
                    )
                }
            }
        }
    }

    fun selectTopicQuizOption(questionIndex: Int, optionIndex: Int) {
        _topicQuizState.update { state ->
            if (state.selectedAnswers.containsKey(questionIndex)) state
            else {
                val updated = state.selectedAnswers + (questionIndex to optionIndex)
                val allDone = state.mcqs.isNotEmpty() && updated.size == state.mcqs.size
                state.copy(selectedAnswers = updated, submitted = allDone)
            }
        }
    }

    fun retakeTopicQuiz() {
        _topicQuizState.update {
            it.copy(selectedAnswers = emptyMap(), submitted = false)
        }
    }

    fun resetTopicQuiz() {
        _topicQuizState.update {
            it.copy(
                isGenerating = false,
                stage = "",
                generatedCount = 0,
                targetCount = 0,
                error = null,
                mcqs = emptyList(),
                sources = emptyList(),
                selectedAnswers = emptyMap(),
                submitted = false
            )
        }
    }

    // --- Timed Mock MCQ Quiz ---
    fun startTimedMockQuiz(
        exam: CompetitiveExam,
        customName: String?,
        topic: String,
        questionCount: Int,
        difficulty: QuizDifficulty = QuizDifficulty.MIXED,
        useWebSearch: Boolean = true,
        language: AppLanguage
    ) {
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() || _mockState.value.isGenerating) return
        val safeCount = questionCount.coerceIn(5, 50)
        val label = exam.displayLabel(customName)
        mockTimerJob?.cancel()

        viewModelScope.launch {
            _mockState.value = TimedMockUiState(
                isGenerating = true,
                stage = if (useWebSearch) "SEARCHING" else "GENERATING",
                generatedCount = 0,
                targetCount = safeCount,
                exam = exam,
                examLabel = label,
                topic = cleanTopic,
                difficulty = difficulty,
                useWebSearch = useWebSearch
            )
            try {
                val result = geminiRepository.generateExamMockQuiz(
                    examName = label,
                    examDescription = exam.promptDescription(customName),
                    topic = cleanTopic,
                    questionCount = safeCount,
                    difficulty = difficulty,
                    useWebSearch = useWebSearch,
                    language = language,
                    deepReasoning = _deepReasoningMode.value,
                    onStage = { stage ->
                        _mockState.update { it.copy(stage = stage) }
                    },
                    onProgress = { generated, total ->
                        _mockState.update {
                            it.copy(generatedCount = generated, targetCount = total)
                        }
                    }
                )
                val totalSec = result.questions.size * exam.secondsPerQuestion
                _mockState.value = TimedMockUiState(
                    isGenerating = false,
                    stage = "",
                    generatedCount = 0,
                    targetCount = 0,
                    exam = exam,
                    examLabel = label,
                    topic = cleanTopic,
                    difficulty = difficulty,
                    useWebSearch = useWebSearch,
                    questions = result.questions,
                    sources = result.sources,
                    selectedAnswers = emptyMap(),
                    totalSeconds = totalSec,
                    remainingSeconds = totalSec,
                    submitted = false,
                    timedOut = false
                )
                startMockCountdown()
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Mock quiz timed out", e)
                _mockState.update { it.copy(isGenerating = false, stage = "", error = AiErrorFormatter.format(e, language)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Mock quiz failed", e)
                _mockState.update {
                    it.copy(isGenerating = false, stage = "", error = AiErrorFormatter.format(e, language, "Failed to generate mock quiz."))
                }
            }
        }
    }

    private fun startMockCountdown() {
        mockTimerJob?.cancel()
        mockTimerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val cur = _mockState.value
                if (cur.submitted || cur.questions.isEmpty()) break
                val next = (cur.remainingSeconds - 1).coerceAtLeast(0)
                if (next == 0) {
                    _mockState.update { it.copy(remainingSeconds = 0, submitted = true, timedOut = true) }
                    break
                } else {
                    _mockState.update { it.copy(remainingSeconds = next) }
                }
            }
        }
    }

    fun selectMockOption(questionIndex: Int, optionIndex: Int) {
        if (_mockState.value.submitted) return
        _mockState.update { state ->
            state.copy(selectedAnswers = state.selectedAnswers + (questionIndex to optionIndex))
        }
    }

    fun clearMockOption(questionIndex: Int) {
        if (_mockState.value.submitted) return
        _mockState.update { state ->
            state.copy(selectedAnswers = state.selectedAnswers - questionIndex)
        }
    }

    fun submitMockQuiz() {
        mockTimerJob?.cancel()
        _mockState.update { it.copy(submitted = true, timedOut = false) }
    }

    fun resetMockQuiz() {
        mockTimerJob?.cancel()
        _mockState.value = TimedMockUiState()
    }

    override fun onCleared() {
        mockTimerJob?.cancel()
        speechPrepJob?.cancel()
        doubtJob?.cancel()
        voicePlayer.shutdown()
        super.onCleared()
    }

    // --- Multilingual Voice Read-Aloud & Interactive Doubt Assistant ---
    fun setSpeechLanguage(language: AppLanguage) {
        userSelectedSpeechLang = true
        _voiceState.update { it.copy(speechLanguage = language) }
    }

    fun toggleAutoReadReplies(enabled: Boolean) {
        _voiceState.update { it.copy(autoReadReplies = enabled) }
        if (!enabled) {
            stopVoicePlayback()
        }
    }

    fun stopVoicePlayback() {
        speechPrepJob?.cancel()
        speechPrepJob = null
        voicePlayer.stop()
        _voiceState.update { it.copy(isPreparingSpeech = false, isSpeaking = false, activeSpeechId = null) }
    }

    fun speakOrToggleContent(
        speechId: String,
        rawText: String,
        contentLanguage: AppLanguage,
        targetLanguage: AppLanguage = _voiceState.value.speechLanguage
    ) {
        val current = _voiceState.value
        if (current.activeSpeechId == speechId && (current.isSpeaking || current.isPreparingSpeech)) {
            stopVoicePlayback()
            return
        }
        if (rawText.isBlank()) return

        speechPrepJob?.cancel()
        voicePlayer.stop()

        if (contentLanguage == targetLanguage) {
            _voiceState.update { it.copy(isPreparingSpeech = false) }
            val err = voicePlayer.speak(speechId, rawText, targetLanguage)
            if (err != null) _snackbarMessage.value = err
            return
        }

        speechPrepJob = viewModelScope.launch {
            _voiceState.update { it.copy(isPreparingSpeech = true, activeSpeechId = speechId) }
            try {
                val spokenScript = geminiRepository.explainForSpeechInLanguage(
                    rawContent = rawText,
                    targetLanguage = targetLanguage,
                    deepReasoning = _deepReasoningMode.value
                )
                _voiceState.update { it.copy(isPreparingSpeech = false) }
                val err = voicePlayer.speak(speechId, spokenScript, targetLanguage)
                if (err != null) _snackbarMessage.value = err
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Speech translation timed out", e)
                _voiceState.update { it.copy(isPreparingSpeech = false, activeSpeechId = null) }
                _snackbarMessage.value = AiErrorFormatter.format(e, targetLanguage)
            } catch (e: CancellationException) {
                _voiceState.update { it.copy(isPreparingSpeech = false, activeSpeechId = null) }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Speech translation failed", e)
                _voiceState.update { it.copy(isPreparingSpeech = false, activeSpeechId = null) }
                _snackbarMessage.value = AiErrorFormatter.format(e, targetLanguage, "Could not prepare voice explanation.")
            }
        }
    }

    fun openQuizDoubtAssistant(context: DoubtQuestionContext) {
        val existingHistory = _voiceState.value.historyByQuestionId[context.id].orEmpty()
        _voiceState.update {
            it.copy(
                isAssistantOpen = true,
                doubtContext = context,
                streamingReply = "",
                error = null
            )
        }
        if (existingHistory.isEmpty()) {
            sendQuizDoubt(userPrompt = null)
        } else if (_voiceState.value.autoReadReplies) {
            val lastAi = existingHistory.lastOrNull { !it.isUser }
            if (lastAi != null) {
                val lang = _voiceState.value.speechLanguage
                val err = voicePlayer.speak("doubt_msg_${context.id}_${existingHistory.lastIndex}", lastAi.text, lang)
                if (err != null) _snackbarMessage.value = err
            }
        }
    }

    fun dismissQuizDoubtAssistant() {
        doubtJob?.cancel()
        stopVoicePlayback()
        _voiceState.update {
            it.copy(
                isAssistantOpen = false,
                isSendingDoubt = false,
                streamingReply = "",
                error = null
            )
        }
    }

    fun sendQuizDoubt(userPrompt: String?) {
        val curState = _voiceState.value
        val ctx = curState.doubtContext ?: return
        if (curState.isSendingDoubt) return

        val explicitPrompt = userPrompt?.trim()?.takeIf { it.isNotEmpty() }
        val activePrompt = explicitPrompt ?: if (curState.error != null) {
            curState.lastPromptByQuestionId[ctx.id]
        } else {
            null
        }

        val existing = curState.historyByQuestionId[ctx.id].orEmpty()
        // Drop any dangling un-answered user turn before invoking Gemini so turns strictly alternate.
        val sanitizedHistory = existing.dropLastWhile { it.isUser }
        val withUser = if (activePrompt != null) {
            sanitizedHistory + FollowUpMessage(isUser = true, text = activePrompt)
        } else {
            sanitizedHistory
        }

        val targetLang = curState.speechLanguage
        _voiceState.update { state ->
            state.copy(
                isSendingDoubt = true,
                streamingReply = "",
                error = null,
                historyByQuestionId = state.historyByQuestionId + (ctx.id to withUser),
                lastPromptByQuestionId = state.lastPromptByQuestionId + (ctx.id to activePrompt)
            )
        }

        doubtJob?.cancel()
        doubtJob = viewModelScope.launch {
            try {
                val reply = geminiRepository.answerQuizDoubtStream(
                    doubtContext = ctx,
                    history = sanitizedHistory,
                    userPrompt = activePrompt,
                    targetLanguage = targetLang,
                    deepReasoning = _deepReasoningMode.value,
                    onPartialUpdate = { partial ->
                        _voiceState.update { it.copy(streamingReply = partial) }
                    }
                )
                val finalHistory = withUser + FollowUpMessage(isUser = false, text = reply)
                _voiceState.update { state ->
                    state.copy(
                        isSendingDoubt = false,
                        streamingReply = "",
                        historyByQuestionId = state.historyByQuestionId + (ctx.id to finalHistory)
                    )
                }
                if (_voiceState.value.autoReadReplies && _voiceState.value.isAssistantOpen) {
                    val err = voicePlayer.speak(
                        speechId = "doubt_msg_${ctx.id}_${finalHistory.lastIndex}",
                        rawText = reply,
                        language = targetLang
                    )
                    if (err != null) _snackbarMessage.value = err
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Quiz doubt assistant timed out", e)
                _voiceState.update {
                    it.copy(
                        isSendingDoubt = false,
                        streamingReply = "",
                        error = AiErrorFormatter.format(e, targetLang)
                    )
                }
            } catch (e: CancellationException) {
                _voiceState.update { it.copy(isSendingDoubt = false, streamingReply = "") }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Quiz doubt assistant failed", e)
                _voiceState.update {
                    it.copy(
                        isSendingDoubt = false,
                        streamingReply = "",
                        error = AiErrorFormatter.format(e, targetLang, "Failed to explain doubt.")
                    )
                }
            }
        }
    }

    fun sendFollowUp(
        item: StudyItem,
        prompt: String,
        targetLanguage: AppLanguage = _voiceState.value.speechLanguage
    ) {
        val clean = prompt.trim()
        if (clean.isBlank() || _detailState.value.isSendingFollowUp) return
        val currentHistory = _detailState.value.followUpHistoryByItem[item.id].orEmpty()
        // Drop any dangling un-answered user turn before sending so turns strictly alternate user/model.
        val sanitizedHistory = currentHistory.dropLastWhile { it.isUser }
        val withUser = sanitizedHistory + FollowUpMessage(isUser = true, text = clean)

        _detailState.update { state ->
            state.copy(
                isSendingFollowUp = true,
                streamingFollowUp = "",
                followUpError = null,
                followUpHistoryByItem = state.followUpHistoryByItem + (item.id to withUser),
                lastFailedFollowUpPromptByItem = state.lastFailedFollowUpPromptByItem - item.id
            )
        }

        viewModelScope.launch {
            try {
                val reply = geminiRepository.askFollowUpStream(
                    item = item,
                    history = sanitizedHistory,
                    userQuestion = clean,
                    language = targetLanguage,
                    deepReasoning = _deepReasoningMode.value,
                    onPartialUpdate = { partial ->
                        _detailState.update { it.copy(streamingFollowUp = partial) }
                    }
                )
                val updated = withUser + FollowUpMessage(isUser = false, text = reply)
                _detailState.update { state ->
                    state.copy(
                        isSendingFollowUp = false,
                        streamingFollowUp = "",
                        followUpHistoryByItem = state.followUpHistoryByItem + (item.id to updated),
                        lastFailedFollowUpPromptByItem = state.lastFailedFollowUpPromptByItem - item.id
                    )
                }
                if (_voiceState.value.autoReadReplies) {
                    val err = voicePlayer.speak(
                        speechId = "followup_${item.id}_${updated.lastIndex}",
                        rawText = reply,
                        language = targetLanguage
                    )
                    if (err != null) _snackbarMessage.value = err
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Follow-up timed out", e)
                _detailState.update {
                    it.copy(
                        isSendingFollowUp = false,
                        streamingFollowUp = "",
                        followUpError = AiErrorFormatter.format(e, targetLanguage),
                        lastFailedFollowUpPromptByItem = it.lastFailedFollowUpPromptByItem + (item.id to clean)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Follow-up failed", e)
                _detailState.update {
                    it.copy(
                        isSendingFollowUp = false,
                        streamingFollowUp = "",
                        followUpError = AiErrorFormatter.format(e, targetLanguage, "Failed to answer follow-up."),
                        lastFailedFollowUpPromptByItem = it.lastFailedFollowUpPromptByItem + (item.id to clean)
                    )
                }
            }
        }
    }

    fun retryLastFollowUp(
        item: StudyItem,
        targetLanguage: AppLanguage = _voiceState.value.speechLanguage
    ) {
        val lastPrompt = _detailState.value.lastFailedFollowUpPromptByItem[item.id]
            ?: _detailState.value.followUpHistoryByItem[item.id]?.lastOrNull { it.isUser }?.text
        if (!lastPrompt.isNullOrBlank()) {
            sendFollowUp(item, lastPrompt, targetLanguage)
        } else {
            _detailState.update { it.copy(followUpError = null) }
        }
    }

    fun verifyItemWithGoogleSearch(item: StudyItem, verifiedToastMsg: String) {
        if (_detailState.value.isVerifyingWithSearch) return
        viewModelScope.launch {
            _detailState.update { it.copy(isVerifyingWithSearch = true, searchVerifyError = null) }
            try {
                val label = item.examTrack?.takeIf { it.isNotBlank() }
                val matchedDesc = if (label != null) {
                    val matchedExam = activeTargetExam.value?.takeIf {
                        it.displayLabel(activeCustomExamName.value).equals(label, ignoreCase = true) ||
                            it.shortName.equals(label, ignoreCase = true) ||
                            it.name.equals(label, ignoreCase = true)
                    } ?: CompetitiveExam.entries.firstOrNull {
                        it.shortName.equals(label, ignoreCase = true) || it.name.equals(label, ignoreCase = true)
                    }
                    matchedExam?.promptDescription(activeCustomExamName.value) ?: label
                } else {
                    null
                }
                val verified = geminiRepository.reVerifyStudyItemWithSearch(
                    item = item,
                    examName = label,
                    examDescription = matchedDesc,
                    deepReasoning = _deepReasoningMode.value
                )
                var saveRes = studyRepository.updateSearchVerification(item.id, verified)
                if (saveRes.isFailure) {
                    delay(450L)
                    saveRes = studyRepository.updateSearchVerification(item.id, verified)
                }
                saveRes.fold(
                    onSuccess = {
                        _detailState.update { it.copy(isVerifyingWithSearch = false, searchVerifyError = null) }
                        _snackbarMessage.value = verifiedToastMsg
                    },
                    onFailure = { e ->
                        _detailState.update {
                            it.copy(
                                isVerifyingWithSearch = false,
                                searchVerifyError = e.localizedMessage ?: "Verified, but failed to save update."
                            )
                        }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Google Search verification timed out", e)
                _detailState.update {
                    it.copy(
                        isVerifyingWithSearch = false,
                        searchVerifyError = AiErrorFormatter.format(e, item.appLanguage())
                    )
                }
            } catch (e: CancellationException) {
                _detailState.update { it.copy(isVerifyingWithSearch = false) }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Google Search verification failed", e)
                _detailState.update {
                    it.copy(
                        isVerifyingWithSearch = false,
                        searchVerifyError = AiErrorFormatter.format(e, item.appLanguage(), "Google Search verification failed.")
                    )
                }
            }
        }
    }

    fun clearDetailErrors() {
        _detailState.update {
            it.copy(
                notesErrorByItemId = emptyMap(),
                mcqsError = null,
                reExplainError = null,
                searchVerifyError = null,
                followUpError = null
            )
        }
    }
}
