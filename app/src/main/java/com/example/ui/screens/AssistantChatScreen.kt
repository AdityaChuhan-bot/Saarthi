package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.actions.PendingApproval
import com.example.data.ai.hybrid.InferenceSource
import com.example.data.local.ChatMessageEntity
import com.example.ui.ChatHeaderOrbState
import com.example.ui.ChatThreadState
import com.example.ui.EditingMessageState
import com.example.ui.OrbMode
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassIconButton
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.SaarthiAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun AssistantChatScreen(
    headerOrbStateFlow: StateFlow<ChatHeaderOrbState>,
    threadStateFlow: StateFlow<ChatThreadState>,
    editingMessageFlow: StateFlow<EditingMessageState?>,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleOrb: () -> Unit,
    onSubmitPrompt: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onStartEditMessage: (ChatMessageEntity) -> Unit,
    onCancelEditMessage: () -> Unit,
    onRegenerateResponse: (Long) -> Unit,
    onClearConversation: () -> Unit,
    onVoiceMicRequested: () -> Unit,
    voiceNotice: String?,
    pendingApproval: PendingApproval? = null,
    onApproveAction: (String) -> Unit = {},
    onDenyAction: (String) -> Unit = {},
    onSpeakMessage: (String) -> Unit = {},
    onStopSpeaking: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var showCopyFeedback by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var submitScrollSignal by remember { mutableIntStateOf(0) }

    LaunchedEffect(showCopyFeedback) {
        if (showCopyFeedback) {
            delay(1800L)
            showCopyFeedback = false
        }
    }

    val handleCopyText: (String) -> Unit = remember(clipboardManager) {
        { text ->
            clipboardManager.setText(AnnotatedString(text))
            showCopyFeedback = true
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .widthIn(max = 680.dp)
    ) {
        // Isolated Top Bar — never recomposes on streaming tokens or composer keystrokes
        ChatTopBar(
            headerOrbStateFlow = headerOrbStateFlow,
            onNavigateBack = onNavigateBack,
            onOpenSettings = onOpenSettings,
            onStopSpeaking = onStopSpeaking
        )

        // Isolated Message List + Orb — never recomposes on composer keystrokes
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            ChatMessageListArea(
                headerOrbStateFlow = headerOrbStateFlow,
                threadStateFlow = threadStateFlow,
                submitScrollSignal = submitScrollSignal,
                onToggleOrb = onToggleOrb,
                onCopyMessage = handleCopyText,
                onEditMessage = onStartEditMessage,
                onRegenerateResponse = onRegenerateResponse,
                onSpeakMessage = onSpeakMessage
            )

            // Transient Copy Confirmation Pill
            androidx.compose.animation.AnimatedVisibility(
                visible = showCopyFeedback,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier.testTag("chat_copy_confirmation")
                ) {
                    Text(
                        text = stringResource(R.string.chat_copied_confirmation),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Inline Action Approval Card for sensitive actions proposed by the assistant
        AnimatedVisibility(visible = pendingApproval != null) {
            pendingApproval?.let { approval ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                ) {
                    ActionApprovalGlassCard(
                        approval = approval,
                        onApprove = { onApproveAction(approval.approvalId) },
                        onDeny = { onDenyAction(approval.approvalId) }
                    )
                }
            }
        }

        // Optional Voice Notice
        AnimatedVisibility(visible = voiceNotice != null) {
            voiceNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp)
                )
            }
        }

        // Isolated Multiline Composer — never recomposes when streaming tokens arrive!
        ChatComposerBar(
            headerOrbStateFlow = headerOrbStateFlow,
            editingMessageFlow = editingMessageFlow,
            onSubmitPrompt = { prompt ->
                submitScrollSignal++
                onSubmitPrompt(prompt)
            },
            onStopGeneration = onStopGeneration,
            onCancelEdit = onCancelEditMessage,
            onRequestClearConversation = { showClearConfirmDialog = true },
            onVoiceMicRequested = onVoiceMicRequested
        )
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    text = stringResource(R.string.chat_clear_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.chat_clear_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearConversation()
                    },
                    modifier = Modifier.testTag("chat_clear_confirm_button")
                ) {
                    Text(
                        text = stringResource(R.string.chat_clear_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text(stringResource(R.string.chat_cancel))
                }
            }
        )
    }
}

