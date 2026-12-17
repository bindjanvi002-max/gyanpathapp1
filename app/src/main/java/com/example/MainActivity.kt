package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ads.InterstitialAdManager
import com.example.data.FirestoreAcademicSuiteRepository
import com.example.data.FirestoreChapterNotesRepository
import com.example.data.FirestoreChapterTestRepository
import com.example.data.FirestoreMindMapRepository
import com.example.data.FirestorePageQuestionRepository
import com.example.data.FirestorePaperAnalysisRepository
import com.example.data.FirestoreStudyRepository
import com.example.data.GeminiAcademicSuiteRepository
import com.example.data.GeminiChapterNotesRepository
import com.example.data.GeminiChapterTestRepository
import com.example.data.GeminiHomeworkRepository
import com.example.data.GeminiMindMapRepository
import com.example.data.GeminiPageQuestionRepository
import com.example.data.GeminiPaperAnalysisRepository
import com.example.data.local.LOCAL_STUDENT_UID
import com.example.data.local.LocalStudentProfileStore
import com.example.legal.PrivacyPolicyData
import com.example.localization.academicSuiteStrings
import com.example.localization.chapterTestStringsFor
import com.example.localization.examStringsFor
import com.example.localization.mindMapStringsFor
import com.example.localization.pageExtractorStringsFor
import com.example.localization.paperAnalysisStringsFor
import com.example.localization.prepareNotesStringsFor
import com.example.localization.privacyAndNotificationStringsFor
import com.example.localization.stringsFor
import com.example.model.AppLanguage
import com.example.model.AsyncUiState
import com.example.model.CompetitiveExam
import com.example.model.InputSource
import com.example.model.MistakeCaptureCandidate
import com.example.model.PageQuestionFilter
import com.example.model.ThemeMode
import com.example.notifications.HinglishNotificationCatalog
import com.example.notifications.StudyNotificationManager
import com.example.notifications.StudyReminderPrefs
import com.example.ui.components.QuizDoubtAssistantBottomSheet
import com.example.ui.screens.AiPersonalTutorScreen
import com.example.ui.screens.AnswerEvaluatorScreen
import com.example.ui.screens.ChapterTestRunnerScreen
import com.example.ui.screens.ChapterTestSetupScreen
import com.example.ui.screens.DailyCurrentAffairsScreen
import com.example.ui.screens.ExamsCornerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LeaderboardStreaksScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MindMapSetupScreen
import com.example.ui.screens.MindMapViewerScreen
import com.example.ui.screens.MistakeNotebookScreen
import com.example.ui.screens.MockTestCentreScreen
import com.example.ui.screens.PageExtractorSetupScreen
import com.example.ui.screens.PageExtractorViewerScreen
import com.example.ui.screens.PaperAnalysisReportScreen
import com.example.ui.screens.PaperAnalysisScreen
import com.example.ui.screens.PerformanceAnalyticsScreen
import com.example.ui.screens.PrepareNotesSetupScreen
import com.example.ui.screens.PrepareNotesViewerScreen
import com.example.ui.screens.PrivacyPolicyScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.PyqPracticeScreen
import com.example.ui.screens.QuestionGeneratorScreen
import com.example.ui.screens.ScanScreen
import com.example.ui.screens.SmartRevisionScreen
import com.example.ui.screens.SmartStudyPlannerScreen
import com.example.ui.screens.SolutionWorkspaceScreen
import com.example.ui.screens.StudyHubScreen
import com.example.ui.screens.StudyHubToolId
import com.example.ui.screens.TimedMockQuizScreen
import com.example.ui.screens.TopicQuizScreen
import com.example.ui.screens.TypeQuestionScreen
import com.example.ui.theme.GyanPathTheme
import com.example.util.AcademicSuiteLogic
import com.example.util.BitmapUtils
import com.example.util.TutorVoicePlayer
import com.example.viewmodel.AcademicSuiteViewModel
import com.example.viewmodel.ChapterNotesViewModel
import com.example.viewmodel.ChapterTestViewModel
import com.example.viewmodel.GyanPathViewModel
import com.example.viewmodel.MindMapViewModel
import com.example.viewmodel.PageQuestionViewModel
import com.example.viewmodel.PaperAnalysisViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ROUTE_HOME = "home"
private const val ROUTE_SCAN = "scan"
private const val ROUTE_EXAMS = "exams"
private const val ROUTE_LIBRARY = "library"
private const val ROUTE_PROFILE = "profile"
private const val ROUTE_TYPE = "type_question"
private const val ROUTE_SOLUTION = "solution/{itemId}"
private const val ROUTE_PYQ = "exam_pyq"
private const val ROUTE_MOCK = "exam_mock"
private const val ROUTE_TOPIC_QUIZ = "topic_quiz"
private const val ROUTE_PAPER_ANALYSIS = "exam_paper_analysis"
private const val ROUTE_PAPER_REPORT = "exam_paper_report/{reportId}"
private const val ROUTE_CHAPTER_TEST_SETUP = "chapter_test_setup"
private const val ROUTE_CHAPTER_TEST_RUNNER = "chapter_test_runner/{testId}"
private const val ROUTE_MIND_MAP_SETUP = "mind_map_setup"
private const val ROUTE_MIND_MAP_VIEWER = "mind_map_viewer/{mapId}"
private const val ROUTE_PREPARE_NOTES_SETUP = "prepare_notes_setup"
private const val ROUTE_PREPARE_NOTES_VIEWER = "prepare_notes_viewer/{noteId}"
private const val ROUTE_PAGE_EXTRACTOR_SETUP = "page_extractor_setup"
private const val ROUTE_PAGE_EXTRACTOR_VIEWER = "page_extractor_viewer/{pageId}"
private const val ROUTE_PRIVACY_POLICY = "privacy_policy"
private const val ROUTE_STUDY_HUB = "study_hub"
private const val ROUTE_SUITE_TUTOR = "suite_tutor"
private const val ROUTE_SUITE_QGEN = "suite_qgen"
private const val ROUTE_SUITE_ANALYTICS = "suite_analytics"
private const val ROUTE_SUITE_PLANNER = "suite_planner"
private const val ROUTE_SUITE_REVISION = "suite_revision"
private const val ROUTE_SUITE_MISTAKES = "suite_mistakes"
private const val ROUTE_SUITE_MOCK_CENTRE = "suite_mock_centre"
private const val ROUTE_SUITE_EVALUATOR = "suite_evaluator"
private const val ROUTE_SUITE_CURRENT_AFFAIRS = "suite_current_affairs"
private const val ROUTE_SUITE_LEADERBOARD = "suite_leaderboard"

