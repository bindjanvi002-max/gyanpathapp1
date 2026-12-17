package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiErrorFormatter
import com.example.data.FirestoreChapterNotesRepository
import com.example.data.GeminiChapterNotesRepository
import com.example.model.AppLanguage
import com.example.model.AsyncUiState
import com.example.model.ChapterNotesProgress
import com.example.model.ChapterNotesStage
import com.example.model.FollowUpMessage
import com.example.model.PreparedChapterNotes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "ChapterNotesVM"

data class ChapterNotesDraftState(
    val chapterName: String = "",
    val subject: String = "",
    val classOrExam: String = "",
    val focusHint: String = "",
    val isGenerating: Boolean = false,
    val progress: ChapterNotesProgress = ChapterNotesProgress(),
    val error: String? = null,
) {
    val hasValidInput: Boolean
        get() = chapterName.trim().isNotEmpty() && classOrExam.trim().isNotEmpty()
}

data class ChapterNotesViewerUiState(
    val tutorLanguageByNoteId: Map<String, AppLanguage> = emptyMap(),
    val selectedNodeIdByNoteId: Map<String, String?> = emptyMap(),
    val chatHistoryByNoteId: Map<String, List<FollowUpMessage>> = emptyMap(),
    val lastQuestionByNoteId: Map<String, String?> = emptyMap(),
    val isSendingDoubt: Boolean = false,
    val streamingDoubtReply: String = "",
    val doubtError: String? = null,
)

