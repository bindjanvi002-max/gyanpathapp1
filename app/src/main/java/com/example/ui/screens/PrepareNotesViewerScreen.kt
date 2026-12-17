package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.localization.PrepareNotesStrings
import com.example.model.AppLanguage
import com.example.model.PreparedChapterNotes
import com.example.ui.components.ChapterDiagramView
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.LanguageTogglePill
import com.example.util.ChapterNotesUtils
import com.example.viewmodel.ChapterNotesViewerUiState
import com.example.viewmodel.VoiceAssistantUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrepareNotesViewerScreen(
    notes: PreparedChapterNotes?,
    defaultLanguage: AppLanguage,
    viewerState: ChapterNotesViewerUiState,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    notesStrings: PrepareNotesStrings,
    onBack: () -> Unit,
    onSelectTutorLanguage: (noteId: String, lang: AppLanguage) -> Unit,
    onSelectDiagramNode: (noteId: String, nodeId: String) -> Unit,
    onSpeakTutor: (speechId: String, script: String, lang: AppLanguage) -> Unit,
    onSendDoubt: (notes: PreparedChapterNotes, question: String, lang: AppLanguage) -> Unit,
    onRetryDoubt: (notes: PreparedChapterNotes, lang: AppLanguage) -> Unit,
) {
    if (notes == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(notesStrings.screenTitle, fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = notesStrings.noteNotFound,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    var selectedTab by rememberSaveable(notes.id) { mutableIntStateOf(0) }
    val tutorLang = viewerState.tutorLanguageByNoteId[notes.id] ?: defaultLanguage
    val selectedNodeId = viewerState.selectedNodeIdByNoteId[notes.id]
    val doubtMessages = viewerState.chatHistoryByNoteId[notes.id].orEmpty()
    var doubtDraft by rememberSaveable(notes.id) { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = notes.chapterName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${notes.classOrExam} • ${notes.subject}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("notes_viewer_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                modifier = Modifier.widthIn(max = 720.dp)
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(notesStrings.tabDetailedNotes, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(Icons.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("notes_tab_detailed")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(notesStrings.tabVisualDiagram, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(Icons.Filled.AccountTree, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("notes_tab_diagram")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(notesStrings.tabAiTutor, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("notes_tab_tutor")
                )
            }

            when (selectedTab) {
                0 -> DetailedNotesTab(
                    notes = notes,
                    notesStrings = notesStrings,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                )
                1 -> VisualDiagramTab(
                    notes = notes,
                    selectedNodeId = selectedNodeId,
                    notesStrings = notesStrings,
                    onSelectNode = { nodeId -> onSelectDiagramNode(notes.id, nodeId) },
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                )
                else -> AiTutorTab(
                    notes = notes,
                    tutorLanguage = tutorLang,
                    voiceState = voiceState,
                    doubtMessages = doubtMessages,
                    isSendingDoubt = viewerState.isSendingDoubt,
                    streamingReply = viewerState.streamingDoubtReply,
                    doubtError = viewerState.doubtError,
                    doubtDraft = doubtDraft,
                    onDoubtDraftChange = { doubtDraft = it },
                    notesStrings = notesStrings,
                    onSelectLanguage = { lang -> onSelectTutorLanguage(notes.id, lang) },
                    onSpeakTutor = { speechId, script, lang -> onSpeakTutor(speechId, script, lang) },
                    onSendDoubt = {
                        val q = doubtDraft.trim()
                        if (q.isNotEmpty()) {
                            doubtDraft = ""
                            onSendDoubt(notes, q, tutorLang)
                        }
                    },
                    onRetryDoubt = { onRetryDoubt(notes, tutorLang) },
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                )
            }
        }
    }
}

@Composable
private fun DetailedNotesTab(
    notes: PreparedChapterNotes,
    notesStrings: PrepareNotesStrings,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = notesStrings.overviewTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (notes.webSources.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.Public, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(12.dp))
                                    Text(
                                        text = notesStrings.webGroundedBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = notes.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        items(notes.sections, key = { it.id.ifBlank { it.heading } }) { section ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = section.heading,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (section.summary.isNotBlank()) {
                        Text(
                            text = section.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    section.keyPoints.forEach { bullet ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("•", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (section.formulasOrFacts.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                section.formulasOrFacts.forEach { f ->
                                    Text(
                                        text = "▸ $f",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }
                    if (section.memoryHook.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "${notesStrings.memoryHookPrefix}: ${section.memoryHook}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (notes.keyFormulas.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Functions, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(notesStrings.keyFormulasTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        notes.keyFormulas.forEachIndexed { idx, formula ->
                            Text(
                                text = "${idx + 1}. $formula",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        if (notes.workedExample.isNotBlank()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(notesStrings.workedExampleTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(notes.workedExample, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (notes.examTraps.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Text(notesStrings.examTrapsTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        notes.examTraps.forEach { trap ->
                            Text("⚠ $trap", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun VisualDiagramTab(
    notes: PreparedChapterNotes,
    selectedNodeId: String?,
    notesStrings: PrepareNotesStrings,
    onSelectNode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ChapterDiagramView(
                diagramTitle = notes.diagramTitle.ifBlank { notes.chapterName },
                nodes = notes.diagramNodes,
                edges = notes.diagramEdges,
                selectedNodeId = selectedNodeId,
                strings = notesStrings,
                onSelectNode = onSelectNode
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun AiTutorTab(
    notes: PreparedChapterNotes,
    tutorLanguage: AppLanguage,
    voiceState: VoiceAssistantUiState,
    doubtMessages: List<com.example.model.FollowUpMessage>,
    isSendingDoubt: Boolean,
    streamingReply: String,
    doubtError: String?,
    doubtDraft: String,
    onDoubtDraftChange: (String) -> Unit,
    notesStrings: PrepareNotesStrings,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSpeakTutor: (speechId: String, script: String, lang: AppLanguage) -> Unit,
    onSendDoubt: () -> Unit,
    onRetryDoubt: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tutorScript = notes.tutorScriptFor(tutorLanguage)
    val speechId = "chapter_note_tutor_${notes.id}_${tutorLanguage.code}"
    val isThisPlaying = voiceState.activeSpeechId == speechId && (voiceState.isSpeaking || voiceState.isPreparingSpeech)

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Language switcher + voice action bar
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = notesStrings.tutorHeaderTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = notesStrings.tutorHeaderSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = notesStrings.tutorLangLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        LanguageTogglePill(
                            selected = tutorLanguage,
                            onSelect = onSelectLanguage,
                            compact = false
                        )
                    }

                    FilledTonalButton(
                        onClick = {
                            onSpeakTutor(
                                speechId,
                                ChapterNotesUtils.buildNotesSpeechSummary(notes, tutorLanguage),
                                tutorLanguage
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("tutor_listen_voice_button")
                    ) {
                        Icon(
                            imageVector = if (isThisPlaying) Icons.Filled.Stop else Icons.Filled.VolumeUp,
                            contentDescription = if (isThisPlaying) notesStrings.stopVoice else notesStrings.listenExplanation,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                voiceState.isPreparingSpeech && voiceState.activeSpeechId == speechId -> notesStrings.preparingVoice
                                isThisPlaying -> notesStrings.stopVoice
                                else -> notesStrings.listenExplanation
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Instant tutor explanation card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tutor_explanation_card_${tutorLanguage.code.lowercase()}")
            ) {
                Text(
                    text = tutorScript,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(18.dp)
                )
            }
        }

        // Doubt chat section
        item {
            Text(
                text = notesStrings.doubtChatTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        items(doubtMessages) { msg ->
            val alignEnd = msg.isUser
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (alignEnd) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.widthIn(max = 560.dp)
                ) {
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (alignEnd) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (isSendingDoubt) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = streamingReply.ifBlank { notesStrings.tutorThinking },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        if (!doubtError.isNullOrBlank()) {
            item {
                ErrorBannerCard(
                    message = doubtError,
                    retryLabel = notesStrings.retryDoubt,
                    onRetry = onRetryDoubt
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = doubtDraft,
                    onValueChange = { if (it.length <= 400) onDoubtDraftChange(it) },
                    placeholder = { Text(notesStrings.doubtPlaceholder) },
                    maxLines = 3,
                    enabled = !isSendingDoubt,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tutor_doubt_input")
                )
                Button(
                    onClick = onSendDoubt,
                    enabled = doubtDraft.isNotBlank() && !isSendingDoubt,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("tutor_doubt_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = notesStrings.askTutorCta, modifier = Modifier.size(18.dp))
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}