private data class TopNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    private var pendingNotificationTarget by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pendingNotificationTarget = intent?.getStringExtra(StudyNotificationManager.EXTRA_NAV_TARGET)

        enableEdgeToEdge()

        setContent {
            GyanPathRoot(
                pendingNotificationTarget = pendingNotificationTarget,
                onConsumeNotificationTarget = { pendingNotificationTarget = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(StudyNotificationManager.EXTRA_NAV_TARGET)?.let { target ->
            pendingNotificationTarget = target
        }
    }
}

@Composable
private fun GyanPathRoot(
    pendingNotificationTarget: String?,
    onConsumeNotificationTarget: () -> Unit,
) {
    GyanPathAppShell(
        pendingNotificationTarget = pendingNotificationTarget,
        onConsumeNotificationTarget = onConsumeNotificationTarget
    )
}

@Composable
private fun GyanPathAppShell(
    pendingNotificationTarget: String?,
    onConsumeNotificationTarget: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val profileStore = remember(appContext) { LocalStudentProfileStore(appContext) }
    val studentName by profileStore.displayName.collectAsStateWithLifecycle()
    val userId = LOCAL_STUDENT_UID

    val viewModel: GyanPathViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                GyanPathViewModel(
                    userId = userId,
                    studyRepository = FirestoreStudyRepository(appContext),
                    geminiRepository = GeminiHomeworkRepository(),
                    voicePlayer = TutorVoicePlayer(appContext)
                )
            }
        }
    )

    val paperViewModel: PaperAnalysisViewModel = viewModel(
        key = "paper_$userId",
        factory = viewModelFactory {
            initializer {
                PaperAnalysisViewModel(
                    userId = userId,
                    firestoreRepo = FirestorePaperAnalysisRepository(appContext),
                    geminiRepo = GeminiPaperAnalysisRepository()
                )
            }
        }
    )

    val chapterTestViewModel: ChapterTestViewModel = viewModel(
        key = "chapter_$userId",
        factory = viewModelFactory {
            initializer {
                ChapterTestViewModel(
                    userId = userId,
                    firestoreRepo = FirestoreChapterTestRepository(appContext),
                    geminiRepo = GeminiChapterTestRepository()
                )
            }
        }
    )

    val mindMapViewModel: MindMapViewModel = viewModel(
        key = "mindmap_$userId",
        factory = viewModelFactory {
            initializer {
                MindMapViewModel(
                    userId = userId,
                    firestoreRepo = FirestoreMindMapRepository(appContext),
                    geminiRepo = GeminiMindMapRepository()
                )
            }
        }
    )

    val chapterNotesViewModel: ChapterNotesViewModel = viewModel(
        key = "chapternotes_$userId",
        factory = viewModelFactory {
            initializer {
                ChapterNotesViewModel(
                    userId = userId,
                    firestoreRepo = FirestoreChapterNotesRepository(appContext),
                    geminiRepo = GeminiChapterNotesRepository()
                )
            }
        }
    )

    val pageViewModel: PageQuestionViewModel = viewModel(
        key = "pageq_$userId",
        factory = viewModelFactory {
            initializer {
                PageQuestionViewModel(
                    userId = userId,
                    firestoreRepo = FirestorePageQuestionRepository(appContext),
                    geminiRepo = GeminiPageQuestionRepository()
                )
            }
        }
    )

    val suiteViewModel: AcademicSuiteViewModel = viewModel(
        key = "suite_$userId",
        factory = viewModelFactory {
            initializer {
                AcademicSuiteViewModel(
                    userId = userId,
                    appContext = appContext,
                    firestoreRepo = FirestoreAcademicSuiteRepository(appContext),
                    geminiRepo = GeminiAcademicSuiteRepository(),
                    voicePlayer = TutorVoicePlayer(appContext)
                )
            }
        }
    )

    val itemsState by viewModel.itemsState.collectAsStateWithLifecycle()
    val language by viewModel.activeLanguage.collectAsStateWithLifecycle()
    val themeMode by viewModel.activeTheme.collectAsStateWithLifecycle()
    val targetExam by viewModel.activeTargetExam.collectAsStateWithLifecycle()
    val customExamName by viewModel.activeCustomExamName.collectAsStateWithLifecycle()
    val solverState by viewModel.solverState.collectAsStateWithLifecycle()
    val detailState by viewModel.detailState.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val pyqState by viewModel.pyqState.collectAsStateWithLifecycle()
    val topicQuizState by viewModel.topicQuizState.collectAsStateWithLifecycle()
    val mockState by viewModel.mockState.collectAsStateWithLifecycle()
    val deepReasoning by viewModel.deepReasoningMode.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val paperReportsState by paperViewModel.reportsState.collectAsStateWithLifecycle()
    val paperDraftState by paperViewModel.draftState.collectAsStateWithLifecycle()
    val paperOptimisticCompleted by paperViewModel.optimisticCompleted.collectAsStateWithLifecycle()
    val paperSyncingIds by paperViewModel.syncingReportIds.collectAsStateWithLifecycle()
    val paperGeneratingPredictedIds by paperViewModel.generatingPredictedIds.collectAsStateWithLifecycle()
    val paperSnackbar by paperViewModel.snackbarMessage.collectAsStateWithLifecycle()

    val chapterTestsState by chapterTestViewModel.testsState.collectAsStateWithLifecycle()
    val chapterDraftState by chapterTestViewModel.draftState.collectAsStateWithLifecycle()
    val chapterRunnerState by chapterTestViewModel.runnerState.collectAsStateWithLifecycle()
    val chapterSnackbar by chapterTestViewModel.snackbarMessage.collectAsStateWithLifecycle()

    val mindMapsState by mindMapViewModel.mapsState.collectAsStateWithLifecycle()
    val mindMapDraftState by mindMapViewModel.draftState.collectAsStateWithLifecycle()
    val mindMapSnackbar by mindMapViewModel.snackbarMessage.collectAsStateWithLifecycle()

    val chapterNotesState by chapterNotesViewModel.notesState.collectAsStateWithLifecycle()
    val chapterNotesDraftState by chapterNotesViewModel.draftState.collectAsStateWithLifecycle()
    val chapterNotesViewerState by chapterNotesViewModel.viewerState.collectAsStateWithLifecycle()
    val chapterNotesSnackbar by chapterNotesViewModel.snackbarMessage.collectAsStateWithLifecycle()

    val pageAnalysesState by pageViewModel.analysesState.collectAsStateWithLifecycle()
    val pageDraftState by pageViewModel.draftState.collectAsStateWithLifecycle()
    val pageFiltersMap by pageViewModel.filterByPageId.collectAsStateWithLifecycle()
    val pageOptimisticAnswersMap by pageViewModel.optimisticAnswersByPageId.collectAsStateWithLifecycle()
    val pageSourceBitmapsMap by pageViewModel.sourceBitmapByPageId.collectAsStateWithLifecycle()
    val pageSnackbar by pageViewModel.snackbarMessage.collectAsStateWithLifecycle()

    val suiteState by suiteViewModel.uiState.collectAsStateWithLifecycle()

    var prefilledPracticeTopic by remember { mutableStateOf<String?>(null) }

    val resolvedExamLabel = targetExam?.displayLabel(customExamName) ?: "JEE"
    LaunchedEffect(language, resolvedExamLabel, studentName) {
        suiteViewModel.updateUserContext(
            language = language,
            targetExam = resolvedExamLabel,
            displayName = studentName,
            photoUrl = ""
        )
    }

    // Auto-capture Topic Quiz completion -> Performance Analytics + Mistake Notebook
    var capturedTopicQuizKey by remember { mutableStateOf("") }
    LaunchedEffect(topicQuizState.submitted, topicQuizState.mcqs, topicQuizState.selectedAnswers) {
        if (!topicQuizState.submitted) {
            capturedTopicQuizKey = ""
        } else if (topicQuizState.mcqs.isNotEmpty()) {
            val key = "${topicQuizState.topic}_${topicQuizState.mcqs.size}_${topicQuizState.mcqs.firstOrNull()?.question?.take(24)}"
            if (key != capturedTopicQuizKey) {
                capturedTopicQuizKey = key
                var correct = 0
                var wrong = 0
                var skipped = 0
                val mistakes = mutableListOf<MistakeCaptureCandidate>()
                topicQuizState.mcqs.forEachIndexed { idx, q ->
                    val sel = topicQuizState.selectedAnswers[idx]
                    when {
                        sel == null -> skipped++
                        sel == q.correctIndex -> correct++
                        else -> {
                            wrong++
                            mistakes += MistakeCaptureCandidate(
                                questionText = q.question,
                                subject = topicQuizState.subject.ifBlank { "General" },
                                topic = topicQuizState.topic.ifBlank { "Topic Quiz" },
                                sourceFeature = "TOPIC_QUIZ",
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
                suiteViewModel.recordPracticeSession(
                    sourceFeature = "TOPIC_QUIZ",
                    examTrack = resolvedExamLabel,
                    subject = topicQuizState.subject.ifBlank { "General" },
                    topic = topicQuizState.topic,
                    totalQuestions = topicQuizState.mcqs.size,
                    correctCount = correct,
                    wrongCount = wrong,
                    skippedCount = skipped,
                    scoredMarks = correct.toDouble(),
                    maxMarks = topicQuizState.mcqs.size.toDouble(),
                    durationSeconds = (topicQuizState.mcqs.size * 30).coerceAtLeast(15)
                )
                suiteViewModel.captureMistakes(mistakes)
            }
        }
    }

    // Auto-capture Timed Mock completion -> Performance Analytics + Mistake Notebook
    var capturedTimedMockKey by remember { mutableStateOf("") }
    LaunchedEffect(mockState.submitted, mockState.questions, mockState.selectedAnswers) {
        if (!mockState.submitted) {
            capturedTimedMockKey = ""
        } else if (mockState.questions.isNotEmpty()) {
            val key = "${mockState.examLabel}_${mockState.topic}_${mockState.questions.size}_${mockState.totalSeconds}"
            if (key != capturedTimedMockKey) {
                capturedTimedMockKey = key
                var correct = 0
                var wrong = 0
                var skipped = 0
                val mistakes = mutableListOf<MistakeCaptureCandidate>()
                mockState.questions.forEachIndexed { idx, q ->
                    val sel = mockState.selectedAnswers[idx]
                    when {
                        sel == null -> skipped++
                        sel == q.correctIndex -> correct++
                        else -> {
                            wrong++
                            mistakes += MistakeCaptureCandidate(
                                questionText = q.question,
                                subject = mockState.examLabel,
                                topic = mockState.topic.ifBlank { "Timed Mock" },
                                sourceFeature = "TIMED_MOCK",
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
                val scored = (correct * mockState.exam.positiveMarks) - (wrong * mockState.exam.negativeMarks)
                val maxMarks = mockState.questions.size * mockState.exam.positiveMarks
                val elapsed = (mockState.totalSeconds - mockState.remainingSeconds).coerceAtLeast(15)
                suiteViewModel.recordPracticeSession(
                    sourceFeature = "TIMED_MOCK",
                    examTrack = mockState.examLabel,
                    subject = mockState.topic.ifBlank { mockState.examLabel },
                    topic = mockState.topic,
                    totalQuestions = mockState.questions.size,
                    correctCount = correct,
                    wrongCount = wrong,
                    skippedCount = skipped,
                    scoredMarks = scored,
                    maxMarks = maxMarks,
                    durationSeconds = elapsed
                )
                suiteViewModel.captureMistakes(mistakes)
            }
        }
    }

    // Auto-capture PYQ wrong answers immediately & batch analytics on full completion
    var capturedPyqAttemptKeys by remember { mutableStateOf(setOf<String>()) }
    var capturedPyqBatchKey by remember { mutableStateOf("") }
    LaunchedEffect(pyqState.questions, pyqState.selectedAnswers) {
        if (pyqState.questions.isEmpty() || pyqState.selectedAnswers.isEmpty()) {
            if (pyqState.selectedAnswers.isEmpty()) {
                capturedPyqBatchKey = ""
            }
            return@LaunchedEffect
        }
        val newMistakes = mutableListOf<MistakeCaptureCandidate>()
        val newKeys = mutableSetOf<String>()
        pyqState.selectedAnswers.forEach { (qIdx, selOpt) ->
            val q = pyqState.questions.getOrNull(qIdx) ?: return@forEach
            val key = "${q.id}_$selOpt"
            if (selOpt != q.correctIndex && key !in capturedPyqAttemptKeys) {
                newKeys += key
                newMistakes += MistakeCaptureCandidate(
                    questionText = q.questionText,
                    subject = pyqState.examLabel.ifBlank { resolvedExamLabel },
                    topic = q.topic.ifBlank { pyqState.topic },
                    sourceFeature = "PYQ_PRACTICE",
                    options = q.options,
                    selectedIndex = selOpt,
                    correctIndex = q.correctIndex,
                    selectedAnswer = q.options.getOrElse(selOpt) { "" },
                    correctAnswer = q.options.getOrElse(q.correctIndex) { "" },
                    baseExplanation = q.explanation
                )
            }
        }
        if (newMistakes.isNotEmpty()) {
            capturedPyqAttemptKeys = capturedPyqAttemptKeys + newKeys
            suiteViewModel.captureMistakes(newMistakes)
        }
        val batchKey = "${pyqState.topic}_${pyqState.questions.size}_${pyqState.questions.firstOrNull()?.id}"
        if (pyqState.selectedAnswers.size == pyqState.questions.size && batchKey != capturedPyqBatchKey) {
            capturedPyqBatchKey = batchKey
            var correct = 0
            var wrong = 0
            pyqState.questions.forEachIndexed { idx, q ->
                if (pyqState.selectedAnswers[idx] == q.correctIndex) correct++ else wrong++
            }
            suiteViewModel.recordPracticeSession(
                sourceFeature = "PYQ_PRACTICE",
                examTrack = pyqState.examLabel.ifBlank { resolvedExamLabel },
                subject = pyqState.topic.ifBlank { pyqState.examLabel },
                topic = pyqState.topic,
                totalQuestions = pyqState.questions.size,
                correctCount = correct,
                wrongCount = wrong,
                skippedCount = 0,
                scoredMarks = correct.toDouble(),
                maxMarks = pyqState.questions.size.toDouble(),
                durationSeconds = (pyqState.questions.size * 45).coerceAtLeast(20)
            )
        }
    }

    val strings = stringsFor(language)
    val suiteStrings = academicSuiteStrings(language)
    val examStrings = examStringsFor(language)
    val paperStrings = paperAnalysisStringsFor(language)
    val chapterStrings = chapterTestStringsFor(language)
    val mindMapStrings = mindMapStringsFor(language)
    val notesStrings = prepareNotesStringsFor(language)
    val pageStrings = pageExtractorStringsFor(language)
    val privacyStrings = privacyAndNotificationStringsFor(language)
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()

    // Hinglish daily study reminder preferences & permission tracking
    val reminderPrefs = remember(appContext) { StudyReminderPrefs(appContext) }
    var reminderConfig by remember { mutableStateOf(reminderPrefs.load()) }
    var hasNotifPermission by remember {
        mutableStateOf(StudyNotificationManager.areOsNotificationsEnabled(appContext))
    }
    var pendingNotifAction by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(targetExam) {
        reminderConfig = reminderPrefs.setTargetExamCode(targetExam?.shortName)
    }

    DisposableEffect(lifecycleOwner, appContext) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val enabledInOs = StudyNotificationManager.areOsNotificationsEnabled(appContext)
                hasNotifPermission = enabledInOs
                if (enabledInOs && reminderConfig.enabled) {
                    StudyNotificationManager.scheduleDailyReminder(
                        appContext,
                        reminderConfig.hour,
                        reminderConfig.minute
                    )
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingNotifAction
        pendingNotifAction = null
        val enabledInOs = granted && StudyNotificationManager.areOsNotificationsEnabled(appContext)
        hasNotifPermission = enabledInOs
        if (enabledInOs) {
            reminderPrefs.setPromptDismissed(true)
            reminderConfig = reminderPrefs.setEnabled(true)
            StudyNotificationManager.scheduleDailyReminder(
                appContext,
                reminderConfig.hour,
                reminderConfig.minute
            )
            if (action == "TEST") {
                val sent = StudyNotificationManager.showHinglishReminderNotification(
                    appContext,
                    isTestPreview = true
                )
                viewModel.showMessage(if (sent) privacyStrings.testSentMsg else privacyStrings.enabledMsg)
            } else {
                viewModel.showMessage(privacyStrings.enabledMsg)
            }
        } else {
            reminderConfig = reminderPrefs.setEnabled(false)
            StudyNotificationManager.cancelDailyReminder(appContext)
            viewModel.showMessage(privacyStrings.permissionDeniedMsg)
        }
    }

    val requestEnableReminders: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !StudyNotificationManager.hasNotificationPermission(appContext)
        ) {
            pendingNotifAction = "ENABLE"
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!NotificationManagerCompat.from(appContext).areNotificationsEnabled()) {
            reminderPrefs.setPromptDismissed(true)
            reminderConfig = reminderPrefs.setEnabled(true)
            StudyNotificationManager.openAppNotificationSettings(appContext)
        } else {
            reminderPrefs.setPromptDismissed(true)
            reminderConfig = reminderPrefs.setEnabled(true)
            StudyNotificationManager.scheduleDailyReminder(
                appContext,
                reminderConfig.hour,
                reminderConfig.minute
            )
            hasNotifPermission = StudyNotificationManager.areOsNotificationsEnabled(appContext)
            viewModel.showMessage(privacyStrings.enabledMsg)
        }
    }

    val sendTestHinglishNotification: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !StudyNotificationManager.hasNotificationPermission(appContext)
        ) {
            pendingNotifAction = "TEST"
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!StudyNotificationManager.areOsNotificationsEnabled(appContext)) {
            StudyNotificationManager.openAppNotificationSettings(appContext)
        } else {
            val sent = StudyNotificationManager.showHinglishReminderNotification(
                appContext,
                isTestPreview = true
            )
            viewModel.showMessage(if (sent) privacyStrings.testSentMsg else privacyStrings.permissionDeniedMsg)
        }
    }

    val copyPrivacyHtml: () -> Unit = {
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(
            ClipData.newPlainText(privacyStrings.htmlShareSubject, PrivacyPolicyData.buildPrivacyPolicyHtml())
        )
        viewModel.showMessage(privacyStrings.htmlCopiedMsg)
    }

    val sharePrivacyHtml: () -> Unit = {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, privacyStrings.htmlShareSubject)
            putExtra(Intent.EXTRA_TEXT, PrivacyPolicyData.buildPrivacyPolicyHtml())
        }
        runCatching {
            context.startActivity(Intent.createChooser(sendIntent, privacyStrings.shareHtmlBtn))
        }
    }

    LaunchedEffect(pendingNotificationTarget) {
        when (pendingNotificationTarget) {
            "paper_analysis" -> {
                navController.navigate(ROUTE_PAPER_ANALYSIS) { launchSingleTop = true }
                onConsumeNotificationTarget()
            }
            "exams" -> {
                navController.navigate(ROUTE_EXAMS) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
                onConsumeNotificationTarget()
            }
            "SMART_REVISION" -> {
                navController.navigate(ROUTE_SUITE_REVISION) { launchSingleTop = true }
                onConsumeNotificationTarget()
            }
            null -> Unit
            else -> onConsumeNotificationTarget()
        }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    LaunchedEffect(paperSnackbar) {
        val msg = paperSnackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        paperViewModel.consumeSnackbar()
    }

    LaunchedEffect(chapterSnackbar) {
        val msg = chapterSnackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        chapterTestViewModel.consumeSnackbar()
    }

    LaunchedEffect(mindMapSnackbar) {
        val msg = mindMapSnackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        mindMapViewModel.consumeSnackbar()
    }

    LaunchedEffect(chapterNotesSnackbar) {
        val msg = chapterNotesSnackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        chapterNotesViewModel.consumeSnackbar()
    }

    LaunchedEffect(pageSnackbar) {
        val msg = pageSnackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        pageViewModel.consumeSnackbar()
    }

    // Zero-permission Android Photo Picker for gallery images (Play Policy compliant).
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    BitmapUtils.decodeDownscaledBitmap(appContext, uri)
                }
                if (bitmap != null) {
                    viewModel.setPendingImage(bitmap, InputSource.GALLERY)
                    navController.navigate(ROUTE_SCAN) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                    }
                } else {
                    viewModel.showMessage("Could not load selected image.")
                }
            }
        }
    }

    val launchGalleryPicker: () -> Unit = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val navItems = listOf(
        TopNavItem(ROUTE_HOME, strings.navHome, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
        TopNavItem(ROUTE_SCAN, strings.navScan, Icons.Filled.CameraAlt, Icons.Outlined.CameraAlt, "nav_scan"),
        TopNavItem(ROUTE_EXAMS, examStrings.navExams, Icons.Filled.EmojiEvents, Icons.Outlined.EmojiEvents, "nav_exams"),
        TopNavItem(ROUTE_LIBRARY, strings.navLibrary, Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks, "nav_library"),
        TopNavItem(ROUTE_PROFILE, strings.navProfile, Icons.Filled.Person, Icons.Outlined.Person, "nav_profile"),
    )

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute in setOf(ROUTE_HOME, ROUTE_SCAN, ROUTE_EXAMS, ROUTE_LIBRARY, ROUTE_PROFILE)

    val navigateTopLevel: (String) -> Unit = { route ->
        if (route == ROUTE_SCAN &&
            currentRoute != ROUTE_SCAN &&
            solverState.pendingBitmap == null &&
            solverState.pendingExamLabel == null &&
            targetExam != null
        ) {
            val active = targetExam!!
            viewModel.setPendingExamContext(
                active.displayLabel(customExamName),
                active.promptDescription(customExamName)
            )
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val firstName = remember(studentName) {
        studentName.trim().substringBefore(" ").takeIf { it.isNotBlank() } ?: "Student"
    }

    GyanPathTheme(themeMode = themeMode, language = language) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (showTopLevelNav && !useRail) {
                        NavigationBar(windowInsets = WindowInsets.navigationBars) {
                            navItems.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showTopLevelNav && useRail) {
                        NavigationRail {
                            navItems.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_HOME,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(ROUTE_HOME) {
                            val dueCardsCount = remember(suiteState.flashcards) {
                                suiteState.flashcards.count { AcademicSuiteLogic.isCardDue(it) }
                            }
                            val unresolvedMistakesCount = remember(suiteState.mistakes) {
                                suiteState.mistakes.count { !it.resolved }
                            }
                            HomeScreen(
                                userFirstName = firstName,
                                language = language,
                                strings = strings,
                                chapterStrings = chapterStrings,
                                mindMapStrings = mindMapStrings,
                                notesStrings = notesStrings,
                                privacyStrings = privacyStrings,
                                suiteStrings = suiteStrings,
                                userStats = suiteState.userStats,
                                dueFlashcardsCount = dueCardsCount,
                                unresolvedMistakesCount = unresolvedMistakesCount,
                                itemsState = itemsState,
                                showNotificationPrompt = !reminderConfig.promptDismissed && (!reminderConfig.enabled || !hasNotifPermission),
                                sampleReminderCopy = HinglishNotificationCatalog.pickMessage(targetExam?.shortName, 0).message,
                                onAllowReminders = requestEnableReminders,
                                onDismissReminderPrompt = {
                                    reminderConfig = reminderPrefs.setPromptDismissed(true)
                                },
                                onLanguageSelected = { viewModel.setLanguage(it) },
                                onScanClick = {
                                    val active = targetExam
                                    viewModel.setPendingExamContext(
                                        active?.displayLabel(customExamName),
                                        active?.promptDescription(customExamName)
                                    )
                                    viewModel.clearPendingImage()
                                    navigateTopLevel(ROUTE_SCAN)
                                },
                                onGalleryClick = {
                                    val active = targetExam
                                    viewModel.setPendingExamContext(
                                        active?.displayLabel(customExamName),
                                        active?.promptDescription(customExamName)
                                    )
                                    launchGalleryPicker()
                                },
                                onTypeClick = {
                                    val active = targetExam
                                    viewModel.setPendingExamContext(
                                        active?.displayLabel(customExamName),
                                        active?.promptDescription(customExamName)
                                    )
                                    viewModel.clearSolveError()
                                    navController.navigate(ROUTE_TYPE)
                                },
                                onOpenStudyHub = {
                                    navController.navigate(ROUTE_STUDY_HUB)
                                },
                                onOpenLeaderboard = {
                                    navController.navigate(ROUTE_SUITE_LEADERBOARD)
                                },
                                onTopicQuizClick = {
                                    navController.navigate(ROUTE_TOPIC_QUIZ)
                                },
                                onChapterTestClick = {
                                    navController.navigate(ROUTE_CHAPTER_TEST_SETUP)
                                },
                                onMindMapsClick = {
                                    navController.navigate(ROUTE_MIND_MAP_SETUP)
                                },
                                onPrepareNotesClick = {
                                    navController.navigate(ROUTE_PREPARE_NOTES_SETUP)
                                },
                                onOpenLibrary = { navigateTopLevel(ROUTE_LIBRARY) },
                                onOpenItem = { id ->
                                    viewModel.clearDetailErrors()
                                    navController.navigate("solution/$id")
                                },
                                onToggleBookmark = { item ->
                                    viewModel.toggleBookmark(item, strings.bookmarkSaved, strings.bookmarkRemoved)
                                }
                            )
                        }

                        composable(ROUTE_SCAN) {
                            ScanScreen(
                                solverState = solverState,
                                defaultLanguage = language,
                                strings = strings,
                                examStrings = examStrings,
                                onCapturedBitmap = { bmp, src -> viewModel.setPendingImage(bmp, src) },
                                onApplyAdjustedBitmap = { adjusted -> viewModel.applyAdjustedBitmap(adjusted) },
                                onOpenCropAdjust = { viewModel.openCropAdjust() },
                                onCancelCropAdjust = { viewModel.cancelCropAdjust() },
                                onClearPending = { viewModel.clearPendingImage() },
                                onClearExamMode = { viewModel.setPendingExamContext(null, null) },
                                onPickFromGallery = launchGalleryPicker,
                                onOpenTypeScreen = {
                                    viewModel.clearSolveError()
                                    navController.navigate(ROUTE_TYPE)
                                },
                                onSolvePending = { hint, targetLang ->
                                    viewModel.solvePendingImage(hint, targetLang) { newId ->
                                        viewModel.clearDetailErrors()
                                        navController.navigate("solution/$newId")
                                    }
                                },
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                onToggleVerifyWithSearch = { viewModel.setVerifyWithSearch(it) }
                            )
                        }

                        composable(ROUTE_EXAMS) {
                            LaunchedEffect(Unit) {
                                InterstitialAdManager.preloadIfNeeded(appContext)
                            }
                            ExamsCornerScreen(
                                targetExam = targetExam,
                                customExamName = customExamName,
                                itemsState = itemsState,
                                strings = strings,
                                examStrings = examStrings,
                                paperStrings = paperStrings,
                                chapterStrings = chapterStrings,
                                mindMapStrings = mindMapStrings,
                                notesStrings = notesStrings,
                                pageStrings = pageStrings,
                                suiteStrings = suiteStrings,
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                onSaveTargetExam = { exam, custom -> viewModel.saveTargetExam(exam, custom) },
                                onScanDoubt = { label, desc ->
                                    viewModel.setPendingExamContext(label, desc)
                                    viewModel.clearPendingImage()
                                    navigateTopLevel(ROUTE_SCAN)
                                },
                                onGalleryDoubt = { label, desc ->
                                    viewModel.setPendingExamContext(label, desc)
                                    launchGalleryPicker()
                                },
                                onTypeDoubt = { label, desc ->
                                    viewModel.setPendingExamContext(label, desc)
                                    viewModel.clearSolveError()
                                    navController.navigate(ROUTE_TYPE)
                                },
                                onOpenPyq = {
                                    prefilledPracticeTopic = null
                                    navController.navigate(ROUTE_PYQ)
                                },
                                onOpenTimedMock = {
                                    prefilledPracticeTopic = null
                                    navController.navigate(ROUTE_MOCK)
                                },
                                onOpenMockCentre = {
                                    navController.navigate(ROUTE_SUITE_MOCK_CENTRE)
                                },
                                onOpenAnswerEvaluator = {
                                    navController.navigate(ROUTE_SUITE_EVALUATOR)
                                },
                                onOpenCurrentAffairs = {
                                    navController.navigate(ROUTE_SUITE_CURRENT_AFFAIRS)
                                },
                                onOpenTopicQuiz = {
                                    navController.navigate(ROUTE_TOPIC_QUIZ)
                                },
                                onOpenChapterTest = {
                                    navController.navigate(ROUTE_CHAPTER_TEST_SETUP)
                                },
                                onOpenMindMaps = {
                                    navController.navigate(ROUTE_MIND_MAP_SETUP)
                                },
                                onOpenPrepareNotes = {
                                    chapterNotesViewModel.prefillClassOrExamIfEmpty(
                                        targetExam?.displayLabel(customExamName)
                                    )
                                    navController.navigate(ROUTE_PREPARE_NOTES_SETUP)
                                },
                                onOpenPageExtractor = {
                                    pageViewModel.prefillExamIfDefault(
                                        targetExam?.shortName
                                    )
                                    navController.navigate(ROUTE_PAGE_EXTRACTOR_SETUP)
                                },
                                onOpenPaperAnalysis = {
                                    navController.navigate(ROUTE_PAPER_ANALYSIS)
                                },
                                onOpenItem = { id ->
                                    viewModel.clearDetailErrors()
                                    navController.navigate("solution/$id")
                                },
                                onToggleBookmark = { item ->
                                    viewModel.toggleBookmark(item, strings.bookmarkSaved, strings.bookmarkRemoved)
                                }
                            )
                        }

                        composable(ROUTE_CHAPTER_TEST_SETUP) {
                            LaunchedEffect(Unit) {
                                InterstitialAdManager.preloadIfNeeded(appContext)
                            }
                            ChapterTestSetupScreen(
                                draftState = chapterDraftState,
                                testsState = chapterTestsState,
                                strings = strings,
                                chapterStrings = chapterStrings,
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                onBack = { navController.popBackStack() },
                                onChapterTitleChange = { chapterTestViewModel.updateChapterTitleHint(it) },
                                onSubjectChange = { chapterTestViewModel.updateSubjectHint(it) },
                                onClassOrExamChange = { chapterTestViewModel.updateClassOrExamHint(it) },
                                onSelectScoringMode = { chapterTestViewModel.selectScoringMode(it) },
                                onSelectDifficulty = { chapterTestViewModel.selectDifficulty(it) },
                                onImportPdfs = { uris ->
                                    chapterTestViewModel.importPdfUris(appContext, uris, chapterStrings.sizeLimitExceeded)
                                },
                                onImportPhotos = { uris ->
                                    chapterTestViewModel.importPhotoUris(appContext, uris, chapterStrings.sizeLimitExceeded)
                                },
                                onRemovePdf = { chapterTestViewModel.removePdf(it) },
                                onRemovePhoto = { chapterTestViewModel.removePhoto(it) },
                                onPastedTextChange = { chapterTestViewModel.updatePastedText(it) },
                                onClearDraft = { chapterTestViewModel.clearDraftAttachments() },
                                onGenerateClick = {
                                    if (chapterDraftState.hasAnyInput && !chapterDraftState.isGenerating) {
                                        InterstitialAdManager.showInterstitialIfAvailable(context)
                                    }
                                    chapterTestViewModel.generateChapterTest(
                                        cacheDir = appContext.cacheDir,
                                        language = language,
                                        deepReasoning = deepReasoning
                                    ) { newTestId ->
                                        navController.navigate("chapter_test_runner/$newTestId")
                                    }
                                },
                                onOpenTest = { paper ->
                                    chapterTestViewModel.openTestPaper(paper)
                                    navController.navigate("chapter_test_runner/${paper.id}")
                                },
                                onDeleteTest = { testId ->
                                    chapterTestViewModel.deleteTestPaper(testId, chapterStrings.testDeleted)
                                }
                            )
                        }

                        composable(
                            route = ROUTE_CHAPTER_TEST_RUNNER,
                            arguments = listOf(navArgument("testId") { type = NavType.StringType })
                        ) { entry ->
                            val testId = entry.arguments?.getString("testId").orEmpty()
                            val allTests = (chapterTestsState as? AsyncUiState.Success)?.data.orEmpty()
                            val paper = allTests.firstOrNull { it.id == testId }

                            var wasUngraded by remember(testId) { mutableStateOf(false) }
                            LaunchedEffect(paper?.id, paper?.graded) {
                                if (paper != null && !paper.graded) {
                                    wasUngraded = true
                                } else if (paper != null && paper.graded && wasUngraded) {
                                    wasUngraded = false
                                    val mcqs = paper.questions.filter { it.isMcq() }
                                    if (mcqs.isNotEmpty()) {
                                        var correct = 0
                                        var wrong = 0
                                        var skipped = 0
                                        val mistakes = mutableListOf<MistakeCaptureCandidate>()
                                        mcqs.forEach { q ->
                                            val sel = paper.submittedMcqAnswers[q.id]
                                            when {
                                                sel == null -> skipped++
                                                sel == q.correctOptionIndex -> correct++
                                                else -> {
                                                    wrong++
                                                    mistakes += MistakeCaptureCandidate(
                                                        questionText = q.prompt,
                                                        subject = paper.subject,
                                                        topic = paper.title,
                                                        sourceFeature = "CHAPTER_TEST",
                                                        options = q.options,
                                                        selectedIndex = sel,
                                                        correctIndex = q.correctOptionIndex,
                                                        selectedAnswer = q.options.getOrElse(sel) { "" },
                                                        correctAnswer = q.options.getOrElse(q.correctOptionIndex) { "" },
                                                        baseExplanation = q.modelAnswer.ifBlank { q.hint }
                                                    )
                                                }
                                            }
                                        }
                                        suiteViewModel.recordPracticeSession(
                                            sourceFeature = "CHAPTER_TEST",
                                            examTrack = resolvedExamLabel,
                                            subject = paper.subject,
                                            topic = paper.title,
                                            totalQuestions = paper.questions.size.coerceAtLeast(1),
                                            correctCount = correct,
                                            wrongCount = wrong,
                                            skippedCount = skipped,
                                            scoredMarks = paper.totalAwardedMarks,
                                            maxMarks = paper.totalMarks.toDouble().coerceAtLeast(1.0),
                                            durationSeconds = (paper.questions.size * 45).coerceAtLeast(30)
                                        )
                                        suiteViewModel.captureMistakes(mistakes)
                                    }
                                }
                            }

                            DisposableEffect(testId) {
                                onDispose { viewModel.stopVoicePlayback() }
                            }

                            ChapterTestRunnerScreen(
                                paper = paper,
                                runnerState = chapterRunnerState,
                                voiceState = voiceState,
                                strings = strings,
                                chapterStrings = chapterStrings,
                                onOpenPaper = { chapterTestViewModel.openTestPaper(it) },
                                onBack = { navController.popBackStack() },
                                onSelectSection = { chapterTestViewModel.selectRunnerSection(it) },
                                onSelectMcqFilter = { chapterTestViewModel.selectMcqFilter(it) },
                                onSelectMcqOption = { qId, opt ->
                                    chapterTestViewModel.selectMcqOption(qId, opt)
                                },
                                onClearMcqOption = { qId ->
                                    chapterTestViewModel.clearMcqOption(qId)
                                },
                                onTextAnswerChange = { qId, txt ->
                                    chapterTestViewModel.updateTextAnswer(qId, txt)
                                },
                                onToggleHint = { qId -> chapterTestViewModel.toggleHint(qId) },
                                onToggleAnswerKeyPreview = { chapterTestViewModel.toggleAnswerKeyPreview() },
                                onSubmitAndGrade = { targetPaper ->
                                    chapterTestViewModel.submitAndGrade(
                                        paper = targetPaper,
                                        language = language,
                                        deepReasoning = deepReasoning,
                                        blankNotice = chapterStrings.noAnswerSubmitted
                                    )
                                },
                                onRetakeTest = { targetPaper ->
                                    chapterTestViewModel.retakeTest(targetPaper)
                                },
                                onSelectSpeechLanguage = { lang -> viewModel.setSpeechLanguage(lang) },
                                onSpeakOrToggle = { speechId, rawText, contentLang ->
                                    viewModel.speakOrToggleContent(speechId, rawText, contentLang)
                                },
                                onOpenDoubtAssistant = { ctx ->
                                    viewModel.openQuizDoubtAssistant(ctx)
                                }
                            )
                        }

                        composable(ROUTE_MIND_MAP_SETUP) {
                            LaunchedEffect(Unit) {
                                InterstitialAdManager.preloadIfNeeded(appContext)
                            }
                            MindMapSetupScreen(
                                draftState = mindMapDraftState,
                                mapsState = mindMapsState,
                                strings = strings,
                                mindMapStrings = mindMapStrings,
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                onBack = { navController.popBackStack() },
                                onTopicTitleChange = { mindMapViewModel.updateTopicTitleHint(it) },
                                onSubjectChange = { mindMapViewModel.updateSubjectHint(it) },
                                onImportPdfs = { uris ->
                                    mindMapViewModel.importPdfUris(appContext, uris, mindMapStrings.sizeLimitExceeded)
                                },
                                onImportPhotos = { uris ->
                                    mindMapViewModel.importPhotoUris(appContext, uris, mindMapStrings.sizeLimitExceeded)
                                },
                                onRemovePdf = { mindMapViewModel.removePdf(it) },
                                onRemovePhoto = { mindMapViewModel.removePhoto(it) },
                                onPastedTextChange = { mindMapViewModel.updatePastedText(it) },
                                onClearDraft = { mindMapViewModel.clearDraftAttachments() },
                                onGenerateClick = {
                                    if (mindMapDraftState.hasAnyInput && !mindMapDraftState.isGenerating) {
                                        InterstitialAdManager.showInterstitialIfAvailable(context)
                                    }
                                    mindMapViewModel.generateMindMap(
                                        cacheDir = appContext.cacheDir,
                                        language = language,
                                        deepReasoning = deepReasoning,
                                        noInputError = mindMapStrings.noInputError
                                    ) { newMapId ->
                                        navController.navigate("mind_map_viewer/$newMapId")
                                    }
                                },
                                onOpenMap = { doc ->
                                    navController.navigate("mind_map_viewer/${doc.id}")
                                },
                                onDeleteMap = { mapId ->
                                    mindMapViewModel.deleteMindMap(mapId, mindMapStrings.mapDeleted)
                                }
                            )
                        }

                        composable(
                            route = ROUTE_MIND_MAP_VIEWER,
                            arguments = listOf(navArgument("mapId") { type = NavType.StringType })
                        ) { entry ->
                            val mapId = entry.arguments?.getString("mapId").orEmpty()
                            val allMaps = (mindMapsState as? AsyncUiState.Success)?.data.orEmpty()
                            val activeMap = allMaps.firstOrNull { it.id == mapId }

                            DisposableEffect(mapId) {
                                onDispose { viewModel.stopVoicePlayback() }
                            }

                            MindMapViewerScreen(
                                map = activeMap,
                                voiceState = voiceState,
                                strings = strings,
                                mindMapStrings = mindMapStrings,
                                onBack = { navController.popBackStack() },
                                onSpeakOrToggle = { speechId, rawText, contentLang ->
                                    viewModel.speakOrToggleContent(speechId, rawText, contentLang)
                                },
                                onOpenDoubtAssistant = { ctx ->
                                    viewModel.openQuizDoubtAssistant(ctx)
                                }
                            )
                        }

                        composable(ROUTE_PREPARE_NOTES_SETUP) {
                            PrepareNotesSetupScreen(
                                draftState = chapterNotesDraftState,
                                notesState = chapterNotesState,
                                strings = strings,
                                notesStrings = notesStrings,
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                onBack = { navController.popBackStack() },
                                onChapterNameChange = { chapterNotesViewModel.updateChapterName(it) },
                                onSubjectChange = { chapterNotesViewModel.updateSubject(it) },
                                onClassOrExamChange = { chapterNotesViewModel.updateClassOrExam(it) },
                                onFocusHintChange = { chapterNotesViewModel.updateFocusHint(it) },
                                onGenerateClick = {
                                    chapterNotesViewModel.generateNotes(
                                        language = language,
                                        deepReasoning = deepReasoning,
                                        validationError = notesStrings.validationError
                                    ) { newNoteId ->
                                        navController.navigate("prepare_notes_viewer/$newNoteId")
                                    }
                                },
                                onOpenNote = { note ->
                                    navController.navigate("prepare_notes_viewer/${note.id}")
                                },
                                onDeleteNote = { noteId ->
                                    chapterNotesViewModel.deleteNote(noteId, notesStrings.noteDeleted)
                                }
                            )
                        }

                        composable(
                            route = ROUTE_PREPARE_NOTES_VIEWER,
                            arguments = listOf(navArgument("noteId") { type = NavType.StringType })
                        ) { entry ->
                            val noteId = entry.arguments?.getString("noteId").orEmpty()
                            val allNotes = (chapterNotesState as? AsyncUiState.Success)?.data.orEmpty()
                            val activeNotes = allNotes.firstOrNull { it.id == noteId }

                            DisposableEffect(noteId) {
                                onDispose { viewModel.stopVoicePlayback() }
                            }

                            PrepareNotesViewerScreen(
                                notes = activeNotes,
                                defaultLanguage = language,
                                viewerState = chapterNotesViewerState,
                                voiceState = voiceState,
                                strings = strings,
                                notesStrings = notesStrings,
                                onBack = { navController.popBackStack() },
                                onSelectTutorLanguage = { id, lang ->
                                    chapterNotesViewModel.selectTutorLanguage(id, lang)
                                },
                                onSelectDiagramNode = { id, nodeId ->
                                    chapterNotesViewModel.selectDiagramNode(id, nodeId)
                                },
                                onSpeakTutor = { speechId, script, lang ->
                                    viewModel.speakOrToggleContent(
                                        speechId = speechId,
                                        rawText = script,
                                        contentLanguage = lang,
                                        targetLanguage = lang
                                    )
                                },
                                onSendDoubt = { note, question, lang ->
                                    chapterNotesViewModel.sendDoubt(note, question, lang, deepReasoning)
                                },
                                onRetryDoubt = { note, lang ->
                                    chapterNotesViewModel.retryLastDoubt(note, lang, deepReasoning)
                                }
                            )
                        }

                        composable(ROUTE_PAGE_EXTRACTOR_SETUP) {
                            PageExtractorSetupScreen(
                                draftState = pageDraftState,
                                analysesState = pageAnalysesState,
                                strings = strings,
                                pageStrings = pageStrings,
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                onBack = { navController.popBackStack() },
                                onSelectExam = { pageViewModel.selectExamTrack(it) },
                                onTitleChange = { pageViewModel.updateTitleHint(it) },
                                onSubjectChange = { pageViewModel.updateSubjectHint(it) },
                                onOpenCamera = { pageViewModel.openCameraCapture() },
                                onCloseCamera = { pageViewModel.closeCameraCapture() },
                                onCameraCaptured = { bmp -> pageViewModel.onCameraCaptured(bmp) },
                                onOpenCropAdjust = { pageViewModel.openCropAdjust() },
                                onCancelCropAdjust = { pageViewModel.cancelCropAdjust() },
                                onApplyCropAdjust = { bmp -> pageViewModel.applyCropAdjust(bmp) },
                                onPickPhotoUri = { uri ->
                                    pageViewModel.importPhotoUri(appContext, uri, pageStrings.pageLoadError)
                                },
                                onPickPdfUri = { uri ->
                                    pageViewModel.importPdfUri(appContext, uri, pageStrings.pageLoadError)
                                },
                                onSelectPdfPage = { pageNum ->
                                    pageViewModel.selectPdfPage(pageNum, pageStrings.pageLoadError)
                                },
                                onClearPage = { pageViewModel.clearSelectedPage() },
                                onExtractClick = {
                                    pageViewModel.analyzeCurrentPage(
                                        language = language,
                                        deepReasoning = deepReasoning,
                                        noPageError = pageStrings.noPageSelectedError
                                    ) { newPageId ->
                                        navController.navigate("page_extractor_viewer/$newPageId")
                                    }
                                },
                                onOpenAnalysis = { analysis ->
                                    navController.navigate("page_extractor_viewer/${analysis.id}")
                                },
                                onDeleteAnalysis = { pageId ->
                                    pageViewModel.deleteAnalysis(pageId, pageStrings.deletedMsg)
                                }
                            )
                        }

                        composable(
                            route = ROUTE_PAGE_EXTRACTOR_VIEWER,
                            arguments = listOf(navArgument("pageId") { type = NavType.StringType })
                        ) { entry ->
                            val pageId = entry.arguments?.getString("pageId").orEmpty()
                            val allAnalyses = (pageAnalysesState as? AsyncUiState.Success)?.data.orEmpty()
                            val activeAnalysis = allAnalyses.firstOrNull { it.id == pageId }
                            val activeFilter = pageFiltersMap[pageId] ?: PageQuestionFilter.ALL
                            val mergedAnswers = pageOptimisticAnswersMap[pageId]
                                ?: activeAnalysis?.attemptedAnswers.orEmpty()

                            DisposableEffect(pageId) {
                                onDispose { viewModel.stopVoicePlayback() }
                            }

                            PageExtractorViewerScreen(
                                analysis = activeAnalysis,
                                activeFilter = activeFilter,
                                attemptedAnswers = mergedAnswers,
                                sourceBitmap = pageSourceBitmapsMap[pageId],
                                voiceState = voiceState,
                                strings = strings,
                                pageStrings = pageStrings,
                                onBack = { navController.popBackStack() },
                                onSelectFilter = { filter ->
                                    pageViewModel.selectFilter(pageId, filter)
                                },
                                onSelectOption = { questionId, optIndex ->
                                    activeAnalysis?.let { analysis ->
                                        pageViewModel.selectOption(analysis, questionId, optIndex)
                                        val q = analysis.questions.firstOrNull { it.id == questionId }
                                        if (q != null && optIndex != q.correctIndex) {
                                            suiteViewModel.captureMistakes(
                                                listOf(
                                                    MistakeCaptureCandidate(
                                                        questionText = q.questionText,
                                                        subject = analysis.subject,
                                                        topic = analysis.title,
                                                        sourceFeature = "PAGE_EXTRACTOR",
                                                        options = q.options,
                                                        selectedIndex = optIndex,
                                                        correctIndex = q.correctIndex,
                                                        selectedAnswer = q.options.getOrElse(optIndex) { "" },
                                                        correctAnswer = q.options.getOrElse(q.correctIndex) { "" },
                                                        baseExplanation = q.explanation.ifBlank { q.trapNote }
                                                    )
                                                )
                                            )
                                        }
                                    }
                                },
                                onResetQuiz = {
                                    activeAnalysis?.let { pageViewModel.resetQuiz(it) }
                                },
                                onSpeakOrToggle = { speechId, rawText, contentLang ->
                                    viewModel.speakOrToggleContent(speechId, rawText, contentLang)
                                },
                                onOpenDoubtAssistant = { ctx ->
                                    viewModel.openQuizDoubtAssistant(ctx)
                                }
                            )
                        }

                        composable(ROUTE_PAPER_ANALYSIS) {
                            LaunchedEffect(Unit) {
                                InterstitialAdManager.preloadIfNeeded(appContext)
                            }
                            LaunchedEffect(targetExam, customExamName) {
                                paperViewModel.syncDefaultExamIfNeeded(targetExam, customExamName)
                            }
                            PaperAnalysisScreen(
                                draftState = paperDraftState,
                                reportsState = paperReportsState,
                                strings = strings,
                                paperStrings = paperStrings,
                                pageStrings = pageStrings,
                                onBack = { navController.popBackStack() },
                                onSelectExamTrack = { paperViewModel.selectExamTrack(it) },
                                onCustomExamNameChange = { paperViewModel.updateCustomExamName(it) },
                                onSubjectFocusChange = { paperViewModel.updateSubjectFocus(it) },
                                onSelectYearSpan = { paperViewModel.selectYearSpan(it) },
                                onCustomYearSpanChange = { paperViewModel.updateCustomYearSpan(it) },
                                onOpenCamera = { paperViewModel.openCamera() },
                                onCloseCamera = { paperViewModel.closeCamera() },
                                onCameraCaptured = { bmp ->
                                    paperViewModel.addCapturedPhoto(bmp, paperStrings.sizeLimitExceeded)
                                },
                                onImportPdfs = { uris ->
                                    paperViewModel.importPdfUris(appContext, uris, paperStrings.sizeLimitExceeded)
                                },
                                onImportPhotos = { uris ->
                                    paperViewModel.importPhotoUris(appContext, uris, paperStrings.sizeLimitExceeded)
                                },
                                onRemovePdf = { paperViewModel.removePdf(it) },
                                onRemovePhoto = { paperViewModel.removePhoto(it) },
                                onPastedTextChange = { paperViewModel.updatePastedText(it) },
                                onClearDraft = { paperViewModel.clearDraftAttachments() },
                                onPlanDaysChange = { paperViewModel.updatePlanDays(it) },
                                onDailyHoursChange = { paperViewModel.updateDailyHours(it) },
                                onAnalyzeClick = { resolvedSpan ->
                                    if (paperDraftState.canRunAnalysis) {
                                        InterstitialAdManager.showInterstitialIfAvailable(context)
                                    }
                                    paperViewModel.runAnalysis(
                                        cacheDir = appContext.cacheDir,
                                        language = language,
                                        resolvedYearSpanLabel = resolvedSpan,
                                        deepReasoning = deepReasoning
                                    ) { newReportId ->
                                        navController.navigate("exam_paper_report/$newReportId")
                                    }
                                },
                                onOpenReport = { reportId ->
                                    InterstitialAdManager.showInterstitialIfAvailable(context) {
                                        navController.navigate("exam_paper_report/$reportId")
                                    }
                                },
                                onDeleteReport = { reportId ->
                                    paperViewModel.deleteReport(reportId, paperStrings.reportDeleted)
                                },
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) }
                            )
                        }

                        composable(
                            route = ROUTE_PAPER_REPORT,
                            arguments = listOf(navArgument("reportId") { type = NavType.StringType })
                        ) { entry ->
                            val reportId = entry.arguments?.getString("reportId").orEmpty()
                            val allReports = (paperReportsState as? AsyncUiState.Success)?.data.orEmpty()
                            val report = allReports.firstOrNull { it.id == reportId }

                            PaperAnalysisReportScreen(
                                report = report,
                                completedIdsOverride = paperOptimisticCompleted[reportId],
                                strings = strings,
                                paperStrings = paperStrings,
                                onBack = { navController.popBackStack() },
                                onToggleTask = { target, taskId ->
                                    paperViewModel.toggleTaskCompleted(target, taskId)
                                },
                                onPracticePyq = { topic ->
                                    prefilledPracticeTopic = topic
                                    navController.navigate(ROUTE_PYQ)
                                },
                                onPracticeMock = { topic ->
                                    prefilledPracticeTopic = topic
                                    viewModel.resetMockQuiz()
                                    navController.navigate(ROUTE_MOCK)
                                },
                                isSyncingCloud = reportId in paperSyncingIds,
                                isGeneratingPredicted = reportId in paperGeneratingPredictedIds,
                                onRetryCloudSync = { target ->
                                    paperViewModel.retryPendingSync(
                                        report = target,
                                        syncedMsg = paperStrings.cloudSyncedMsg
                                    ) { newCloudId ->
                                        navController.navigate("exam_paper_report/$newCloudId") {
                                            popUpTo("exam_paper_report/${target.id}") { inclusive = true }
                                        }
                                    }
                                },
                                onGenerateMorePredicted = { target ->
                                    paperViewModel.generateMorePredictedQuestions(
                                        report = target,
                                        language = language,
                                        addedMsg = paperStrings.predictedAddedMsg
                                    )
                                }
                            )
                        }

                        composable(ROUTE_PYQ) {
                            val activeExam = targetExam ?: CompetitiveExam.JEE
                            DisposableEffect(Unit) {
                                onDispose { viewModel.stopVoicePlayback() }
                            }
                            PyqPracticeScreen(
                                exam = activeExam,
                                customExamName = customExamName,
                                pyqState = pyqState,
                                voiceState = voiceState,
                                quizLanguage = language,
                                strings = strings,
                                examStrings = examStrings,
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                initialTopic = prefilledPracticeTopic,
                                onBack = { navController.popBackStack() },
                                onGenerate = { topic, diff, count, useWebSearch ->
                                    viewModel.generatePyqPractice(
                                        exam = activeExam,
                                        customName = customExamName,
                                        topic = topic,
                                        difficultyFilter = diff,
                                        questionCount = count,
                                        useWebSearch = useWebSearch,
                                        language = language
                                    )
                                },
                                onSelectOption = { qIdx, oIdx -> viewModel.selectPyqOption(qIdx, oIdx) },
                                onClearOption = { qIdx -> viewModel.clearPyqOption(qIdx) },
                                onResetAnswers = { viewModel.resetPyqAnswers() },
                                onSaveQuestion = { pyq, label ->
                                    viewModel.savePyqToLibrary(pyq, label, strings.bookmarkSaved)
                                },
                                onSpeakOrToggle = { speechId, rawText, contentLang ->
                                    viewModel.speakOrToggleContent(speechId, rawText, contentLang)
                                },
                                onOpenDoubtAssistant = { ctx ->
                                    viewModel.openQuizDoubtAssistant(ctx)
                                }
                            )
                        }

                        composable(ROUTE_TOPIC_QUIZ) {
                            LaunchedEffect(Unit) {
                                InterstitialAdManager.preloadIfNeeded(appContext)
                            }
                            DisposableEffect(Unit) {
                                onDispose { viewModel.stopVoicePlayback() }
                            }
                            TopicQuizScreen(
                                quizState = topicQuizState,
                                voiceState = voiceState,
                                quizLanguage = language,
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                strings = strings,
                                onBack = { navController.popBackStack() },
                                onGenerate = { topic, subject, difficulty, count, useWebSearch ->
                                    if (topic.isNotBlank() && !topicQuizState.isGenerating) {
                                        InterstitialAdManager.showInterstitialIfAvailable(context)
                                    }
                                    viewModel.generateTopicQuiz(
                                        topic = topic,
                                        subject = subject,
                                        difficulty = difficulty,
                                        count = count,
                                        useWebSearch = useWebSearch,
                                        language = language
                                    )
                                },
                                onSelectOption = { qIdx, optIdx ->
                                    viewModel.selectTopicQuizOption(qIdx, optIdx)
                                },
                                onRetake = { viewModel.retakeTopicQuiz() },
                                onResetToSetup = { viewModel.resetTopicQuiz() },
                                onSpeakOrToggle = { speechId, rawText, contentLang ->
                                    viewModel.speakOrToggleContent(speechId, rawText, contentLang)
                                },
                                onOpenDoubtAssistant = { ctx ->
                                    viewModel.openQuizDoubtAssistant(ctx)
                                }
                            )
                        }

                        composable(ROUTE_MOCK) {
                            val activeExam = targetExam ?: CompetitiveExam.JEE
                            LaunchedEffect(Unit) {
                                InterstitialAdManager.preloadIfNeeded(appContext)
                            }
                            DisposableEffect(Unit) {
                                onDispose { viewModel.stopVoicePlayback() }
                            }
                            TimedMockQuizScreen(
                                exam = activeExam,
                                customExamName = customExamName,
                                mockState = mockState,
                                voiceState = voiceState,
                                quizLanguage = language,
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                strings = strings,
                                examStrings = examStrings,
                                initialTopic = prefilledPracticeTopic,
                                onBack = { navController.popBackStack() },
                                onStartMock = { topic, count, difficulty, useWebSearch ->
                                    if (!mockState.isGenerating) {
                                        InterstitialAdManager.showInterstitialIfAvailable(context)
                                    }
                                    viewModel.startTimedMockQuiz(
                                        exam = activeExam,
                                        customName = customExamName,
                                        topic = topic,
                                        questionCount = count,
                                        difficulty = difficulty,
                                        useWebSearch = useWebSearch,
                                        language = language
                                    )
                                },
                                onSelectOption = { qIdx, optIdx -> viewModel.selectMockOption(qIdx, optIdx) },
                                onClearOption = { qIdx -> viewModel.clearMockOption(qIdx) },
                                onSubmit = { viewModel.submitMockQuiz() },
                                onReset = { viewModel.resetMockQuiz() },
                                onSpeakOrToggle = { speechId, rawText, contentLang ->
                                    viewModel.speakOrToggleContent(speechId, rawText, contentLang)
                                },
                                onOpenDoubtAssistant = { ctx ->
                                    viewModel.openQuizDoubtAssistant(ctx)
                                }
                            )
                        }

                        composable(ROUTE_TYPE) {
                            TypeQuestionScreen(
                                solverState = solverState,
                                defaultLanguage = language,
                                strings = strings,
                                examLabel = solverState.pendingExamLabel,
                                examStrings = examStrings,
                                onClearExamMode = { viewModel.setPendingExamContext(null, null) },
                                onBack = { navController.popBackStack() },
                                onSolve = { text, subject, targetLang ->
                                    viewModel.solveTypedQuestion(
                                        questionText = text,
                                        subjectHint = subject,
                                        language = targetLang,
                                        examLabel = solverState.pendingExamLabel,
                                        examDescription = solverState.pendingExamDescription
                                    ) { newId ->
                                        viewModel.clearDetailErrors()
                                        navController.navigate("solution/$newId") {
                                            popUpTo(ROUTE_TYPE) { inclusive = true }
                                        }
                                    }
                                },
                                deepReasoning = deepReasoning,
                                onToggleDeepReasoning = { viewModel.setDeepReasoningMode(it) },
                                onToggleVerifyWithSearch = { viewModel.setVerifyWithSearch(it) }
                            )
                        }

                        composable(
                            route = ROUTE_SOLUTION,
                            arguments = listOf(navArgument("itemId") { type = NavType.StringType })
                        ) { entry ->
                            val itemId = entry.arguments?.getString("itemId").orEmpty()
                            val allItems = (itemsState as? AsyncUiState.Success)?.data.orEmpty()
                            val item = allItems.firstOrNull { it.id == itemId }

                            DisposableEffect(itemId) {
                                onDispose { viewModel.stopVoicePlayback() }
                            }

                            SolutionWorkspaceScreen(
                                item = item,
                                detailState = detailState,
                                voiceState = voiceState,
                                strings = strings,
                                examStrings = examStrings,
                                onBack = { navController.popBackStack() },
                                onToggleBookmark = { target ->
                                    viewModel.toggleBookmark(target, strings.bookmarkSaved, strings.bookmarkRemoved)
                                },
                                onReExplainInLanguage = { target, newLang ->
                                    viewModel.reExplainInLanguage(target, newLang)
                                },
                                onGenerateNotes = { target -> viewModel.generateShortNotes(target) },
                                onGenerateMcqs = { target, count, difficulty, useWebSearch ->
                                    viewModel.generateMcqs(target, count, difficulty, useWebSearch)
                                },
                                onRecordQuizScore = { id, score, total ->
                                    viewModel.recordQuizScore(id, score, total)
                                    if (total > 0) {
                                        suiteViewModel.recordPracticeSession(
                                            sourceFeature = "SOLUTION_QUIZ",
                                            examTrack = item?.examTrack ?: resolvedExamLabel,
                                            subject = item?.subject ?: "General",
                                            topic = item?.keyConcept?.take(40) ?: "Concept Quiz",
                                            totalQuestions = total,
                                            correctCount = score,
                                            wrongCount = (total - score).coerceAtLeast(0),
                                            skippedCount = 0,
                                            scoredMarks = score.toDouble(),
                                            maxMarks = total.toDouble(),
                                            durationSeconds = (total * 30).coerceAtLeast(15)
                                        )
                                    }
                                },
                                onSendFollowUp = { target, prompt, targetLang ->
                                    viewModel.sendFollowUp(target, prompt, targetLang)
                                },
                                onRetryFollowUp = { target ->
                                    viewModel.retryLastFollowUp(target)
                                },
                                onSelectSpeechLanguage = { lang ->
                                    viewModel.setSpeechLanguage(lang)
                                },
                                onToggleAutoRead = { enabled ->
                                    viewModel.toggleAutoReadReplies(enabled)
                                },
                                onSpeakOrToggle = { speechId, rawText, contentLang ->
                                    viewModel.speakOrToggleContent(speechId, rawText, contentLang)
                                },
                                onOpenDoubtAssistant = { ctx ->
                                    viewModel.openQuizDoubtAssistant(ctx)
                                },
                                onVerifyWithSearch = { target ->
                                    viewModel.verifyItemWithGoogleSearch(target, strings.searchVerifySuccessMsg)
                                }
                            )
                        }

                        composable(ROUTE_LIBRARY) {
                            LibraryScreen(
                                itemsState = itemsState,
                                filterState = filterState,
                                strings = strings,
                                examStrings = examStrings,
                                onSearchChange = { viewModel.updateSearchQuery(it) },
                                onSubjectSelect = { viewModel.selectSubjectFilter(it) },
                                onBookmarkedOnlyChange = { viewModel.setBookmarkedOnly(it) },
                                onExamOnlyChange = { viewModel.setExamOnly(it) },
                                onOpenItem = { id ->
                                    viewModel.clearDetailErrors()
                                    navController.navigate("solution/$id")
                                },
                                onToggleBookmark = { item ->
                                    viewModel.toggleBookmark(item, strings.bookmarkSaved, strings.bookmarkRemoved)
                                },
                                onDeleteItem = { item ->
                                    viewModel.deleteItem(item.id, strings.itemDeleted)
                                }
                            )
                        }

                        composable(ROUTE_PROFILE) {
                            ProfileScreen(
                                displayName = studentName,
                                language = language,
                                themeMode = themeMode,
                                targetExam = targetExam,
                                customExamName = customExamName,
                                strings = strings,
                                examStrings = examStrings,
                                privacyStrings = privacyStrings,
                                reminderConfig = reminderConfig,
                                hasNotificationPermission = hasNotifPermission,
                                onUpdateDisplayName = { newName ->
                                    profileStore.setDisplayName(newName)
                                },
                                onToggleReminders = { wantEnabled ->
                                    if (wantEnabled) {
                                        requestEnableReminders()
                                    } else {
                                        reminderConfig = reminderPrefs.setEnabled(false)
                                        StudyNotificationManager.cancelDailyReminder(appContext)
                                        viewModel.showMessage(privacyStrings.disabledMsg)
                                    }
                                },
                                onUpdateReminderTime = { hour, minute ->
                                    reminderConfig = reminderPrefs.setReminderTime(hour, minute)
                                    if (reminderConfig.enabled && hasNotifPermission) {
                                        StudyNotificationManager.scheduleDailyReminder(appContext, hour, minute)
                                    }
                                    val formatted = HinglishNotificationCatalog.formatTime12Hour(hour, minute)
                                    viewModel.showMessage("${privacyStrings.timeUpdatedPrefix} $formatted")
                                },
                                onSendTestNotification = sendTestHinglishNotification,
                                onOpenNotificationSettings = {
                                    StudyNotificationManager.openAppNotificationSettings(appContext)
                                },
                                onOpenPrivacyPolicy = {
                                    navController.navigate(ROUTE_PRIVACY_POLICY)
                                },
                                onCopyPrivacyHtml = copyPrivacyHtml,
                                onSharePrivacyHtml = sharePrivacyHtml,
                                onLanguageSelected = { viewModel.setLanguage(it) },
                                onThemeSelected = { viewModel.setThemeMode(it) },
                                onSaveTargetExam = { exam, custom -> viewModel.saveTargetExam(exam, custom) },
                                onShowMessage = { msg -> viewModel.showMessage(msg) }
                            )
                        }

                        composable(ROUTE_PRIVACY_POLICY) {
                            PrivacyPolicyScreen(
                                language = language,
                                privacyStrings = privacyStrings,
                                onBack = { navController.popBackStack() },
                                onMessage = { msg -> viewModel.showMessage(msg) }
                            )
                        }

                        composable(ROUTE_STUDY_HUB) {
                            val dueCardsCount = remember(suiteState.flashcards) {
                                suiteState.flashcards.count { AcademicSuiteLogic.isCardDue(it) }
                            }
                            val unresolvedMistakesCount = remember(suiteState.mistakes) {
                                suiteState.mistakes.count { !it.resolved }
                            }
                            StudyHubScreen(
                                strings = suiteStrings,
                                userStats = suiteState.userStats,
                                dueFlashcardsCount = dueCardsCount,
                                unresolvedMistakesCount = unresolvedMistakesCount,
                                onSelectTool = { toolId ->
                                    val route = when (toolId) {
                                        StudyHubToolId.PERSONAL_TUTOR -> ROUTE_SUITE_TUTOR
                                        StudyHubToolId.QUESTION_GENERATOR -> ROUTE_SUITE_QGEN
                                        StudyHubToolId.PERFORMANCE_ANALYTICS -> ROUTE_SUITE_ANALYTICS
                                        StudyHubToolId.SMART_PLANNER -> ROUTE_SUITE_PLANNER
                                        StudyHubToolId.SMART_REVISION -> ROUTE_SUITE_REVISION
                                        StudyHubToolId.MISTAKE_NOTEBOOK -> ROUTE_SUITE_MISTAKES
                                        StudyHubToolId.MOCK_TEST_CENTRE -> ROUTE_SUITE_MOCK_CENTRE
                                        StudyHubToolId.ANSWER_EVALUATOR -> ROUTE_SUITE_EVALUATOR
                                        StudyHubToolId.DAILY_CURRENT_AFFAIRS -> ROUTE_SUITE_CURRENT_AFFAIRS
                                        StudyHubToolId.LEADERBOARD_STREAKS -> ROUTE_SUITE_LEADERBOARD
                                    }
                                    navController.navigate(route)
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_TUTOR) {
                            DisposableEffect(Unit) {
                                onDispose { viewModel.stopVoicePlayback() }
                            }
                            AiPersonalTutorScreen(
                                strings = suiteStrings,
                                language = language,
                                messages = suiteState.tutorMessages,
                                styleMode = suiteState.tutorStyle,
                                isSending = suiteState.tutorSending,
                                streamingMsgId = suiteState.tutorStreamingMsgId,
                                errorMessage = suiteState.tutorError,
                                speakingMsgId = suiteState.tutorSpeakingMsgId,
                                onSelectStyle = { suiteViewModel.setTutorStyle(it) },
                                onSendQuestion = { q, uri -> suiteViewModel.sendTutorQuestion(q, uri) },
                                onRetryLastQuestion = { suiteViewModel.retryLastTutorQuestion() },
                                onToggleVoice = { msg -> suiteViewModel.toggleTutorVoice(msg) },
                                onClearChat = { suiteViewModel.clearTutorChat() },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_QGEN) {
                            QuestionGeneratorScreen(
                                strings = suiteStrings,
                                questions = suiteState.generatedQuestions,
                                isLoading = suiteState.questionGenLoading,
                                errorMessage = suiteState.questionGenError,
                                initialSubject = suiteState.questionGenSubject,
                                initialChapter = suiteState.questionGenChapter,
                                targetCount = suiteState.questionGenTargetCount,
                                streamedCount = suiteState.questionGenProgressCount,
                                onGenerate = { subj, chap, diff, cnt, append ->
                                    suiteViewModel.generatePracticeQuestions(subj, chap, diff, cnt, append)
                                },
                                onSubmitQuiz = { qs, selected ->
                                    suiteViewModel.submitPracticeGeneratorAttempt(qs, selected)
                                    viewModel.showMessage("Saved to Performance Analytics & Mistake Notebook!")
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_ANALYTICS) {
                            PerformanceAnalyticsScreen(
                                strings = suiteStrings,
                                snapshot = suiteState.analytics,
                                logs = suiteState.performanceLogs,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_PLANNER) {
                            SmartStudyPlannerScreen(
                                strings = suiteStrings,
                                defaultExamTrack = suiteState.defaultExamTrack,
                                plans = suiteState.studyPlans,
                                isLoading = suiteState.plannerLoading,
                                errorMessage = suiteState.plannerError,
                                onGeneratePlan = { track, dateLabel, days, hours, weakRaw ->
                                    suiteViewModel.generateStudyPlan(track, dateLabel, days, hours, weakRaw)
                                },
                                onToggleTask = { plan, taskId ->
                                    suiteViewModel.togglePlanTask(plan, taskId)
                                },
                                onDeletePlan = { planId ->
                                    suiteViewModel.deleteStudyPlan(planId)
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_REVISION) {
                            SmartRevisionScreen(
                                strings = suiteStrings,
                                cards = suiteState.flashcards,
                                isGenerating = suiteState.flashcardsGenerating,
                                errorMessage = suiteState.flashcardError,
                                bannerMessage = suiteState.revisionBannerMessage,
                                onGenerateDeck = { subj, topic, cnt ->
                                    suiteViewModel.generateFlashcards(subj, topic, cnt)
                                },
                                onReviewCard = { card, grade ->
                                    suiteViewModel.reviewFlashcard(card, grade)
                                },
                                onDeleteCard = { cardId ->
                                    suiteViewModel.deleteFlashcard(cardId)
                                },
                                onScheduleReminder = {
                                    suiteViewModel.scheduleRevisionReminderNow()
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_MISTAKES) {
                            MistakeNotebookScreen(
                                strings = suiteStrings,
                                mistakes = suiteState.mistakes,
                                explainingId = suiteState.mistakeExplainingId,
                                errorMessage = suiteState.mistakeError,
                                onExplainDeeply = { entry ->
                                    suiteViewModel.explainMistakeDeeply(entry)
                                },
                                onToggleResolved = { entry ->
                                    suiteViewModel.toggleMistakeResolved(entry)
                                },
                                onSaveToFlashcard = { entry ->
                                    suiteViewModel.createFlashcardFromMistake(entry)
                                    viewModel.showMessage("Saved flashcard to Smart Revision!")
                                },
                                onDeleteMistake = { id ->
                                    suiteViewModel.deleteMistake(id)
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_MOCK_CENTRE) {
                            MockTestCentreScreen(
                                strings = suiteStrings,
                                defaultExamTrack = suiteState.defaultExamTrack,
                                activeSession = suiteState.activeMock,
                                scorecard = suiteState.mockScorecard,
                                isGenerating = suiteState.mockGenerating,
                                errorMessage = suiteState.mockError,
                                onStartMock = { track, subj, cnt, mins, scheme ->
                                    suiteViewModel.startMockTest(track, subj, cnt, mins, scheme)
                                },
                                onSelectOption = { qIdx, oIdx ->
                                    suiteViewModel.selectMockOption(qIdx, oIdx)
                                },
                                onToggleReviewFlag = { qIdx ->
                                    suiteViewModel.toggleMockReviewFlag(qIdx)
                                },
                                onSubmitMock = {
                                    suiteViewModel.submitActiveMockTest()
                                },
                                onResetMock = {
                                    suiteViewModel.resetMockTest()
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_EVALUATOR) {
                            AnswerEvaluatorScreen(
                                strings = suiteStrings,
                                defaultExamTrack = suiteState.defaultExamTrack,
                                activeEvaluation = suiteState.activeEvaluation,
                                history = suiteState.evaluatedAnswers,
                                isLoading = suiteState.evaluatorLoading,
                                errorMessage = suiteState.evaluatorError,
                                onEvaluate = { track, subj, prompt, typed, marks, photos ->
                                    suiteViewModel.evaluateWrittenAnswer(track, subj, prompt, typed, marks, photos)
                                },
                                onSelectEvaluation = { eval ->
                                    suiteViewModel.selectEvaluation(eval)
                                },
                                onDeleteEvaluation = { id ->
                                    suiteViewModel.deleteEvaluation(id)
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_CURRENT_AFFAIRS) {
                            DailyCurrentAffairsScreen(
                                strings = suiteStrings,
                                digest = suiteState.currentAffairsDigest,
                                isLoading = suiteState.currentAffairsLoading,
                                errorMessage = suiteState.currentAffairsError,
                                onFetchDigest = { focus ->
                                    suiteViewModel.loadDailyCurrentAffairs(focus)
                                },
                                onSubmitQuiz = { selected ->
                                    suiteViewModel.submitCurrentAffairsQuiz(selected)
                                    viewModel.showMessage("Current Affairs quiz logged to Analytics!")
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_SUITE_LEADERBOARD) {
                            LeaderboardStreaksScreen(
                                strings = suiteStrings,
                                stats = suiteState.userStats,
                                globalEntries = suiteState.globalLeaderboard,
                                friendCircles = suiteState.friendCircles,
                                circleLoading = suiteState.circleLoading,
                                circleStatus = suiteState.circleStatusMessage,
                                circleError = suiteState.circleError,
                                onToggleOptIn = { opted ->
                                    suiteViewModel.toggleGlobalLeaderboardOptIn(opted)
                                },
                                onCreateCircle = { name ->
                                    suiteViewModel.createFriendCircle(name)
                                },
                                onJoinCircle = { code ->
                                    suiteViewModel.joinFriendCircle(code)
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }

            val activeDoubtContext = voiceState.doubtContext
            if (voiceState.isAssistantOpen && activeDoubtContext != null) {
                QuizDoubtAssistantBottomSheet(
                    doubtContext = activeDoubtContext,
                    voiceState = voiceState,
                    strings = strings,
                    onDismiss = { viewModel.dismissQuizDoubtAssistant() },
                    onSelectLanguage = { lang -> viewModel.setSpeechLanguage(lang) },
                    onToggleAutoRead = { enabled -> viewModel.toggleAutoReadReplies(enabled) },
                    onSendPrompt = { prompt -> viewModel.sendQuizDoubt(prompt) },
                    onSpeakMessage = { speechId, text ->
                        viewModel.speakOrToggleContent(
                            speechId = speechId,
                            rawText = text,
                            contentLanguage = voiceState.speechLanguage
                        )
                    }
                )
            }
        }
    }
}
