package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiErrorFormatter
import com.example.data.FirestoreAcademicSuiteRepository
import com.example.data.GeminiAcademicSuiteRepository
import com.example.model.AnswerEvaluation
import com.example.model.AppLanguage
import com.example.model.DailyCurrentAffairsDigest
import com.example.model.FlashcardItem
import com.example.model.FriendCircle
import com.example.model.LeaderboardEntry
import com.example.model.MarkingSchemePreset
import com.example.model.MistakeCaptureCandidate
import com.example.model.MistakeEntry
import com.example.model.MockTestScorecard
import com.example.model.MockTestSession
import com.example.model.OverallAnalyticsSnapshot
import com.example.model.PerformanceLog
import com.example.model.PracticeBankQuestion
import com.example.model.QuizDifficulty
import com.example.model.SrsReviewGrade
import com.example.model.StudyPlan
import com.example.model.TutorChatMessage
import com.example.model.TutorStyleMode
import com.example.model.UserStudyStats
import com.example.notifications.StudyNotificationManager
import com.example.util.AcademicSuiteLogic
import com.example.util.BitmapUtils
import com.example.util.TutorVoicePlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class AcademicSuiteUiState(
    val language: AppLanguage = AppLanguage.EN,
    val defaultExamTrack: String = "JEE",
    val displayName: String = "GyanPath Student",
    val photoUrl: String = "",

    // 1. AI Personal Tutor
    val tutorMessages: List<TutorChatMessage> = emptyList(),
    val tutorStyle: TutorStyleMode = TutorStyleMode.SIMPLE_STEPS,
    val tutorSending: Boolean = false,
    val tutorStreamingMsgId: String? = null,
    val tutorError: String? = null,
    val tutorSpeakingMsgId: String? = null,

    // 2. Question Generator
    val generatedQuestions: List<PracticeBankQuestion> = emptyList(),
    val questionGenLoading: Boolean = false,
    val questionGenError: String? = null,
    val questionGenSubject: String = "Physics",
    val questionGenChapter: String = "",
    val questionGenDifficulty: QuizDifficulty = QuizDifficulty.MEDIUM,
    val questionGenStartedMs: Long = 0L,
    val questionGenTargetCount: Int = 0,
    val questionGenProgressCount: Int = 0,

    // 3. Performance Analytics
    val performanceLogs: List<PerformanceLog> = emptyList(),
    val analytics: OverallAnalyticsSnapshot = OverallAnalyticsSnapshot(),

    // 4. Smart Study Planner
    val studyPlans: List<StudyPlan> = emptyList(),
    val plannerLoading: Boolean = false,
    val plannerError: String? = null,

    // 5. Smart Revision (Flashcards)
    val flashcards: List<FlashcardItem> = emptyList(),
    val flashcardsGenerating: Boolean = false,
    val flashcardError: String? = null,
    val revisionBannerMessage: String? = null,

    // 6. Mistake Notebook
    val mistakes: List<MistakeEntry> = emptyList(),
    val mistakeExplainingId: String? = null,
    val mistakeError: String? = null,

    // 7. Mock Test Centre
    val activeMock: MockTestSession? = null,
    val mockScorecard: MockTestScorecard? = null,
    val mockGenerating: Boolean = false,
    val mockError: String? = null,

    // 8. Answer Evaluator
    val evaluatedAnswers: List<AnswerEvaluation> = emptyList(),
    val activeEvaluation: AnswerEvaluation? = null,
    val evaluatorLoading: Boolean = false,
    val evaluatorError: String? = null,

    // 9. Daily Current Affairs
    val currentAffairsDigest: DailyCurrentAffairsDigest? = null,
    val currentAffairsLoading: Boolean = false,
    val currentAffairsError: String? = null,

    // 10. Leaderboard & Streaks
    val userStats: UserStudyStats? = null,
    val globalLeaderboard: List<LeaderboardEntry> = emptyList(),
    val friendCircles: List<FriendCircle> = emptyList(),
    val circleLoading: Boolean = false,
    val circleStatusMessage: String? = null,
    val circleError: String? = null
)

