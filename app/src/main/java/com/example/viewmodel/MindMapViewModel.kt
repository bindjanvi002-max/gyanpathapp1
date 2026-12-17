package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiErrorFormatter
import com.example.data.FirestoreMindMapRepository
import com.example.data.GeminiMindMapRepository
import com.example.model.AppLanguage
import com.example.model.AsyncUiState
import com.example.model.AttachedPaperPdf
import com.example.model.AttachedPaperPhoto
import com.example.model.MAX_PAPER_BATCH_BYTES
import com.example.model.MindMapDocument
import com.example.model.MindMapProgress
import com.example.model.MindMapStage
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

private const val TAG = "MindMapVM"

data class MindMapDraftState(
    val topicTitleHint: String = "",
    val subjectHint: String = "",
    val pdfs: List<AttachedPaperPdf> = emptyList(),
    val photos: List<AttachedPaperPhoto> = emptyList(),
    val pastedText: String = "",
    val isImportingFiles: Boolean = false,
    val isGenerating: Boolean = false,
    val progress: MindMapProgress = MindMapProgress(),
    val error: String? = null,
) {
    val totalAttachedBytes: Long
        get() = pdfs.sumOf { it.sizeBytes } + photos.sumOf { it.estimatedBytes }

    val hasAnyInput: Boolean
        get() = topicTitleHint.isNotBlank() ||
            subjectHint.isNotBlank() ||
            pdfs.isNotEmpty() ||
            photos.isNotEmpty() ||
            pastedText.isNotBlank()
}