@Composable
private fun ChatTopBar(
    headerOrbStateFlow: StateFlow<ChatHeaderOrbState>,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onStopSpeaking: () -> Unit
) {
    val headerState by headerOrbStateFlow.collectAsStateWithLifecycle()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.cd_back_home),
            onClick = onNavigateBack,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.74f),
            modifier = Modifier.testTag("chat_back_button")
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = headerState.assistantDisplayName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = headerState.activeEngineLabel.ifBlank {
                    stringResource(R.string.chat_subtitle_on_device)
                },
                style = MonoSmallStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (headerState.isSpeaking) {
                GlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.VolumeOff,
                    contentDescription = "Stop speaking",
                    onClick = onStopSpeaking,
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                    modifier = Modifier.testTag("chat_stop_speaking_button")
                )
            }
            GlassIconButton(
                icon = Icons.Outlined.Tune,
                contentDescription = stringResource(R.string.cd_assistant_settings),
                onClick = onOpenSettings,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.74f),
                modifier = Modifier.testTag("chat_settings_button")
            )
        }
    }
}

@Composable
private fun ChatMessageListArea(
    headerOrbStateFlow: StateFlow<ChatHeaderOrbState>,
    threadStateFlow: StateFlow<ChatThreadState>,
    submitScrollSignal: Int,
    onToggleOrb: () -> Unit,
    onCopyMessage: (String) -> Unit,
    onEditMessage: (ChatMessageEntity) -> Unit,
    onRegenerateResponse: (Long) -> Unit,
    onSpeakMessage: (String) -> Unit
) {
    val headerState by headerOrbStateFlow.collectAsStateWithLifecycle()
    val threadState by threadStateFlow.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    // Smart auto-scroll state: tracks whether viewport is anchored to bottom
    var autoScrollEnabled by remember { mutableStateOf(true) }

    val isAtBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems == 0) {
                true
            } else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()
                if (lastVisible == null) {
                    true
                } else {
                    val isLastIndexVisible = lastVisible.index >= totalItems - 1
                    val itemBottom = lastVisible.offset + lastVisible.size
                    val viewportBottom = layoutInfo.viewportEndOffset
                    isLastIndexVisible && (itemBottom - viewportBottom <= 64)
                }
            }
        }
    }

    // Detect manual upward scrolling vs returning to bottom
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to isAtBottom }
            .distinctUntilChanged()
            .collect { (inProgress, atBottom) ->
                if (inProgress && !atBottom) {
                    autoScrollEnabled = false
                } else if (atBottom) {
                    autoScrollEnabled = true
                }
            }
    }

    // Re-enable auto-scroll and animate to latest message when user submits a prompt
    LaunchedEffect(submitScrollSignal) {
        if (submitScrollSignal > 0) {
            autoScrollEnabled = true
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                listState.animateScrollToItem(lastIndex)
            }
        }
    }

    // Follow newly added messages cleanly
    val totalMessagesCount = threadState.messages.size + if (threadState.streamingMessage != null) 1 else 0
    LaunchedEffect(totalMessagesCount) {
        if (autoScrollEnabled && totalMessagesCount > 0) {
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                listState.animateScrollToItem(lastIndex)
            }
        }
    }

    // Follow streaming response growth smoothly without restarting smooth scroll animations per token
    val streamingLength = threadState.streamingMessage?.body?.length ?: 0
    LaunchedEffect(streamingLength) {
        if (autoScrollEnabled && streamingLength > 0) {
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                listState.scrollToItem(lastIndex, Int.MAX_VALUE)
            }
        }
    }

    // Keep latest message visible when Android keyboard opens
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > 0 && autoScrollEnabled && totalMessagesCount > 0) {
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                listState.scrollToItem(lastIndex, Int.MAX_VALUE)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("chat_message_list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "orb_header") {
                FloatingGlassOrbSection(
                    orbMode = headerState.orbMode,
                    isModelLoading = headerState.isModelLoading,
                    isGenerating = headerState.isGenerating,
                    onToggleOrb = onToggleOrb
                )
            }

            if (threadState.isEmpty) {
                item(key = "empty_chat_state") {
                    EmptyConversationState(
                        assistantName = threadState.assistantDisplayName,
                        modifier = Modifier.testTag("chat_empty_state")
                    )
                }
            }

            items(
                items = threadState.messages,
                key = { it.id },
                contentType = { if (it.isFromUser) "user" else "assistant" }
            ) { message ->
                if (message.isFromUser) {
                    UserMessageBubble(
                        message = message,
                        onCopy = { onCopyMessage(message.body) },
                        onEdit = { onEditMessage(message) }
                    )
                } else {
                    AssistantMessageBubble(
                        message = message,
                        assistantName = threadState.assistantDisplayName,
                        canRegenerate = !headerState.isGenerating,
                        onCopy = { onCopyMessage(message.body) },
                        onRegenerate = { onRegenerateResponse(message.id) },
                        onSpeak = { onSpeakMessage(message.body) }
                    )
                }
            }

            val streamingMsg = threadState.streamingMessage
            if (streamingMsg != null) {
                item(key = "streaming_assistant_bubble", contentType = "streaming") {
                    AssistantMessageBubble(
                        message = streamingMsg,
                        assistantName = threadState.assistantDisplayName,
                        canRegenerate = false,
                        onCopy = { onCopyMessage(streamingMsg.body) },
                        onRegenerate = {},
                        onSpeak = {}
                    )
                }
            }
        }

        // Subtle "Jump to latest" floating pill when user scrolls up to read earlier messages
        AnimatedVisibility(
            visible = !autoScrollEnabled && !threadState.isEmpty,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 12.dp)
        ) {
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button) {
                        autoScrollEnabled = true
                        coroutineScope.launch {
                            val lastIndex = listState.layoutInfo.totalItemsCount - 1
                            if (lastIndex >= 0) {
                                listState.animateScrollToItem(lastIndex)
                            }
                        }
                    }
                    .testTag("chat_jump_to_latest"),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.chat_scroll_to_bottom),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.chat_scroll_to_bottom),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

