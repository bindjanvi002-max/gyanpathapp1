package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.localization.ExamStrings
import com.example.model.AppLanguage
import com.example.model.DifficultyLevel
import com.example.model.FollowUpMessage
import com.example.model.McqQuestion
import com.example.model.QuizDifficulty
import com.example.model.QuizSource
import com.example.model.ShortNotes
import com.example.model.StudyItem
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import com.example.model.DoubtQuestionContext
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.QuestionDoubtActionRow
import com.example.ui.components.QuizDifficultySelector
import com.example.ui.components.SpeechLanguageChipRow
import com.example.ui.components.ThinkingAnimationCard
import com.example.ui.components.VerifiedSourcesCard
import com.example.ui.components.VoiceReadAloudBar
import com.example.ui.components.WebSearchToggleRow
import com.example.ui.theme.HeroGradientEnd
import com.example.ui.theme.HeroGradientStart
import com.example.viewmodel.DetailUiState
import com.example.viewmodel.VoiceAssistantUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SolutionWorkspaceScreen(
    item: StudyItem?,
    detailState: DetailUiState,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    examStrings: ExamStrings,
    onBack: () -> Unit,
    onToggleBookmark: (StudyItem) -> Unit,
    onReExplainInLanguage: (StudyItem, AppLanguage) -> Unit,
    onGenerateNotes: (StudyItem) -> Unit,
    onGenerateMcqs: (StudyItem, Int, QuizDifficulty, Boolean) -> Unit,
    onRecordQuizScore: (itemId: String, score: Int, total: Int) -> Unit,
    onSendFollowUp: (StudyItem, String, AppLanguage) -> Unit,
    onRetryFollowUp: (StudyItem) -> Unit,
    onSelectSpeechLanguage: (AppLanguage) -> Unit,
    onToggleAutoRead: (Boolean) -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
    onVerifyWithSearch: (StudyItem) -> Unit = {},
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var showLangMenu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.solutionTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("solution_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (item != null) {
                        Box {
                            IconButton(
                                onClick = { showLangMenu = true },
                                enabled = !detailState.isReExplaining,
                                modifier = Modifier.testTag("solution_language_button")
                            ) {
                                Icon(Icons.Filled.Translate, contentDescription = strings.switchLanguage)
                            }
                            DropdownMenu(
                                expanded = showLangMenu,
                                onDismissRequest = { showLangMenu = false }
                            ) {
                                AppLanguage.entries.forEach { lang ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = lang.nativeLabel + if (lang == item.appLanguage()) " ✓" else "",
                                                fontWeight = if (lang == item.appLanguage()) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            showLangMenu = false
                                            onReExplainInLanguage(item, lang)
                                        },
                                        modifier = Modifier.testTag("reexplain_${lang.code.lowercase()}")
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                val shareText = buildString {
                                    val trackSuffix = item.examTrack?.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
                                    appendLine("📚 ${strings.appName} — ${item.subject}$trackSuffix")
                                    appendLine()
                                    appendLine("Q: ${item.questionText}")
                                    appendLine()
                                    appendLine("✅ ${strings.finalAnswerLabel}: ${item.finalAnswer}")
                                    appendLine()
                                    item.steps.forEach { s ->
                                        appendLine("${strings.stepPrefix} ${s.stepNumber}: ${s.title}")
                                        appendLine(s.explanation)
                                        appendLine()
                                    }
                                    if (!item.shortcutMethod.isNullOrBlank()) {
                                        appendLine("⚡ ${examStrings.shortcutTitle}: ${item.shortcutMethod}")
                                        appendLine()
                                    }
                                    if (!item.verificationNote.isNullOrBlank()) {
                                        appendLine("✓ ${examStrings.verifiedCheckTitle}: ${item.verificationNote}")
                                        appendLine()
                                    }
                                    val shareSources = item.webSources.orEmpty()
                                    if (shareSources.isNotEmpty()) {
                                        appendLine("🌐 ${strings.quizVerifiedSourcesTitle}:")
                                        shareSources.forEach { src ->
                                            appendLine("• ${src.title}: ${src.url}")
                                        }
                                        appendLine()
                                    }
                                    if (item.keyConcept.isNotBlank()) {
                                        appendLine("💡 ${strings.keyConceptLabel}: ${item.keyConcept}")
                                    }
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(sendIntent, strings.shareSolution))
                            },
                            modifier = Modifier.testTag("solution_share_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = strings.shareSolution)
                        }

                        IconButton(
                            onClick = { onToggleBookmark(item) },
                            modifier = Modifier.testTag("solution_bookmark_button")
                        ) {
                            Icon(
                                imageVector = if (item.bookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = if (item.bookmarked) "Remove bookmark" else "Save bookmark",
                                tint = if (item.bookmarked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (item == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val tabTitles = listOf(strings.tabSteps, strings.tabNotes, strings.tabMcqs)
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                modifier = Modifier.widthIn(max = 720.dp)
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title, fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium) },
                        modifier = Modifier.testTag("solution_tab_$index")
                    )
                }
            }

            if (detailState.isReExplaining) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ThinkingAnimationCard(
                        title = strings.reExplainingMsg,
                        subtitle = strings.solvingSubtitle
                    )
                }
            } else {
                val isGeneratingNotesForThisItem = detailState.isGeneratingNotes &&
                    (detailState.generatingNotesForItemId == null || detailState.generatingNotesForItemId == item.id)
                val effectiveShortNotes = item.shortNotes ?: detailState.localNotesFor(item.id)
                val itemForDisplay = if (item.shortNotes != null || effectiveShortNotes == null) {
                    item
                } else {
                    item.copy(shortNotes = effectiveShortNotes)
                }
                val itemNotesError = detailState.notesErrorFor(item.id)

                when (selectedTab) {
                    0 -> StepsTabContent(
                        item = itemForDisplay,
                        strings = strings,
                        examStrings = examStrings,
                        reExplainError = detailState.reExplainError,
                        isGeneratingNotes = isGeneratingNotesForThisItem,
                        notesError = itemNotesError,
                        onOpenFullNotes = { selectedTab = 1 },
                        onGenerateNotes = { onGenerateNotes(item) },
                        followUpHistory = detailState.followUpHistoryByItem[item.id].orEmpty(),
                        streamingFollowUp = detailState.streamingFollowUp,
                        isSendingFollowUp = detailState.isSendingFollowUp,
                        followUpError = detailState.followUpError,
                        voiceState = voiceState,
                        onSelectSpeechLanguage = onSelectSpeechLanguage,
                        onToggleAutoRead = onToggleAutoRead,
                        onSpeakOrToggle = onSpeakOrToggle,
                        onSendFollowUp = { prompt ->
                            onSendFollowUp(item, prompt, voiceState.speechLanguage)
                        },
                        onRetryFollowUp = { onRetryFollowUp(item) },
                        isVerifyingWithSearch = detailState.isVerifyingWithSearch,
                        searchVerifyError = detailState.searchVerifyError,
                        onVerifyWithSearch = { onVerifyWithSearch(item) }
                    )
                    1 -> ShortNotesTabContent(
                        notes = effectiveShortNotes,
                        isGenerating = isGeneratingNotesForThisItem,
                        error = itemNotesError,
                        strings = strings,
                        onGenerate = { onGenerateNotes(item) }
                    )
                    2 -> McqQuizTabContent(
                        itemId = item.id,
                        itemLanguage = item.appLanguage(),
                        examTrack = item.examTrack,
                        mcqs = item.mcqs,
                        sources = detailState.mcqSourcesByItemId[item.id].orEmpty(),
                        savedScore = item.lastQuizScore,
                        savedTotal = item.lastQuizTotal,
                        isGenerating = detailState.isGeneratingMcqs,
                        mcqStage = detailState.mcqStage,
                        generatedCount = detailState.mcqGeneratedCount,
                        targetCount = detailState.mcqTargetCount,
                        error = detailState.mcqsError,
                        voiceState = voiceState,
                        strings = strings,
                        onGenerate = { count, diff, useSearch ->
                            onGenerateMcqs(item, count, diff, useSearch)
                        },
                        onScoreCompleted = { score, total -> onRecordQuizScore(item.id, score, total) },
                        onSpeakOrToggle = onSpeakOrToggle,
                        onOpenDoubtAssistant = onOpenDoubtAssistant
                    )
                }
            }
        }
    }
}