class MindMapViewModel(
    private val userId: String,
    private val firestoreRepo: FirestoreMindMapRepository,
    private val geminiRepo: GeminiMindMapRepository,
) : ViewModel() {

    val mapsState: StateFlow<AsyncUiState<List<MindMapDocument>>> =
        firestoreRepo.observeMindMaps(userId)
            .map<List<MindMapDocument>, AsyncUiState<List<MindMapDocument>>> { AsyncUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(AsyncUiState.Error(error.localizedMessage ?: "Failed to load mind maps."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = AsyncUiState.Loading
            )

    private val _draftState = MutableStateFlow(MindMapDraftState())
    val draftState: StateFlow<MindMapDraftState> = _draftState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun updateTopicTitleHint(text: String) {
        _draftState.update { it.copy(topicTitleHint = text.take(120), error = null) }
    }

    fun updateSubjectHint(text: String) {
        _draftState.update { it.copy(subjectHint = text.take(60), error = null) }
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
        _draftState.update { it.copy(pdfs = emptyList(), photos = emptyList(), pastedText = "", error = null) }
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
                        val displayName = name ?: "notes_${added.size + 1}.pdf"
                        if (knownSize != null && knownSize > 0L && currentTotal + knownSize > MAX_PAPER_BATCH_BYTES) {
                            hitLimit = true
                            continue
                        }
                        val remaining = (MAX_PAPER_BATCH_BYTES - currentTotal).coerceAtLeast(0L)
                        val bytes = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                            readStreamUpTo(stream, remaining)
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
                        Log.e(TAG, "OOM reading PDF URI", e)
                        hitLimit = true
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed reading PDF URI", e)
                    }
                }
            }

            _draftState.update { it.copy(pdfs = it.pdfs + added, isImportingFiles = false) }
            if (hitLimit) _snackbarMessage.value = limitExceededMsg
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
                        val name = queriedName ?: "note_page_${added.size + 1}.jpg"
                        added.add(
                            AttachedPaperPhoto(
                                id = UUID.randomUUID().toString(),
                                displayName = name,
                                bitmap = bitmap,
                                jpegBytes = jpegBytes
                            )
                        )
                    } catch (e: OutOfMemoryError) {
                        Log.e(TAG, "OOM reading photo URI", e)
                        hitLimit = true
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed reading photo URI", e)
                    }
                }
            }

            _draftState.update { it.copy(photos = it.photos + added, isImportingFiles = false) }
            if (hitLimit) _snackbarMessage.value = limitExceededMsg
        }
    }

    fun generateMindMap(
        cacheDir: File,
        language: AppLanguage,
        deepReasoning: Boolean,
        noInputError: String,
        onCreated: (String) -> Unit,
    ) {
        val draft = _draftState.value
        if (draft.isGenerating) return
        if (!draft.hasAnyInput) {
            _draftState.update { it.copy(error = noInputError) }
            return
        }

        viewModelScope.launch {
            _draftState.update {
                it.copy(
                    isGenerating = true,
                    error = null,
                    progress = MindMapProgress(stage = MindMapStage.PREPARING_FILES, fraction = 0.06f)
                )
            }
            try {
                val aiResult = geminiRepo.generateMindMap(
                    cacheDir = cacheDir,
                    topicTitleHint = draft.topicTitleHint,
                    subjectHint = draft.subjectHint,
                    pdfs = draft.pdfs,
                    photos = draft.photos,
                    pastedText = draft.pastedText,
                    language = language,
                    deepReasoning = deepReasoning,
                    onProgress = { p -> _draftState.update { it.copy(progress = p) } }
                )

                _draftState.update {
                    it.copy(
                        progress = MindMapProgress(
                            stage = MindMapStage.SAVING_MAP,
                            currentStep = 1,
                            totalSteps = 1,
                            fraction = 0.94f
                        )
                    )
                }

                val sourceParts = buildList {
                    if (draft.pdfs.isNotEmpty()) add("${draft.pdfs.size} PDF(s)")
                    if (draft.photos.isNotEmpty()) add("${draft.photos.size} Photo(s)")
                    if (draft.pastedText.isNotBlank()) add("Notes")
                    if (isEmpty()) {
                        val topicDesc = listOf(draft.topicTitleHint.trim(), draft.subjectHint.trim())
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        if (topicDesc.isNotBlank()) add("Topic: $topicDesc")
                    }
                }
                val summary = sourceParts.joinToString(" + ").ifBlank { "AI Mind Map" }

                val res = firestoreRepo.createMindMap(
                    sourceSummary = summary,
                    language = language,
                    aiResult = aiResult
                )
                res.fold(
                    onSuccess = { mapId ->
                        _draftState.value = MindMapDraftState()
                        onCreated(mapId)
                    },
                    onFailure = { e ->
                        _draftState.update {
                            it.copy(
                                isGenerating = false,
                                progress = MindMapProgress(),
                                error = e.localizedMessage ?: "Failed to save mind map."
                            )
                        }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Mind map generation timed out", e)
                _draftState.update {
                    it.copy(
                        isGenerating = false,
                        progress = MindMapProgress(),
                        error = AiErrorFormatter.format(e, language)
                    )
                }
            } catch (e: CancellationException) {
                _draftState.update { it.copy(isGenerating = false, progress = MindMapProgress()) }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Mind map generation failed", e)
                _draftState.update {
                    it.copy(
                        isGenerating = false,
                        progress = MindMapProgress(),
                        error = AiErrorFormatter.format(e, language, "Could not build mind map. Please try again.")
                    )
                }
            }
        }
    }

    fun deleteMindMap(mapId: String, deletedMsg: String) {
        viewModelScope.launch {
            firestoreRepo.deleteMindMap(mapId).fold(
                onSuccess = { _snackbarMessage.value = deletedMsg },
                onFailure = { e -> _snackbarMessage.value = e.localizedMessage ?: "Failed to delete mind map." }
            )
        }
    }

    private fun queryFileMeta(context: Context, uri: Uri): Pair<String?, Long?> {
        var name: String? = null
        var size: Long? = null
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0 && !cursor.isNull(nIdx)) name = cursor.getString(nIdx)
                    if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx)
                }
            }
        }
        return name to size
    }

    private fun readStreamUpTo(input: java.io.InputStream, maxBytes: Long): ByteArray? {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            baos.write(buf, 0, read)
        }
        return baos.toByteArray()
    }
}
