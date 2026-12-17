package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.model.AppLanguage
import com.example.model.TutorChatMessage
import com.example.model.TutorStyleMode
import com.example.ui.components.ErrorBannerCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiPersonalTutorScreen(
    strings: AcademicSuiteStrings,
    language: AppLanguage,
    messages: List<TutorChatMessage>,
    styleMode: TutorStyleMode,
    isSending: Boolean,
    streamingMsgId: String? = null,
    errorMessage: String?,
    speakingMsgId: String?,
    onSelectStyle: (TutorStyleMode) -> Unit,
    onSendQuestion: (String, Uri?) -> Unit,
    onRetryLastQuestion: () -> Unit = {},
    onToggleVoice: (TutorChatMessage) -> Unit,
    onClearChat: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var input by remember { mutableStateOf("") }
    var attachedUri by remember { mutableStateOf<Uri?>(null) }
    val listState = rememberLazyListState()

    val lastMsgLength = messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(messages.size, lastMsgLength) {
        if (messages.isNotEmpty()) {
            val targetIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            listState.scrollToItem(targetIndex)
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) attachedUri = uri
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(strings.tutorTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("tutor_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel)
                    }
                },
                actions = {
                    if (messages.isNotEmpty()) {
                        IconButton(
                            onClick = onClearChat,
                            modifier = Modifier.testTag("tutor_clear_btn")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = strings.deleteLabel)
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    if (attachedUri != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Photo attached",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(onClick = { attachedUri = null }) {
                                Text(strings.deleteLabel)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("tutor_attach_photo_btn")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = strings.tutorAddPhoto)
                        }
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text(strings.tutorHint) },
                            maxLines = 4,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tutor_question_input")
                        )
                        IconButton(
                            onClick = {
                                val textToSend = input
                                val uriToSend = attachedUri
                                input = ""
                                attachedUri = null
                                onSendQuestion(textToSend, uriToSend)
                            },
                            enabled = !isSending && (input.isNotBlank() || attachedUri != null),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("tutor_send_btn")
                        ) {
                            if (isSending) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = strings.tutorAskBtn,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val styles = listOf(
                            TutorStyleMode.SIMPLE_STEPS to strings.tutorStyleSimple,
                            TutorStyleMode.EXAM_TOPPER to strings.tutorStyleTopper,
                            TutorStyleMode.CONCEPT_FIRST to strings.tutorStyleConcept
                        )
                        styles.forEach { (mode, label) ->
                            FilterChip(
                                selected = styleMode == mode,
                                onClick = { onSelectStyle(mode) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("tutor_style_${mode.name.lowercase()}")
                            )
                        }
                    }
                }

                if (errorMessage != null) {
                    item {
                        ErrorBannerCard(
                            message = errorMessage,
                            retryLabel = strings.retryLabel,
                            onRetry = onRetryLastQuestion
                        )
                    }
                }

                if (messages.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = strings.tutorSubtitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Language: ${language.nativeLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                listOf(strings.tutorStarter1, strings.tutorStarter2, strings.tutorStarter3).forEachIndexed { i, prompt ->
                                    AssistChip(
                                        onClick = { onSendQuestion(prompt, null) },
                                        label = { Text(prompt) },
                                        modifier = Modifier.testTag("tutor_starter_${i + 1}")
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        val isUser = msg.fromUser
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isUser) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isUser) "You" else "${strings.tutorTitle} (${msg.subjectHint})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (!isUser) {
                                        val isLiveStreaming = streamingMsgId == msg.id
                                        if (isLiveStreaming) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(14.dp),
                                                    strokeWidth = 2.dp
                                                )
                                                Text(
                                                    text = when (language) {
                                                        AppLanguage.HI -> "लिख रहा है..."
                                                        AppLanguage.MR -> "लिहित आहे..."
                                                        AppLanguage.EN -> "Answering..."
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        } else {
                                            val isSpeaking = speakingMsgId == msg.id
                                            TextButton(
                                                onClick = { onToggleVoice(msg) },
                                                modifier = Modifier.testTag("tutor_voice_btn_${msg.id}")
                                            ) {
                                                Icon(
                                                    imageVector = if (isSpeaking) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                                    contentDescription = if (isSpeaking) strings.tutorStopVoice else strings.tutorReadAloud,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.size(4.dp))
                                                Text(if (isSpeaking) strings.tutorStopVoice else strings.tutorReadAloud)
                                            }
                                        }
                                    }
                                }
                                if (msg.text.isBlank() && streamingMsgId == msg.id) {
                                    Text(
                                        text = when (language) {
                                            AppLanguage.HI -> "आपके डाउट का आसान उत्तर तैयार किया जा रहा है..."
                                            AppLanguage.MR -> "तुमच्या शंकेचे सोपे उत्तर तयार होत आहे..."
                                            AppLanguage.EN -> "Working out a clear step-by-step answer..."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                if (msg.stepHighlights.isNotEmpty()) {
                                    msg.stepHighlights.forEachIndexed { idx, step ->
                                        Text(
                                            text = "${idx + 1}. $step",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (msg.takeawayFormula.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = msg.takeawayFormula,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