/**
 * Fully isolated multiline composer bar. Local text state stays inside this composable so
 * typing keystrokes never recompose the message list or orb, and streaming tokens never
 * recompose this composable.
 */
@Composable
private fun ChatComposerBar(
    headerOrbStateFlow: StateFlow<ChatHeaderOrbState>,
    editingMessageFlow: StateFlow<EditingMessageState?>,
    onSubmitPrompt: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onCancelEdit: () -> Unit,
    onRequestClearConversation: () -> Unit,
    onVoiceMicRequested: () -> Unit
) {
    val headerState by headerOrbStateFlow.collectAsStateWithLifecycle()
    val editingState by editingMessageFlow.collectAsStateWithLifecycle()

    var inputText by rememberSaveable { mutableStateOf("") }
    var showActionsTray by remember { mutableStateOf(false) }

    // Populate composer when user chooses "Edit" on a previous message
    LaunchedEffect(editingState?.messageId) {
        val editing = editingState
        if (editing != null) {
            inputText = editing.originalBody
        }
    }

    val isGenerating = headerState.isGenerating
    val hasText by remember { derivedStateOf { inputText.isNotBlank() } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Editing state indicator bar
        AnimatedVisibility(visible = editingState != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .testTag("chat_editing_banner"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.chat_editing_indicator),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                inputText = ""
                                onCancelEdit()
                            }
                            .testTag("chat_cancel_edit_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_cancel_edit),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Compact Chat Action Tray (+)
        AnimatedVisibility(visible = showActionsTray) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isGenerating) {
                    ComposerActionChip(
                        label = stringResource(R.string.chat_context_chip_stop),
                        onClick = {
                            showActionsTray = false
                            onStopGeneration()
                        }
                    )
                }
                ComposerActionChip(
                    label = stringResource(R.string.chat_context_chip_clear),
                    onClick = {
                        showActionsTray = false
                        onRequestClearConversation()
                    },
                    modifier = Modifier.testTag("chat_clear_chip")
                )
            }
        }

        // Bottom Glass Pill-Shaped Multiline Input Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
                border = BorderStroke(
                    1.dp,
                    if (hasText || editingState != null) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
                    }
                ),
                shadowElevation = 16.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { showActionsTray = !showActionsTray }
                            .testTag("chat_attach_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.cd_attach_context),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.chat_input_placeholder,
                                    headerState.assistantDisplayName
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            singleLine = false,
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Default
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_message_input")
                        )
                    }

                    // Action Button: Stop while generating, Send when text is entered, Mic when idle/empty
                    val actionBg = if (isGenerating) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    val actionTint = if (isGenerating) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimary
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(
                                elevation = 8.dp,
                                shape = CircleShape,
                                ambientColor = SaarthiAccent.copy(alpha = 0.35f),
                                spotColor = SaarthiAccent.copy(alpha = 0.35f)
                            )
                            .clip(CircleShape)
                            .background(actionBg)
                            .clickable(role = Role.Button) {
                                when {
                                    isGenerating -> onStopGeneration()
                                    hasText -> {
                                        val payload = inputText
                                        inputText = ""
                                        onSubmitPrompt(payload)
                                    }
                                    else -> onVoiceMicRequested()
                                }
                            }
                            .testTag(
                                when {
                                    isGenerating -> "chat_stop_button"
                                    hasText -> "chat_send_button"
                                    else -> "chat_mic_button"
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isGenerating -> Icons.Rounded.Stop
                                hasText -> Icons.AutoMirrored.Rounded.Send
                                else -> Icons.Rounded.Mic
                            },
                            contentDescription = stringResource(
                                when {
                                    isGenerating -> R.string.cd_stop_generation
                                    hasText -> R.string.cd_send_message
                                    else -> R.string.cd_voice_input
                                }
                            ),
                            tint = actionTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyConversationState(
    assistantName: String,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        shape = RoundedCornerShape(24.dp),
        contentPadding = 24.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = stringResource(R.string.chat_empty_title, assistantName),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.chat_empty_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun FloatingGlassOrbSection(
    orbMode: OrbMode,
    isModelLoading: Boolean,
    isGenerating: Boolean,
    onToggleOrb: () -> Unit
) {
    val isBusy = isModelLoading || isGenerating
    val pulseScaleState = if (isBusy) {
        val infiniteTransition = rememberInfiniteTransition(label = "orb_pulse")
        infiniteTransition.animateFloat(
            initialValue = 0.97f,
            targetValue = 1.07f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_scale"
        )
    } else {
        null
    }

    val isListening = orbMode == OrbMode.LISTENING && !isBusy
    val statusLabelRes = when {
        isModelLoading -> R.string.chat_orb_loading_model
        isGenerating -> R.string.chat_orb_generating
        isListening -> R.string.chat_orb_listening
        else -> R.string.chat_orb_thinking
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceHighColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .graphicsLayer {
                    val s = pulseScaleState?.value ?: 1f
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .drawWithCache {
                    val outerBrush = Brush.linearGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.38f),
                            SaarthiAccent.copy(alpha = 0.22f),
                            surfaceHighColor.copy(alpha = 0.85f)
                        )
                    )
                    onDrawBehind {
                        drawCircle(brush = outerBrush)
                    }
                }
                .border(
                    BorderStroke(1.2.dp, primaryColor.copy(alpha = 0.48f)),
                    CircleShape
                )
                .clickable(onClick = onToggleOrb, role = Role.Button)
                .testTag("saarthi_orb_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .drawWithCache {
                        val innerBrush = Brush.linearGradient(
                            colors = listOf(
                                SaarthiAccent.copy(alpha = 0.42f),
                                primaryColor.copy(alpha = 0.22f)
                            )
                        )
                        onDrawBehind {
                            drawCircle(brush = innerBrush)
                        }
                    }
                    .border(
                        BorderStroke(1.dp, primaryColor.copy(alpha = 0.32f)),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Rounded.GraphicEq else Icons.Rounded.Psychology,
                    contentDescription = stringResource(R.string.cd_toggle_orb),
                    tint = primaryColor,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f)),
            shadowElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(SaarthiAccent)
                )
                Text(
                    text = stringResource(statusLabelRes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserMessageBubble(
    message: ChatMessageEntity,
    onCopy: () -> Unit,
    onEdit: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box {
            Surface(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { menuExpanded = true }
                    )
                    .testTag("user_message_${message.id}"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)),
                shadowElevation = 0.dp
            ) {
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_action_copy)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onCopy()
                    },
                    modifier = Modifier.testTag("menu_copy_user_${message.id}")
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_action_edit)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onEdit()
                    },
                    modifier = Modifier.testTag("menu_edit_user_${message.id}")
                )
            }
        }
        Text(
            text = message.timestampLabel,
            style = MonoSmallStyle,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AssistantMessageBubble(
    message: ChatMessageEntity,
    assistantName: String,
    canRegenerate: Boolean,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onSpeak: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val source = remember(message.inferenceSource) { InferenceSource.fromKey(message.inferenceSource) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box {
            GlassCard(
                modifier = Modifier
                    .widthIn(max = 350.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { menuExpanded = true }
                    )
                    .testTag("assistant_message_${message.id}"),
                shape = RoundedCornerShape(24.dp),
                contentPadding = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = assistantName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                        border = BorderStroke(
                            1.dp,
                            if (source == InferenceSource.CLOUD) {
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)
                            }
                        )
                    ) {
                        Text(
                            text = source.badgeLabel,
                            style = MonoSmallStyle,
                            color = if (source == InferenceSource.CLOUD) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (message.eventTitle != null && message.eventSubtitle != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = message.eventTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = message.eventSubtitle,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            message.eventStatus?.let { status ->
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_action_copy)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onCopy()
                    },
                    modifier = Modifier.testTag("menu_copy_assistant_${message.id}")
                )
                DropdownMenuItem(
                    text = { Text("Read aloud") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onSpeak()
                    },
                    modifier = Modifier.testTag("menu_speak_assistant_${message.id}")
                )
                if (canRegenerate) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_action_regenerate)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRegenerate()
                        },
                        modifier = Modifier.testTag("menu_regenerate_assistant_${message.id}")
                    )
                }
            }
        }

        Text(
            text = message.timestampLabel,
            style = MonoSmallStyle,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

@Composable
private fun ComposerActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick, role = Role.Button),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