@Composable
private fun StepsTabContent(
    item: StudyItem,
    strings: AppStrings,
    examStrings: ExamStrings,
    reExplainError: String?,
    isGeneratingNotes: Boolean,
    notesError: String?,
    onOpenFullNotes: () -> Unit,
    onGenerateNotes: () -> Unit,
    followUpHistory: List<FollowUpMessage>,
    streamingFollowUp: String,
    isSendingFollowUp: Boolean,
    followUpError: String?,
    voiceState: VoiceAssistantUiState,
    onSelectSpeechLanguage: (AppLanguage) -> Unit,
    onToggleAutoRead: (Boolean) -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onSendFollowUp: (String) -> Unit,
    onRetryFollowUp: () -> Unit,
    isVerifyingWithSearch: Boolean = false,
    searchVerifyError: String? = null,
    onVerifyWithSearch: () -> Unit = {}
) {
    var followUpInput by remember { mutableStateOf("") }
    val difficultyLabel = when (item.difficultyEnum()) {
        DifficultyLevel.EASY -> strings.difficultyEasy
        DifficultyLevel.MEDIUM -> strings.difficultyMedium
        DifficultyLevel.HARD -> strings.difficultyHard
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (reExplainError != null) {
            item {
                ErrorBannerCard(message = reExplainError, retryLabel = strings.retry)
            }
        }

        // Question card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (item.isCompetitive() && !item.examTrack.isNullOrBlank()) {
                            BadgePill(
                                "⚡ ${item.examTrack}",
                                MaterialTheme.colorScheme.secondaryContainer,
                                MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        BadgePill(item.subject, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        BadgePill(item.appLanguage().nativeLabel, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                        BadgePill(difficultyLabel, MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = item.questionText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Highlighted Final Answer card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(HeroGradientStart, HeroGradientEnd)))
                    .padding(18.dp)
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.finalAnswerLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.9f),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.finalAnswer,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Read-Aloud Multilingual Voice Tutor bar
        item {
            val solutionSpeechText = remember(item) {
                buildString {
                    append(strings.finalAnswerLabel).append(": ").append(item.finalAnswer).append(". ")
                    item.steps.forEachIndexed { idx, step ->
                        val title = step.title.ifBlank { "${strings.stepPrefix} ${idx + 1}" }
                        append("${strings.stepPrefix} ${idx + 1}, $title: ${step.explanation}. ")
                    }
                    if (item.keyConcept.isNotBlank()) {
                        append("${strings.keyConceptLabel}: ${item.keyConcept}")
                    }
                }
            }
            VoiceReadAloudBar(
                speechId = "solution_${item.id}",
                voiceState = voiceState,
                strings = strings,
                onSelectSpeechLanguage = onSelectSpeechLanguage,
                onListenOrStop = {
                    onSpeakOrToggle("solution_${item.id}", solutionSpeechText, item.appLanguage())
                }
            )
        }

        // Numbered Step Cards
        itemsIndexed(item.steps) { index, step ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = (if (step.stepNumber > 0) step.stepNumber else index + 1).toString(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = step.title.ifBlank { "${strings.stepPrefix} ${index + 1}" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = step.explanation,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Auto-Verified Check + Google Search Verification card
        val verification = item.verificationNote?.takeIf { it.isNotBlank() }
        val webSources = item.webSources.orEmpty()
        if (verification != null || item.searchVerified) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("solution_verification_card")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = if (item.searchVerified) Icons.Filled.Public else Icons.Filled.Verified,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = examStrings.verifiedCheckTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                if (item.searchVerified) {
                                    BadgePill(
                                        label = strings.searchVerifiedBadge,
                                        container = MaterialTheme.colorScheme.secondary,
                                        content = MaterialTheme.colorScheme.onSecondary
                                    )
                                }
                            }
                            if (verification != null) {
                                Text(
                                    text = verification,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        if (webSources.isNotEmpty()) {
            item {
                VerifiedSourcesCard(
                    sources = webSources,
                    strings = strings
                )
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (searchVerifyError != null) {
                    ErrorBannerCard(
                        message = searchVerifyError,
                        retryLabel = strings.retry,
                        onRetry = onVerifyWithSearch
                    )
                }
                OutlinedButton(
                    onClick = onVerifyWithSearch,
                    enabled = !isVerifyingWithSearch,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("solution_double_check_search_button")
                ) {
                    if (isVerifyingWithSearch) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.doubleCheckingSearchLabel,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.doubleCheckSearchButton,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Key Concept box
        if (item.keyConcept.isNotBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lightbulb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = strings.keyConceptLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.keyConcept,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Quick Crisp Notes auto-summary card
        item {
            QuickCrispNotesCard(
                notes = item.shortNotes,
                isGenerating = isGeneratingNotes,
                error = notesError,
                strings = strings,
                onOpenFullNotes = onOpenFullNotes,
                onGenerateNotes = onGenerateNotes
            )
        }

        // Topper Shortcut / Fast Method card (Competitive Mode)
        val shortcut = item.shortcutMethod?.takeIf { it.isNotBlank() }
        if (shortcut != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("solution_shortcut_card")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = examStrings.shortcutTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = shortcut,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Common Traps to Avoid card (Competitive Mode)
        val traps = item.commonTraps?.filter { it.isNotBlank() }.orEmpty()
        if (traps.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("solution_traps_card")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = examStrings.commonTrapsTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            traps.forEach { trap ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "•",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = trap,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Option Elimination Strategy card (Competitive Mode)
        val elimination = item.eliminationStrategy?.takeIf { it.isNotBlank() }
        if (elimination != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("solution_elimination_card")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FilterAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = examStrings.eliminationTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = elimination,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Follow-up Tutor Section
        item {
            Spacer(Modifier.height(4.dp))
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings.followUpTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        SpeechLanguageChipRow(
                            selected = voiceState.speechLanguage,
                            onSelect = onSelectSpeechLanguage,
                            testTagPrefix = "followup_voice_lang"
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = strings.autoReadRepliesLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(
                            checked = voiceState.autoReadReplies,
                            onCheckedChange = onToggleAutoRead,
                            modifier = Modifier.testTag("followup_autoread_switch")
                        )
                    }

                    followUpHistory.forEachIndexed { msgIdx, msg ->
                        val msgSpeechId = "followup_${item.id}_$msgIdx"
                        val isSpeakingMsg = voiceState.activeSpeechId == msgSpeechId &&
                            (voiceState.isSpeaking || voiceState.isPreparingSpeech)

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (msg.isUser) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (msg.isUser) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                if (!msg.isUser) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                onSpeakOrToggle(
                                                    msgSpeechId,
                                                    msg.text,
                                                    voiceState.speechLanguage
                                                )
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            colors = if (isSpeakingMsg) {
                                                ButtonDefaults.filledTonalButtonColors(
                                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                                )
                                            } else {
                                                ButtonDefaults.filledTonalButtonColors()
                                            },
                                            modifier = Modifier.testTag("followup_listen_$msgIdx")
                                        ) {
                                            Icon(
                                                imageVector = if (isSpeakingMsg) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                                contentDescription = if (isSpeakingMsg) strings.stopListeningLabel else strings.listenLabel,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = if (isSpeakingMsg) strings.stopListeningLabel else "${strings.listenLabel} (${voiceState.speechLanguage.shortChip})",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (isSendingFollowUp) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (streamingFollowUp.isNotBlank()) {
                                Text(
                                    text = streamingFollowUp,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            } else {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Text(strings.solvingTitle, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    if (followUpError != null) {
                        ErrorBannerCard(
                            message = followUpError,
                            retryLabel = strings.retry,
                            onRetry = onRetryFollowUp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = followUpInput,
                            onValueChange = { if (it.length <= 500) followUpInput = it },
                            placeholder = { Text(strings.followUpPlaceholder) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("followup_input")
                        )
                        FilledIconButton(
                            onClick = {
                                val text = followUpInput.trim()
                                if (text.isNotEmpty()) {
                                    followUpInput = ""
                                    onSendFollowUp(text)
                                }
                            },
                            enabled = followUpInput.isNotBlank() && !isSendingFollowUp,
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("followup_send_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = strings.send)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ShortNotesTabContent(
    notes: ShortNotes?,
    isGenerating: Boolean,
    error: String?,
    strings: AppStrings,
    onGenerate: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isGenerating) {
            item {
                ThinkingAnimationCard(
                    title = strings.generatingNotes,
                    subtitle = strings.notesEmptySubtitle
                )
            }
            return@LazyColumn
        }

        if (error != null) {
            item {
                ErrorBannerCard(message = error, retryLabel = strings.retry, onRetry = onGenerate)
            }
        }

        if (notes == null) {
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = strings.tabNotes,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = strings.notesEmptySubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = onGenerate,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("generate_notes_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.generateNotesCta, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = notes.topicTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = onGenerate,
                        modifier = Modifier.testTag("regenerate_notes_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.regenerate)
                    }
                }
            }

            if (notes.summaryPoints.isNotEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = strings.keyPointsLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            notes.summaryPoints.forEach { point ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 8.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.secondary)
                                    )
                                    Text(
                                        text = point,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (notes.formulas.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Functions,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = strings.formulasLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            notes.formulas.forEach { formula ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = formula,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (notes.examTip.isNotBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lightbulb,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Column {
                                Text(
                                    text = strings.examTipLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = notes.examTip,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun QuickCrispNotesCard(
    notes: ShortNotes?,
    isGenerating: Boolean,
    error: String?,
    strings: AppStrings,
    onOpenFullNotes: () -> Unit,
    onGenerateNotes: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.32f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quick_crisp_notes_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = strings.quickNotesTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    BadgePill(
                        label = strings.quickNotesAutoBadge,
                        container = MaterialTheme.colorScheme.secondary,
                        content = MaterialTheme.colorScheme.onSecondary
                    )
                }
                if (notes != null && notes.formulas.isNotEmpty() && !isGenerating) {
                    BadgePill(
                        label = "${notes.formulas.size} ${strings.formulasCountSuffix}",
                        container = MaterialTheme.colorScheme.surface,
                        content = MaterialTheme.colorScheme.primary
                    )
                }
            }

            when {
                isGenerating -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = strings.quickNotesGenerating,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                notes != null -> {
                    notes.summaryPoints.take(3).forEach { point ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 7.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary)
                            )
                            Text(
                                text = point,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onOpenFullNotes,
                            modifier = Modifier.testTag("quick_notes_view_full_button")
                        ) {
                            Text(
                                text = strings.viewFullNotes,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                error != null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = onGenerateNotes,
                            modifier = Modifier.testTag("quick_notes_retry_button")
                        ) {
                            Text(strings.retry, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.notesEmptySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = onGenerateNotes,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("quick_notes_generate_button")
                        ) {
                            Text(strings.generateNotesCta, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun McqCountPickerSection(
    selectedCount: Int,
    onCountChange: (Int) -> Unit,
    strings: AppStrings,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.mcqCountPickerLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            BadgePill(
                label = "$selectedCount ${strings.mcqGenerateSuffix}",
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(5, 10, 20, 30, 50).forEach { preset ->
                FilterChip(
                    selected = selectedCount == preset,
                    onClick = { onCountChange(preset) },
                    label = { Text("$preset") },
                    modifier = Modifier.testTag("solution_mcq_preset_$preset")
                )
            }
        }

        Slider(
            value = selectedCount.toFloat(),
            onValueChange = { onCountChange(it.roundToInt().coerceIn(1, 50)) },
            valueRange = 1f..50f,
            steps = 48,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("solution_mcq_count_slider")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("1", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(strings.mcqCountMaxHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("50", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun McqQuizTabContent(
    itemId: String,
    itemLanguage: AppLanguage,
    examTrack: String?,
    mcqs: List<McqQuestion>?,
    sources: List<QuizSource>,
    savedScore: Int?,
    savedTotal: Int?,
    isGenerating: Boolean,
    mcqStage: String,
    generatedCount: Int,
    targetCount: Int,
    error: String?,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    onGenerate: (count: Int, difficulty: QuizDifficulty, useWebSearch: Boolean) -> Unit,
    onScoreCompleted: (score: Int, total: Int) -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
) {
    val selectedAnswers = remember(itemId, mcqs) { mutableStateMapOf<Int, Int>() }
    var scoreSubmitted by remember(itemId, mcqs) { mutableStateOf(false) }
    var desiredCount by remember(itemId) { mutableIntStateOf(mcqs?.size?.coerceIn(1, 50) ?: 5) }
    var selectedDifficulty by remember(itemId) { mutableStateOf(QuizDifficulty.MEDIUM) }
    var useWebSearch by remember(itemId) { mutableStateOf(false) }
    var showRegeneratePicker by remember(itemId, mcqs) { mutableStateOf(false) }

    val total = mcqs?.size ?: 0
    val answeredCount = selectedAnswers.size
    val correctCount = mcqs?.mapIndexed { idx, q ->
        if (selectedAnswers[idx] == q.correctIndex) 1 else 0
    }?.sum() ?: 0

    LaunchedEffect(answeredCount, total) {
        if (total > 0 && answeredCount == total && !scoreSubmitted) {
            scoreSubmitted = true
            onScoreCompleted(correctCount, total)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isGenerating) {
            item {
                val activeTarget = if (targetCount > 0) targetCount else desiredCount
                val subtitle = when {
                    mcqStage == "SEARCHING" -> strings.quizSearchingWebStage
                    targetCount > 0 -> "${strings.mcqBatchProgressPrefix} $generatedCount / $targetCount"
                    else -> strings.generatingMcqs
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThinkingAnimationCard(
                        title = "${strings.mcqGeneratePrefix} $activeTarget ${strings.mcqGenerateSuffix}…",
                        subtitle = subtitle
                    )
                    if (targetCount > 9 && mcqStage != "SEARCHING") {
                        LinearProgressIndicator(
                            progress = {
                                (generatedCount.toFloat() / targetCount.toFloat()).coerceIn(0f, 1f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50))
                                .testTag("solution_mcq_batch_progress")
                        )
                    }
                }
            }
            return@LazyColumn
        }

        if (error != null) {
            item {
                ErrorBannerCard(
                    message = error,
                    retryLabel = strings.retry,
                    onRetry = { onGenerate(desiredCount, selectedDifficulty, useWebSearch) }
                )
            }
        }

        if (mcqs.isNullOrEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Quiz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = strings.tabMcqs,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = strings.mcqsEmptySubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(18.dp))
                        QuizDifficultySelector(
                            selected = selectedDifficulty,
                            onSelect = { selectedDifficulty = it },
                            strings = strings,
                            testTagPrefix = "solution_mcq_diff"
                        )
                        Spacer(Modifier.height(14.dp))
                        McqCountPickerSection(
                            selectedCount = desiredCount,
                            onCountChange = { desiredCount = it },
                            strings = strings
                        )
                        Spacer(Modifier.height(12.dp))
                        WebSearchToggleRow(
                            enabled = useWebSearch,
                            onToggle = { useWebSearch = it },
                            strings = strings,
                            testTag = "solution_mcq_web_search_toggle"
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { onGenerate(desiredCount, selectedDifficulty, useWebSearch) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("generate_mcqs_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${strings.mcqGeneratePrefix} $desiredCount ${strings.mcqGenerateSuffix}",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        } else {
            // Progress header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${strings.questionProgress} $answeredCount / $total",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (savedScore != null && savedTotal != null && savedTotal > 0 && answeredCount == 0) {
                                BadgePill(
                                    "${strings.scoreSummaryPrefix}: $savedScore/$savedTotal",
                                    MaterialTheme.colorScheme.secondaryContainer,
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            FilledTonalButton(
                                onClick = { showRegeneratePicker = !showRegeneratePicker },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("regenerate_mcqs_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.mcqNewSetLabel, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    AnimatedVisibility(visible = showRegeneratePicker) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                QuizDifficultySelector(
                                    selected = selectedDifficulty,
                                    onSelect = { selectedDifficulty = it },
                                    strings = strings,
                                    testTagPrefix = "solution_regen_diff"
                                )
                                McqCountPickerSection(
                                    selectedCount = desiredCount,
                                    onCountChange = { desiredCount = it },
                                    strings = strings
                                )
                                WebSearchToggleRow(
                                    enabled = useWebSearch,
                                    onToggle = { useWebSearch = it },
                                    strings = strings,
                                    testTag = "solution_regen_web_search_toggle"
                                )
                                Button(
                                    onClick = {
                                        showRegeneratePicker = false
                                        onGenerate(desiredCount, selectedDifficulty, useWebSearch)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("confirm_regenerate_mcqs_button")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "${strings.mcqGeneratePrefix} $desiredCount ${strings.mcqGenerateSuffix}",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { if (total > 0) answeredCount.toFloat() / total.toFloat() else 0f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                }
            }

            if (sources.isNotEmpty()) {
                item {
                    VerifiedSourcesCard(sources = sources, strings = strings)
                }
            }

            // Completion summary banner
            if (answeredCount == total && total > 0) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.EmojiEvents,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(34.dp)
                                )
                                Column {
                                    Text(
                                        text = strings.quizCompleteTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = "${strings.scoreSummaryPrefix}: $correctCount / $total",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = {
                                    selectedAnswers.clear()
                                    scoreSubmitted = false
                                },
                                modifier = Modifier.testTag("retake_quiz_button")
                            ) {
                                Text(strings.retakeQuiz)
                            }
                        }
                    }
                }
            }

            // Question Cards
            itemsIndexed(mcqs) { qIdx, mcq ->
                val chosen = selectedAnswers[qIdx]
                val isAnswered = chosen != null
                val optionLetters = listOf("A", "B", "C", "D")

                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BadgePill(
                                "Q${qIdx + 1}",
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            if (isAnswered) {
                                val right = chosen == mcq.correctIndex
                                BadgePill(
                                    if (right) strings.correctBadge else strings.incorrectBadge,
                                    if (right) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                                    if (right) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        Text(
                            text = mcq.question,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        mcq.options.forEachIndexed { oIdx, optionText ->
                            val isChosen = chosen == oIdx
                            val isCorrectOpt = oIdx == mcq.correctIndex

                            val bgColor = when {
                                !isAnswered -> MaterialTheme.colorScheme.surfaceContainerLow
                                isCorrectOpt -> MaterialTheme.colorScheme.secondaryContainer
                                isChosen -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
                            }
                            val borderColor = when {
                                !isAnswered -> MaterialTheme.colorScheme.outlineVariant
                                isCorrectOpt -> MaterialTheme.colorScheme.secondary
                                isChosen -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }

                            Surface(
                                onClick = {
                                    if (!isAnswered) {
                                        selectedAnswers[qIdx] = oIdx
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = bgColor,
                                border = BorderStroke(if (isAnswered && (isCorrectOpt || isChosen)) 1.5.dp else 1.dp, borderColor),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mcq_${qIdx}_opt_$oIdx")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surface),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = optionLetters.getOrElse(oIdx) { "${oIdx + 1}" },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = optionText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isAnswered && isCorrectOpt) {
                                        Icon(
                                            Icons.Filled.CheckCircle,
                                            contentDescription = "Correct option",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else if (isAnswered && isChosen) {
                                        Icon(
                                            Icons.Filled.Cancel,
                                            contentDescription = "Incorrect option",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = isAnswered && mcq.explanation.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "${strings.explanationLabel} ${mcq.explanation}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        AnimatedVisibility(visible = isAnswered) {
                            val correctOption = mcq.options.getOrNull(mcq.correctIndex).orEmpty()
                            val spokenContent = mcq.explanation.ifBlank {
                                "${mcq.question}. ${strings.correctAnswerShortLabel}: $correctOption"
                            }
                            QuestionDoubtActionRow(
                                speechId = "sol_mcq_${itemId}_$qIdx",
                                voiceState = voiceState,
                                strings = strings,
                                onListenOrStop = {
                                    onSpeakOrToggle(
                                        "sol_mcq_${itemId}_$qIdx",
                                        spokenContent,
                                        itemLanguage
                                    )
                                },
                                onAskAiTutor = {
                                    onOpenDoubtAssistant(
                                        DoubtQuestionContext(
                                            id = "sol_${itemId}_$qIdx",
                                            question = mcq.question,
                                            options = mcq.options,
                                            correctIndex = mcq.correctIndex,
                                            selectedIndex = chosen,
                                            explanation = mcq.explanation,
                                            sourceLanguage = itemLanguage,
                                            examTrack = examTrack
                                        )
                                    )
                                },
                                testTagPrefix = "sol_mcq_$qIdx"
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun BadgePill(label: String, container: Color, content: Color) {
    Surface(shape = RoundedCornerShape(50), color = container) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