class AcademicSuiteViewModel(
    private val userId: String,
    private val appContext: Context,
    private val firestoreRepo: FirestoreAcademicSuiteRepository,
    private val geminiRepo: GeminiAcademicSuiteRepository,
    private val voicePlayer: TutorVoicePlayer
) : ViewModel() {

    private val _uiState = MutableStateFlow(AcademicSuiteUiState())
    val uiState: StateFlow<AcademicSuiteUiState> = _uiState.asStateFlow()

    private var mockTimerJob: Job? = null
    private var questionGenJob: Job? = null
    private var tutorJob: Job? = null
    private var lastTutorQuestion: String? = null
    private var lastTutorImageUri: Uri? = null

    init {
        observeUserCollections()
        observeVoicePlayer()
    }

    fun updateUserContext(
        language: AppLanguage,
        targetExam: String,
        displayName: String,
        photoUrl: String
    ) {
        _uiState.update {
            it.copy(
                language = language,
                defaultExamTrack = targetExam.ifBlank { "JEE" },
                displayName = displayName.ifBlank { "GyanPath Student" },
                photoUrl = photoUrl
            )
        }
    }

    private fun observeVoicePlayer() {
        viewModelScope.launch {
            voicePlayer.status.collect { tts ->
                _uiState.update {
                    it.copy(tutorSpeakingMsgId = if (tts.isSpeaking) tts.activeSpeechId else null)
                }
            }
        }
    }

    private fun observeUserCollections() {
        viewModelScope.launch {
            firestoreRepo.observeStudyPlans(userId).catch { }.collect { plans ->
                _uiState.update { it.copy(studyPlans = plans) }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observeFlashcards(userId).catch { }.collect { cards ->
                _uiState.update { it.copy(flashcards = cards) }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observeMistakes(userId).catch { }.collect { list ->
                _uiState.update { it.copy(mistakes = list) }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observeEvaluatedAnswers(userId).catch { }.collect { list ->
                _uiState.update { state ->
                    state.copy(
                        evaluatedAnswers = list,
                        activeEvaluation = state.activeEvaluation ?: list.firstOrNull()
                    )
                }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observePerformanceLogs(userId).catch { }.collect { logs ->
                _uiState.update {
                    it.copy(
                        performanceLogs = logs,
                        analytics = AcademicSuiteLogic.aggregateAnalytics(logs)
                    )
                }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observeUserStats(userId).catch { }.collect { stats ->
                _uiState.update { it.copy(userStats = stats) }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observePublicLeaderboard(userId).catch { }.collect { entries ->
                _uiState.update { it.copy(globalLeaderboard = entries) }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observeFriendCircles(userId).catch { }.collect { circles ->
                _uiState.update { it.copy(friendCircles = circles) }
            }
        }
    }

    // =========================================================================
    // 1. AI Personal Tutor
    // =========================================================================

    fun setTutorStyle(style: TutorStyleMode) {
        _uiState.update { it.copy(tutorStyle = style) }
    }

    fun sendTutorQuestion(question: String, imageUri: Uri? = null) {
        val trimmed = question.trim()
        if ((trimmed.isBlank() && imageUri == null) || _uiState.value.tutorSending) return
        lastTutorQuestion = trimmed
        lastTutorImageUri = imageUri

        val userMsg = TutorChatMessage(
            id = UUID.randomUUID().toString(),
            fromUser = true,
            text = trimmed.ifBlank { "Uploaded question photo" },
            hasImage = imageUri != null
        )
        launchTutorStream(
            question = trimmed,
            imageUri = imageUri,
            appendUserMessage = userMsg
        )
    }

    fun retryLastTutorQuestion() {
        val q = lastTutorQuestion ?: return
        val uri = lastTutorImageUri
        if ((q.isBlank() && uri == null) || _uiState.value.tutorSending) return
        launchTutorStream(
            question = q,
            imageUri = uri,
            appendUserMessage = null
        )
    }

    private fun launchTutorStream(
        question: String,
        imageUri: Uri?,
        appendUserMessage: TutorChatMessage?
    ) {
        val stateBefore = _uiState.value
        val historyForPrompt = if (appendUserMessage != null) {
            stateBefore.tutorMessages
        } else {
            stateBefore.tutorMessages.dropLastWhile { !it.fromUser }.dropLast(1)
        }
        val botMsgId = UUID.randomUUID().toString()
        val liveBotPlaceholder = TutorChatMessage(
            id = botMsgId,
            fromUser = false,
            text = "",
            subjectHint = stateBefore.defaultExamTrack
        )

        _uiState.update { current ->
            val baseList = if (appendUserMessage != null) {
                current.tutorMessages + appendUserMessage
            } else {
                current.tutorMessages
            }
            current.copy(
                tutorMessages = baseList + liveBotPlaceholder,
                tutorSending = true,
                tutorStreamingMsgId = botMsgId,
                tutorError = null
            )
        }

        tutorJob?.cancel()
        tutorJob = viewModelScope.launch {
            try {
                val bitmap: Bitmap? = imageUri?.let { uri ->
                    withContext(Dispatchers.IO) {
                        BitmapUtils.decodeDownscaledBitmap(appContext, uri)
                    }
                }
                val turn = geminiRepo.askPersonalTutorStreaming(
                    question = question,
                    history = historyForPrompt,
                    language = stateBefore.language,
                    examTrack = stateBefore.defaultExamTrack,
                    styleMode = stateBefore.tutorStyle,
                    attachedImage = bitmap,
                    onPartialReply = { partialText ->
                        _uiState.update { current ->
                            current.copy(
                                tutorMessages = current.tutorMessages.map { msg ->
                                    if (msg.id == botMsgId) msg.copy(text = partialText) else msg
                                }
                            )
                        }
                    }
                )
                _uiState.update { current ->
                    current.copy(
                        tutorMessages = current.tutorMessages.map { msg ->
                            if (msg.id == botMsgId) {
                                msg.copy(
                                    text = turn.replyText,
                                    subjectHint = turn.subjectHint,
                                    stepHighlights = turn.stepHighlights,
                                    takeawayFormula = turn.takeawayFormula
                                )
                            } else {
                                msg
                            }
                        },
                        tutorSending = false,
                        tutorStreamingMsgId = null
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = AiErrorFormatter.format(e, stateBefore.language, "Could not reach AI Tutor.")
                _uiState.update { current ->
                    val cleaned = current.tutorMessages.filterNot { it.id == botMsgId && it.text.isBlank() }
                    current.copy(
                        tutorMessages = cleaned,
                        tutorSending = false,
                        tutorStreamingMsgId = null,
                        tutorError = msg
                    )
                }
            }
        }
    }

    fun toggleTutorVoice(message: TutorChatMessage) {
        if (_uiState.value.tutorSpeakingMsgId == message.id) {
            voicePlayer.stop()
            return
        }
        val speechBody = buildString {
            append(message.text)
            if (message.stepHighlights.isNotEmpty()) {
                append(". ")
                append(message.stepHighlights.joinToString(". "))
            }
            if (message.takeawayFormula.isNotBlank()) {
                append(". Key formula: ")
                append(message.takeawayFormula)
            }
        }
        val err = voicePlayer.speak(message.id, speechBody, _uiState.value.language)
        if (err != null) {
            _uiState.update { it.copy(tutorError = err) }
        }
    }

    fun clearTutorChat() {
        tutorJob?.cancel()
        tutorJob = null
        lastTutorQuestion = null
        lastTutorImageUri = null
        voicePlayer.stop()
        _uiState.update {
            it.copy(
                tutorMessages = emptyList(),
                tutorSending = false,
                tutorStreamingMsgId = null,
                tutorError = null
            )
        }
    }

    // =========================================================================
    // 2. AI Question Generator
    // =========================================================================

    fun generatePracticeQuestions(
        subject: String,
        chapter: String,
        difficulty: QuizDifficulty,
        count: Int,
        append: Boolean = false
    ) {
        questionGenJob?.cancel()
        val state = _uiState.value
        val cleanSubject = subject.trim().ifBlank { "General" }
        val cleanChapter = chapter.trim()
        val target = AcademicSuiteLogic.clampQuestionGenCount(count)
        val existingForDedup = if (append) state.generatedQuestions.map { it.question } else emptyList()

        _uiState.update {
            it.copy(
                generatedQuestions = if (append) it.generatedQuestions else emptyList(),
                questionGenLoading = true,
                questionGenError = null,
                questionGenSubject = cleanSubject,
                questionGenChapter = cleanChapter,
                questionGenDifficulty = difficulty,
                questionGenStartedMs = if (append && it.questionGenStartedMs > 0L) it.questionGenStartedMs else System.currentTimeMillis(),
                questionGenTargetCount = target,
                questionGenProgressCount = 0
            )
        }
        questionGenJob = viewModelScope.launch {
            try {
                geminiRepo.generatePracticeQuestionsStreamed(
                    subject = cleanSubject,
                    chapter = cleanChapter,
                    examTrack = state.defaultExamTrack,
                    difficulty = difficulty,
                    count = target,
                    language = state.language,
                    existingQuestions = existingForDedup,
                    onBatch = { batch ->
                        _uiState.update { s ->
                            s.copy(
                                generatedQuestions = s.generatedQuestions + batch,
                                questionGenProgressCount = s.questionGenProgressCount + batch.size
                            )
                        }
                    }
                )
                _uiState.update { it.copy(questionGenLoading = false) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = AiErrorFormatter.format(e, state.language, "Could not generate questions.")
                _uiState.update { it.copy(questionGenLoading = false, questionGenError = msg) }
            }
        }
    }

    fun submitPracticeGeneratorAttempt(
        questions: List<PracticeBankQuestion>,
        selectedIndices: Map<Int, Int>
    ) {
        if (questions.isEmpty()) return
        val started = _uiState.value.questionGenStartedMs
        val elapsed = if (started > 0L) ((System.currentTimeMillis() - started) / 1000L).toInt().coerceAtLeast(10) else questions.size * 30
        var correct = 0
        var wrong = 0
        var skipped = 0
        val mistakeCandidates = mutableListOf<MistakeCaptureCandidate>()

        questions.forEachIndexed { idx, q ->
            val sel = selectedIndices[idx]
            when {
                sel == null -> skipped++
                sel == q.correctIndex -> correct++
                else -> {
                    wrong++
                    mistakeCandidates += MistakeCaptureCandidate(
                        questionText = q.question,
                        subject = q.subject,
                        topic = q.chapter.ifBlank { q.subject },
                        sourceFeature = "QUESTION_GENERATOR",
                        options = q.options,
                        selectedIndex = sel,
                        correctIndex = q.correctIndex,
                        selectedAnswer = q.options.getOrElse(sel) { "" },
                        correctAnswer = q.options.getOrElse(q.correctIndex) { "" },
                        baseExplanation = q.explanation
                    )
                }
            }
        }

        recordPracticeSession(
            sourceFeature = "QUESTION_GENERATOR",
            examTrack = _uiState.value.defaultExamTrack,
            subject = _uiState.value.questionGenSubject,
            topic = _uiState.value.questionGenChapter,
            totalQuestions = questions.size,
            correctCount = correct,
            wrongCount = wrong,
            skippedCount = skipped,
            scoredMarks = correct.toDouble(),
            maxMarks = questions.size.toDouble(),
            durationSeconds = elapsed
        )
        captureMistakes(mistakeCandidates)
    }

    // =========================================================================
    // 3. Auto-Capture Performance & Mistakes (Called across all Quiz/Test flows)
    // =========================================================================

    fun recordPracticeSession(
        sourceFeature: String,
        examTrack: String,
        subject: String,
        topic: String,
        totalQuestions: Int,
        correctCount: Int,
        wrongCount: Int,
        skippedCount: Int,
        scoredMarks: Double,
        maxMarks: Double,
        durationSeconds: Int
    ) {
        val state = _uiState.value
        viewModelScope.launch {
            firestoreRepo.recordPerformanceAndStreak(
                sourceFeature = sourceFeature,
                examTrack = examTrack.ifBlank { state.defaultExamTrack },
                subject = subject.ifBlank { "General" },
                topic = topic,
                totalQuestions = totalQuestions.coerceAtLeast(1),
                correctCount = correctCount.coerceAtLeast(0),
                wrongCount = wrongCount.coerceAtLeast(0),
                skippedCount = skippedCount.coerceAtLeast(0),
                scoredMarks = scoredMarks,
                maxMarks = maxMarks.coerceAtLeast(1.0),
                durationSeconds = durationSeconds.coerceAtLeast(5),
                displayNameFallback = state.displayName,
                photoUrlFallback = state.photoUrl
            )
        }
    }

    fun captureMistakes(candidates: List<MistakeCaptureCandidate>) {
        if (candidates.isEmpty()) return
        val lang = _uiState.value.language
        val existingQuestions = _uiState.value.mistakes.map { it.questionText.trim().lowercase() }.toSet()
        val unique = candidates
            .filter { it.questionText.trim().lowercase() !in existingQuestions }
            .take(50)
        if (unique.isEmpty()) return

        viewModelScope.launch {
            val entries = unique.map { c ->
                val wrongWhy = "You picked \"${c.selectedAnswer.ifBlank { "Option ${c.selectedIndex + 1}" }}\", while the correct answer is \"${c.correctAnswer}\"."
                val fix = c.baseExplanation.ifBlank { "Review the core concept and formula bounds for ${c.topic}." }
                MistakeEntry(
                    userId = userId,
                    questionText = c.questionText,
                    subject = c.subject.ifBlank { "General" },
                    topic = c.topic.ifBlank { "Practice" },
                    sourceFeature = c.sourceFeature,
                    options = c.options,
                    selectedIndex = c.selectedIndex,
                    correctIndex = c.correctIndex,
                    selectedAnswer = c.selectedAnswer,
                    correctAnswer = c.correctAnswer,
                    wrongReason = wrongWhy,
                    conceptFix = fix,
                    language = lang.name,
                    resolved = false,
                    reviewCount = 0
                )
            }
            firestoreRepo.saveMistakes(entries)
        }
    }

    fun explainMistakeDeeply(entry: MistakeEntry) {
        if (entry.id.isBlank()) return
        _uiState.update { it.copy(mistakeExplainingId = entry.id, mistakeError = null) }
        viewModelScope.launch {
            try {
                val (wrongReason, conceptFix) = geminiRepo.explainWrongAnswer(
                    candidate = MistakeCaptureCandidate(
                        questionText = entry.questionText,
                        subject = entry.subject,
                        topic = entry.topic,
                        sourceFeature = entry.sourceFeature,
                        options = entry.options,
                        selectedIndex = entry.selectedIndex,
                        correctIndex = entry.correctIndex,
                        selectedAnswer = entry.selectedAnswer,
                        correctAnswer = entry.correctAnswer,
                        baseExplanation = entry.conceptFix
                    ),
                    language = _uiState.value.language
                )
                firestoreRepo.updateMistakeReview(
                    mistakeId = entry.id,
                    resolved = entry.resolved,
                    reviewCount = entry.reviewCount + 1,
                    wrongReason = wrongReason,
                    conceptFix = conceptFix
                )
                _uiState.update { it.copy(mistakeExplainingId = null) }
            } catch (e: Exception) {
                val msg = AiErrorFormatter.format(e, _uiState.value.language, "Could not analyze mistake.")
                _uiState.update { it.copy(mistakeExplainingId = null, mistakeError = msg) }
            }
        }
    }

    fun toggleMistakeResolved(entry: MistakeEntry) {
        viewModelScope.launch {
            firestoreRepo.updateMistakeReview(
                mistakeId = entry.id,
                resolved = !entry.resolved,
                reviewCount = entry.reviewCount + 1
            )
        }
    }

    fun deleteMistake(id: String) {
        viewModelScope.launch { firestoreRepo.deleteMistake(id) }
    }

    // =========================================================================
    // 4. Smart Study Planner
    // =========================================================================

    fun generateStudyPlan(
        examTrack: String,
        examDateLabel: String,
        daysRemaining: Int,
        dailyHours: Int,
        weakAreasRaw: String
    ) {
        val state = _uiState.value
        _uiState.update { it.copy(plannerLoading = true, plannerError = null) }
        viewModelScope.launch {
            try {
                val weakList = weakAreasRaw.split(",", ";")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .ifEmpty { state.analytics.weakSubjects.map { it.subject } }
                val generated = geminiRepo.generateSmartStudyPlan(
                    userId = userId,
                    examTrack = examTrack.trim().ifBlank { state.defaultExamTrack },
                    examDateLabel = examDateLabel.trim().ifBlank { "Upcoming Exam" },
                    daysRemaining = daysRemaining,
                    dailyHours = dailyHours,
                    weakAreas = weakList,
                    language = state.language
                )
                firestoreRepo.saveStudyPlan(generated)
                _uiState.update { it.copy(plannerLoading = false) }
            } catch (e: Exception) {
                val msg = AiErrorFormatter.format(e, state.language, "Could not build study plan.")
                _uiState.update { it.copy(plannerLoading = false, plannerError = msg) }
            }
        }
    }

    fun togglePlanTask(plan: StudyPlan, taskId: String) {
        val current = plan.completedTaskIds.toMutableList()
        if (taskId in current) current.remove(taskId) else current.add(taskId)
        viewModelScope.launch {
            firestoreRepo.toggleStudyPlanTask(plan.id, current)
        }
    }

    fun deleteStudyPlan(planId: String) {
        viewModelScope.launch { firestoreRepo.deleteStudyPlan(planId) }
    }

    // =========================================================================
    // 5. Smart Revision (Flashcards & SM-2 Spaced Repetition)
    // =========================================================================

    fun generateFlashcards(subject: String, topic: String, count: Int = 6) {
        val state = _uiState.value
        val cleanSubject = subject.trim().ifBlank { "General" }
        val cleanTopic = topic.trim().ifBlank { cleanSubject }
        _uiState.update { it.copy(flashcardsGenerating = true, flashcardError = null, revisionBannerMessage = null) }
        viewModelScope.launch {
            try {
                val drafts = geminiRepo.generateFlashcards(
                    subject = cleanSubject,
                    topic = cleanTopic,
                    examTrack = state.defaultExamTrack,
                    count = count,
                    language = state.language
                )
                val now = System.currentTimeMillis()
                val cards = drafts.map { d ->
                    FlashcardItem(
                        userId = userId,
                        subject = cleanSubject,
                        topic = cleanTopic,
                        front = d.front,
                        back = d.back,
                        hint = d.hint,
                        language = state.language.name,
                        intervalDays = 0,
                        easeFactor = 2.5,
                        repetitions = 0,
                        nextReviewEpochMs = now
                    )
                }
                firestoreRepo.saveFlashcards(cards)
                _uiState.update {
                    it.copy(
                        flashcardsGenerating = false,
                        revisionBannerMessage = "Added ${cards.size} flashcards for $cleanTopic!"
                    )
                }
            } catch (e: Exception) {
                val msg = AiErrorFormatter.format(e, state.language, "Could not generate flashcards.")
                _uiState.update { it.copy(flashcardsGenerating = false, flashcardError = msg) }
            }
        }
    }

    fun createFlashcardFromMistake(mistake: MistakeEntry) {
        viewModelScope.launch {
            val card = FlashcardItem(
                userId = userId,
                subject = mistake.subject,
                topic = mistake.topic,
                front = mistake.questionText.take(900),
                back = "Answer: ${mistake.correctAnswer}\n\nFix: ${mistake.conceptFix}".take(1800),
                hint = mistake.wrongReason.take(400),
                language = mistake.language,
                intervalDays = 0,
                easeFactor = 2.5,
                repetitions = 0,
                nextReviewEpochMs = System.currentTimeMillis()
            )
            firestoreRepo.saveFlashcards(listOf(card))
            _uiState.update { it.copy(revisionBannerMessage = "Saved to Smart Revision flashcards!") }
        }
    }

    fun reviewFlashcard(card: FlashcardItem, grade: SrsReviewGrade) {
        viewModelScope.launch {
            firestoreRepo.reviewFlashcard(card, grade)
            firestoreRepo.incrementStatsAndLeaderboard(
                uid = userId,
                questionsDelta = 1,
                correctDelta = if (grade == SrsReviewGrade.AGAIN) 0 else 1,
                minutesDelta = 1,
                targetExam = _uiState.value.defaultExamTrack,
                displayNameFallback = _uiState.value.displayName,
                photoUrlFallback = _uiState.value.photoUrl
            )
        }
    }

    fun deleteFlashcard(cardId: String) {
        viewModelScope.launch { firestoreRepo.deleteFlashcard(cardId) }
    }

    fun scheduleRevisionReminderNow(): Boolean {
        val dueCount = _uiState.value.flashcards.count { AcademicSuiteLogic.isCardDue(it) }
        StudyNotificationManager.scheduleSmartRevisionReminder(appContext, delayHours = 12)
        val shown = StudyNotificationManager.showSmartRevisionNotification(appContext, dueCount.coerceAtLeast(1))
        _uiState.update {
            it.copy(
                revisionBannerMessage = if (shown) {
                    "Smart revision reminder scheduled and tested!"
                } else {
                    "Reminder scheduled for 12h from now (enable notifications in Settings to see alerts)."
                }
            )
        }
        return shown
    }

    // =========================================================================
    // 7. Mock Test Centre (Timed + Negative Marking)
    // =========================================================================

    fun startMockTest(
        examTrack: String,
        subjectFocus: String,
        questionCount: Int,
        durationMinutes: Int,
        scheme: MarkingSchemePreset
    ) {
        val state = _uiState.value
        mockTimerJob?.cancel()
        _uiState.update {
            it.copy(
                mockGenerating = true,
                mockError = null,
                activeMock = null,
                mockScorecard = null
            )
        }
        viewModelScope.launch {
            try {
                val safeExam = examTrack.trim().ifBlank { state.defaultExamTrack }
                val questions = geminiRepo.generateMockTestQuestions(
                    examTrack = safeExam,
                    subjectFocus = subjectFocus.trim(),
                    questionCount = questionCount,
                    language = state.language
                )
                if (questions.isEmpty()) {
                    throw IllegalStateException("No questions were returned. Please retry.")
                }
                val session = MockTestSession(
                    id = UUID.randomUUID().toString().take(8),
                    title = "$safeExam • ${subjectFocus.ifBlank { "Full Syllabus" }}",
                    examTrack = safeExam,
                    subjectFocus = subjectFocus.ifBlank { "Mixed" },
                    durationMinutes = durationMinutes.coerceIn(5, 180),
                    markingScheme = scheme,
                    questions = questions
                )
                _uiState.update { it.copy(activeMock = session, mockGenerating = false) }
                startMockCountdown()
            } catch (e: Exception) {
                val msg = AiErrorFormatter.format(e, state.language, "Could not start mock test.")
                _uiState.update { it.copy(mockGenerating = false, mockError = msg) }
            }
        }
    }

    private fun startMockCountdown() {
        mockTimerJob?.cancel()
        mockTimerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val curr = _uiState.value.activeMock ?: break
                if (curr.submitted) break
                val nextSec = curr.remainingSeconds - 1
                if (nextSec <= 0) {
                    submitActiveMockTest()
                    break
                } else {
                    _uiState.update { it.copy(activeMock = curr.copy(remainingSeconds = nextSec)) }
                }
            }
        }
    }

    fun selectMockOption(questionIdx: Int, optionIdx: Int) {
        val curr = _uiState.value.activeMock ?: return
        if (curr.submitted) return
        val updated = curr.selectedAnswers.toMutableMap().apply {
            if (this[questionIdx] == optionIdx) remove(questionIdx) else put(questionIdx, optionIdx)
        }
        _uiState.update { it.copy(activeMock = curr.copy(selectedAnswers = updated)) }
    }

    fun toggleMockReviewFlag(questionIdx: Int) {
        val curr = _uiState.value.activeMock ?: return
        if (curr.submitted) return
        val updated = curr.markedForReview.toMutableSet().apply {
            if (questionIdx in this) remove(questionIdx) else add(questionIdx)
        }
        _uiState.update { it.copy(activeMock = curr.copy(markedForReview = updated)) }
    }

    fun submitActiveMockTest() {
        val curr = _uiState.value.activeMock ?: return
        if (curr.submitted) return
        mockTimerJob?.cancel()

        val elapsed = ((System.currentTimeMillis() - curr.startedEpochMs) / 1000L).toInt()
            .coerceIn(1, curr.durationMinutes * 60)
        val scorecard = AcademicSuiteLogic.computeMockScorecard(
            questions = curr.questions,
            selectedAnswers = curr.selectedAnswers,
            markingScheme = curr.markingScheme,
            durationSeconds = elapsed
        )
        _uiState.update {
            it.copy(
                activeMock = curr.copy(submitted = true, remainingSeconds = 0),
                mockScorecard = scorecard
            )
        }

        // Auto-capture performance log + wrong answers into Mistake Notebook
        recordPracticeSession(
            sourceFeature = "MOCK_TEST",
            examTrack = curr.examTrack,
            subject = curr.subjectFocus,
            topic = curr.title,
            totalQuestions = scorecard.totalQuestions,
            correctCount = scorecard.correctCount,
            wrongCount = scorecard.wrongCount,
            skippedCount = scorecard.skippedCount,
            scoredMarks = scorecard.scoredMarks,
            maxMarks = scorecard.maxMarks,
            durationSeconds = scorecard.durationSeconds
        )
        val wrongCandidates = curr.questions.mapIndexedNotNull { idx, q ->
            val sel = curr.selectedAnswers[idx]
            if (sel != null && sel != q.correctIndex) {
                MistakeCaptureCandidate(
                    questionText = q.question,
                    subject = q.subject,
                    topic = q.topic,
                    sourceFeature = "MOCK_TEST",
                    options = q.options,
                    selectedIndex = sel,
                    correctIndex = q.correctIndex,
                    selectedAnswer = q.options.getOrElse(sel) { "" },
                    correctAnswer = q.options.getOrElse(q.correctIndex) { "" },
                    baseExplanation = q.explanation
                )
            } else {
                null
            }
        }
        captureMistakes(wrongCandidates)
    }

    fun resetMockTest() {
        mockTimerJob?.cancel()
        _uiState.update { it.copy(activeMock = null, mockScorecard = null, mockError = null) }
    }

    // =========================================================================
    // 8. Answer Evaluator
    // =========================================================================

    fun evaluateWrittenAnswer(
        examTrack: String,
        subject: String,
        questionPrompt: String,
        typedAnswer: String,
        maxMarks: Double,
        photoUris: List<Uri>
    ) {
        val state = _uiState.value
        if (questionPrompt.isBlank() || (typedAnswer.isBlank() && photoUris.isEmpty())) {
            _uiState.update { it.copy(evaluatorError = "Please enter the question and type or upload an answer.") }
            return
        }
        _uiState.update { it.copy(evaluatorLoading = true, evaluatorError = null) }
        viewModelScope.launch {
            try {
                val bitmaps = withContext(Dispatchers.IO) {
                    photoUris.take(3).mapNotNull { BitmapUtils.decodeDownscaledBitmap(appContext, it) }
                }
                val result = geminiRepo.evaluateWrittenAnswer(
                    userId = userId,
                    examTrack = examTrack.trim().ifBlank { state.defaultExamTrack },
                    subject = subject.trim().ifBlank { "General" },
                    questionPrompt = questionPrompt,
                    typedAnswer = typedAnswer,
                    maxMarks = maxMarks,
                    language = state.language,
                    answerPhotos = bitmaps
                )
                firestoreRepo.saveAnswerEvaluation(result)
                firestoreRepo.incrementStatsAndLeaderboard(
                    uid = userId,
                    questionsDelta = 1,
                    correctDelta = if (result.awardedMarks >= result.maxMarks * 0.5) 1 else 0,
                    minutesDelta = 5,
                    targetExam = examTrack.ifBlank { state.defaultExamTrack },
                    displayNameFallback = state.displayName,
                    photoUrlFallback = state.photoUrl
                )
                _uiState.update { it.copy(activeEvaluation = result, evaluatorLoading = false) }
            } catch (e: Exception) {
                val msg = AiErrorFormatter.format(e, state.language, "Could not evaluate answer.")
                _uiState.update { it.copy(evaluatorLoading = false, evaluatorError = msg) }
            }
        }
    }

    fun selectEvaluation(eval: AnswerEvaluation) {
        _uiState.update { it.copy(activeEvaluation = eval) }
    }

    fun deleteEvaluation(evalId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteAnswerEvaluation(evalId)
            if (_uiState.value.activeEvaluation?.id == evalId) {
                _uiState.update { it.copy(activeEvaluation = null) }
            }
        }
    }

    // =========================================================================
    // 9. Daily Current Affairs
    // =========================================================================

    fun loadDailyCurrentAffairs(examFocus: String = "UPSC & SSC") {
        val state = _uiState.value
        _uiState.update { it.copy(currentAffairsLoading = true, currentAffairsError = null) }
        viewModelScope.launch {
            try {
                val digest = geminiRepo.fetchDailyCurrentAffairs(
                    examFocus = examFocus.ifBlank { state.defaultExamTrack },
                    language = state.language
                )
                _uiState.update { it.copy(currentAffairsDigest = digest, currentAffairsLoading = false) }
            } catch (e: Exception) {
                val msg = AiErrorFormatter.format(e, state.language, "Could not load Daily Current Affairs.")
                _uiState.update { it.copy(currentAffairsLoading = false, currentAffairsError = msg) }
            }
        }
    }

    fun submitCurrentAffairsQuiz(selectedIndices: Map<Int, Int>) {
        val digest = _uiState.value.currentAffairsDigest ?: return
        if (digest.quiz.isEmpty()) return
        var correct = 0
        var wrong = 0
        var skipped = 0
        val mistakes = mutableListOf<MistakeCaptureCandidate>()
        digest.quiz.forEachIndexed { idx, q ->
            val sel = selectedIndices[idx]
            when {
                sel == null -> skipped++
                sel == q.correctIndex -> correct++
                else -> {
                    wrong++
                    mistakes += MistakeCaptureCandidate(
                        questionText = q.question,
                        subject = "Current Affairs",
                        topic = digest.dateLabel,
                        sourceFeature = "CURRENT_AFFAIRS",
                        options = q.options,
                        selectedIndex = sel,
                        correctIndex = q.correctIndex,
                        selectedAnswer = q.options.getOrElse(sel) { "" },
                        correctAnswer = q.options.getOrElse(q.correctIndex) { "" },
                        baseExplanation = q.explanation
                    )
                }
            }
        }
        recordPracticeSession(
            sourceFeature = "CURRENT_AFFAIRS",
            examTrack = digest.examFocus,
            subject = "Current Affairs",
            topic = digest.dateLabel,
            totalQuestions = digest.quiz.size,
            correctCount = correct,
            wrongCount = wrong,
            skippedCount = skipped,
            scoredMarks = correct.toDouble(),
            maxMarks = digest.quiz.size.toDouble(),
            durationSeconds = digest.quiz.size * 30
        )
        captureMistakes(mistakes)
    }

    // =========================================================================
    // 10. Leaderboard & Friend Circles
    // =========================================================================

    fun toggleGlobalLeaderboardOptIn(optedIn: Boolean) {
        val state = _uiState.value
        viewModelScope.launch {
            firestoreRepo.setLeaderboardOptIn(
                optedIn = optedIn,
                displayName = state.displayName,
                photoUrl = state.photoUrl,
                targetExam = state.defaultExamTrack
            )
        }
    }

    fun createFriendCircle(name: String) {
        val state = _uiState.value
        _uiState.update { it.copy(circleLoading = true, circleError = null, circleStatusMessage = null) }
        viewModelScope.launch {
            val res = firestoreRepo.createFriendCircle(
                circleName = name,
                displayName = state.displayName,
                currentXp = state.userStats?.totalXp ?: 0
            )
            res.onSuccess { code ->
                _uiState.update {
                    it.copy(circleLoading = false, circleStatusMessage = "Circle created! Share code: $code")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(circleLoading = false, circleError = err.message ?: "Failed to create circle.")
                }
            }
        }
    }

    fun joinFriendCircle(code: String) {
        val state = _uiState.value
        _uiState.update { it.copy(circleLoading = true, circleError = null, circleStatusMessage = null) }
        viewModelScope.launch {
            val res = firestoreRepo.joinFriendCircle(
                rawInviteCode = code,
                displayName = state.displayName,
                currentXp = state.userStats?.totalXp ?: 0
            )
            res.onSuccess { normalized ->
                _uiState.update {
                    it.copy(circleLoading = false, circleStatusMessage = "Joined friend circle $normalized!")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(circleLoading = false, circleError = err.message ?: "Could not join circle.")
                }
            }
        }
    }

    override fun onCleared() {
        mockTimerJob?.cancel()
        questionGenJob?.cancel()
        voicePlayer.shutdown()
        super.onCleared()
    }
}