class ChapterNotesViewModel(
    private val userId: String,
    private val firestoreRepo: FirestoreChapterNotesRepository,
    private val geminiRepo: GeminiChapterNotesRepository,
) : ViewModel() {

    val notesState: StateFlow<AsyncUiState<List<PreparedChapterNotes>>> =
        firestoreRepo.observeChapterNotes(userId)
            .map<List<PreparedChapterNotes>, AsyncUiState<List<PreparedChapterNotes>>> { AsyncUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(AsyncUiState.Error(error.localizedMessage ?: "Failed to load prepared chapter notes."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = AsyncUiState.Loading
            )

    private val _draftState = MutableStateFlow(ChapterNotesDraftState())
    val draftState: StateFlow<ChapterNotesDraftState> = _draftState.asStateFlow()

    private val _viewerState = MutableStateFlow(ChapterNotesViewerUiState())
    val viewerState: StateFlow<ChapterNotesViewerUiState> = _viewerState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var doubtJob: Job? = null

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun updateChapterName(value: String) {
        _draftState.update { it.copy(chapterName = value.take(120), error = null) }
    }

    fun updateSubject(value: String) {
        _draftState.update { it.copy(subject = value.take(60), error = null) }
    }

    fun updateClassOrExam(value: String) {
        _draftState.update { it.copy(classOrExam = value.take(80), error = null) }
    }

    fun updateFocusHint(value: String) {
        _draftState.update { it.copy(focusHint = value.take(200), error = null) }
    }

    fun prefillClassOrExamIfEmpty(levelLabel: String?) {
        if (levelLabel.isNullOrBlank()) return
        _draftState.update { state ->
            if (state.classOrExam.isBlank()) state.copy(classOrExam = levelLabel.take(80)) else state
        }
    }

    fun selectTutorLanguage(noteId: String, language: AppLanguage) {
        _viewerState.update { state ->
            state.copy(
                tutorLanguageByNoteId = state.tutorLanguageByNoteId + (noteId to language),
                doubtError = null
            )
        }
    }

    fun selectDiagramNode(noteId: String, nodeId: String?) {
        _viewerState.update { state ->
            state.copy(
                selectedNodeIdByNoteId = state.selectedNodeIdByNoteId + (noteId to nodeId)
            )
        }
    }

    fun generateNotes(
        language: AppLanguage,
        deepReasoning: Boolean,
        validationError: String,
        onCreated: (String) -> Unit,
    ) {
        val current = _draftState.value
        if (current.isGenerating) return
        if (!current.hasValidInput) {
            _draftState.update { it.copy(error = validationError) }
            return
        }

        viewModelScope.launch {
            _draftState.update {
                it.copy(
                    isGenerating = true,
                    progress = ChapterNotesProgress(ChapterNotesStage.RESEARCHING_SYLLABUS),
                    error = null
                )
            }
            try {
                val aiResult = geminiRepo.generateChapterNotes(
                    chapterName = current.chapterName,
                    subject = current.subject,
                    classOrExam = current.classOrExam,
                    focusHint = current.focusHint,
                    deepReasoning = deepReasoning,
                    onProgress = { progress ->
                        _draftState.update { it.copy(progress = progress) }
                    }
                )
                val saveRes = firestoreRepo.createChapterNote(
                    primaryLanguage = language,
                    aiResult = aiResult
                )
                saveRes.fold(
                    onSuccess = { newId ->
                        _draftState.update {
                            it.copy(
                                isGenerating = false,
                                progress = ChapterNotesProgress(ChapterNotesStage.DONE),
                                chapterName = "",
                                focusHint = "",
                                error = null
                            )
                        }
                        onCreated(newId)
                    },
                    onFailure = { err ->
                        _draftState.update {
                            it.copy(
                                isGenerating = false,
                                progress = ChapterNotesProgress(),
                                error = err.localizedMessage ?: "Failed to save chapter notes."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                _draftState.update { it.copy(isGenerating = false, progress = ChapterNotesProgress()) }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Chapter notes generation failed", e)
                _draftState.update {
                    it.copy(
                        isGenerating = false,
                        progress = ChapterNotesProgress(),
                        error = AiErrorFormatter.format(e, language, "Could not prepare chapter notes. Please retry.")
                    )
                }
            }
        }
    }

    fun sendDoubt(
        notes: PreparedChapterNotes,
        question: String,
        tutorLanguage: AppLanguage,
        deepReasoning: Boolean,
    ) {
        val trimmed = question.trim()
        if (trimmed.isEmpty() || _viewerState.value.isSendingDoubt) return

        val existingHistory = _viewerState.value.chatHistoryByNoteId[notes.id].orEmpty()
        val withUserMsg = existingHistory + FollowUpMessage(isUser = true, text = trimmed)

        _viewerState.update { state ->
            state.copy(
                chatHistoryByNoteId = state.chatHistoryByNoteId + (notes.id to withUserMsg),
                lastQuestionByNoteId = state.lastQuestionByNoteId + (notes.id to trimmed),
                isSendingDoubt = true,
                streamingDoubtReply = "",
                doubtError = null
            )
        }

        doubtJob?.cancel()
        doubtJob = viewModelScope.launch {
            try {
                val reply = geminiRepo.askChapterNotesFollowUpStream(
                    notes = notes,
                    history = existingHistory,
                    userQuestion = trimmed,
                    targetLanguage = tutorLanguage,
                    deepReasoning = deepReasoning,
                    onPartialUpdate = { partial ->
                        _viewerState.update { it.copy(streamingDoubtReply = partial) }
                    }
                )
                val finalHistory = withUserMsg + FollowUpMessage(isUser = false, text = reply)
                _viewerState.update { state ->
                    state.copy(
                        chatHistoryByNoteId = state.chatHistoryByNoteId + (notes.id to finalHistory),
                        lastQuestionByNoteId = state.lastQuestionByNoteId + (notes.id to null),
                        isSendingDoubt = false,
                        streamingDoubtReply = "",
                        doubtError = null
                    )
                }
            } catch (e: CancellationException) {
                _viewerState.update { it.copy(isSendingDoubt = false, streamingDoubtReply = "") }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Doubt follow-up failed", e)
                _viewerState.update { state ->
                    state.copy(
                        isSendingDoubt = false,
                        streamingDoubtReply = "",
                        doubtError = AiErrorFormatter.format(e, tutorLanguage, "Tutor reply failed. Tap Retry.")
                    )
                }
            }
        }
    }

    fun retryLastDoubt(
        notes: PreparedChapterNotes,
        tutorLanguage: AppLanguage,
        deepReasoning: Boolean,
    ) {
        val lastQuestion = _viewerState.value.lastQuestionByNoteId[notes.id]?.trim() ?: return
        val existingHistory = _viewerState.value.chatHistoryByNoteId[notes.id].orEmpty()
        val trimmedHistory = if (existingHistory.lastOrNull()?.isUser == true && existingHistory.lastOrNull()?.text == lastQuestion) {
            existingHistory.dropLast(1)
        } else {
            existingHistory
        }
        _viewerState.update { state ->
            state.copy(
                chatHistoryByNoteId = state.chatHistoryByNoteId + (notes.id to trimmedHistory),
                doubtError = null
            )
        }
        sendDoubt(notes, lastQuestion, tutorLanguage, deepReasoning)
    }

    fun deleteNote(noteId: String, deletedMsg: String) {
        viewModelScope.launch {
            firestoreRepo.deleteChapterNote(noteId).fold(
                onSuccess = { _snackbarMessage.value = deletedMsg },
                onFailure = { e -> _snackbarMessage.value = e.localizedMessage ?: "Could not delete note." }
            )
        }
    }
}
