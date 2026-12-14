package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.NotificationItemEntity
import com.example.data.local.ReminderEntity
import com.example.ui.HomeUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassIconButton
import com.example.ui.components.SaarthiBrandPill
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.SaarthiAccent
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    uiState: HomeUiState,
    onOpenSettings: () -> Unit,
    onOpenAssistant: (autoStartVoice: Boolean, quickPrompt: String?) -> Unit,
    onAddReminder: (title: String, timeLabel: String) -> Unit,
    onToggleReminder: (id: Long, completed: Boolean) -> Unit,
    onDeleteReminder: (id: Long) -> Unit,
    onMarkNotificationRead: (id: Long) -> Unit,
    onToggleNotificationUnread: (id: Long, unread: Boolean) -> Unit = { _, _ -> },
    onMarkAllNotificationsRead: () -> Unit,
    onClearAllNotifications: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showRemindersSheet by remember { mutableStateOf(false) }
    var showNotificationsSheet by remember { mutableStateOf(false) }

    val dateTimeText = remember {
        SimpleDateFormat("EEEE, MMM d · h:mm a", Locale.getDefault()).format(Date())
    }
    val hourOfDay = remember {
        Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    }

    val assistantName = uiState.personalization.effectiveAssistantName
    val displayName = if (uiState.personalization.greetingPersonalizationEnabled) {
        uiState.profile.greetingDisplayName
    } else {
        ""
    }
    val greetingText = buildDynamicGreeting(hourOfDay = hourOfDay, displayName = displayName)

    val summarizeFullPrompt = stringResource(R.string.quick_prompt_summarize_full)
    val focusFullPrompt = stringResource(R.string.quick_prompt_focus_full)

    val openRemindersSheet = remember { { showRemindersSheet = true } }
    val openNotificationsSheet = remember { { showNotificationsSheet = true } }
    val openVoiceAssistant = remember(onOpenAssistant) { { onOpenAssistant(true, null) } }
    val openChatAssistant = remember(onOpenAssistant) { { onOpenAssistant(false, null) } }
    val onSummarizePrompt = remember(onOpenAssistant, summarizeFullPrompt) {
        { onOpenAssistant(false, summarizeFullPrompt) }
    }
    val onFocusPrompt = remember(onOpenAssistant, focusFullPrompt) {
        { onOpenAssistant(false, focusFullPrompt) }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .widthIn(max = 600.dp),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Top App Header
        item(key = "home_header", contentType = "header") {
            HomeTopHeader(
                assistantName = assistantName,
                onOpenSettings = onOpenSettings
            )
        }

        // Dynamic Greeting Section
        item(key = "home_greeting", contentType = "greeting") {
            HomeGreetingHeader(
                dateTimeText = dateTimeText,
                greetingText = greetingText
            )
        }

        // Hero Voice Command Shortcut Glass Card
        item(key = "home_hero", contentType = "hero") {
            HomeHeroVoiceCard(
                assistantName = assistantName,
                onStartVoice = openVoiceAssistant,
                onSummarizePrompt = onSummarizePrompt,
                onFocusPrompt = onFocusPrompt
            )
        }

        // Quick Actions Widget Grid: Reminders & Notifications (Single-pass layout, zero IntrinsicSize.Max)
        item(key = "home_widgets", contentType = "widgets") {
            val nextReminderText = uiState.nextDueReminder?.let {
                "${it.timeLabel} · ${it.title}"
            } ?: stringResource(R.string.widget_reminders_empty)

            HomeQuickWidgetsRow(
                dueRemindersCount = uiState.dueRemindersCount,
                nextReminderText = nextReminderText,
                unreadNotificationsCount = uiState.unreadNotificationsCount,
                sendersSummary = uiState.notificationSendersSummary,
                onOpenReminders = openRemindersSheet,
                onOpenNotifications = openNotificationsSheet
            )
        }

        // Recent Context Glass Card (Honest empty state when no real conversation exists)
        item(key = "home_recent_context", contentType = "recent_context") {
            HomeRecentContextSection(
                assistantName = assistantName,
                latestAssistant = uiState.latestAssistantMessage,
                onOpenChat = openChatAssistant
            )
        }
    }

    if (showRemindersSheet) {
        RemindersBottomSheet(
            reminders = uiState.reminders,
            onDismiss = { showRemindersSheet = false },
            onAddReminder = onAddReminder,
            onToggleReminder = onToggleReminder,
            onDeleteReminder = onDeleteReminder
        )
    }

    if (showNotificationsSheet) {
        NotificationsBottomSheet(
            notifications = uiState.notifications,
            onDismiss = { showNotificationsSheet = false },
            onMarkRead = onMarkNotificationRead,
            onToggleUnread = onToggleNotificationUnread,
            onMarkAllRead = onMarkAllNotificationsRead,
            onClearAll = onClearAllNotifications
        )
    }
}

@Composable
private fun HomeTopHeader(
    assistantName: String,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SaarthiBrandPill(
            brandName = assistantName,
            modifier = Modifier.testTag("home_brand_pill")
        )
        GlassIconButton(
            icon = Icons.Outlined.Tune,
            contentDescription = stringResource(R.string.cd_open_settings),
            onClick = onOpenSettings,
            modifier = Modifier.testTag("home_settings_button")
        )
    }
}

@Composable
private fun HomeGreetingHeader(
    dateTimeText: String,
    greetingText: String
) {
    Column(
        modifier = Modifier.padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = dateTimeText,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = greetingText,
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("home_greeting_text")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeHeroVoiceCard(
    assistantName: String,
    onStartVoice: () -> Unit,
    onSummarizePrompt: () -> Unit,
    onFocusPrompt: () -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceHighestColor = MaterialTheme.colorScheme.surfaceContainerHighest
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hero_ask_saarthi_card"),
        shape = RoundedCornerShape(28.dp),
        contentPadding = 24.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .drawWithCache {
                            val orbBrush = Brush.linearGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.35f),
                                    SaarthiAccent.copy(alpha = 0.20f),
                                    surfaceHighestColor
                                )
                            )
                            onDrawBehind {
                                drawCircle(brush = orbBrush)
                            }
                        }
                        .border(
                            BorderStroke(1.dp, primaryColor.copy(alpha = 0.42f)),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.hero_ask_title, assistantName),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.hero_ask_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .testTag("hero_mic_button")
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onStartVoice),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(primaryColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = stringResource(R.string.cd_start_voice_command),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickPromptPill(
                icon = Icons.Outlined.Summarize,
                label = stringResource(R.string.quick_prompt_summarize),
                onClick = onSummarizePrompt,
                modifier = Modifier.testTag("quick_prompt_summarize")
            )
            QuickPromptPill(
                icon = Icons.Outlined.Timer,
                label = stringResource(R.string.quick_prompt_focus),
                onClick = onFocusPrompt,
                modifier = Modifier.testTag("quick_prompt_focus")
            )
        }
    }
}

@Composable
private fun HomeQuickWidgetsRow(
    dueRemindersCount: Int,
    nextReminderText: String,
    unreadNotificationsCount: Int,
    sendersSummary: String,
    onOpenReminders: () -> Unit,
    onOpenNotifications: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HomeRemindersWidgetCard(
            dueCount = dueRemindersCount,
            nextReminderText = nextReminderText,
            onClick = onOpenReminders,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 136.dp)
        )
        HomeNotificationsWidgetCard(
            unreadCount = unreadNotificationsCount,
            sendersSummary = sendersSummary,
            onClick = onOpenNotifications,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 136.dp)
        )
    }
}

@Composable
private fun HomeRemindersWidgetCard(
    dueCount: Int,
    nextReminderText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.testTag("widget_reminders_card"),
        shape = RoundedCornerShape(24.dp),
        contentPadding = 16.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Alarm,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
            ) {
                Text(
                    text = if (dueCount > 0) {
                        stringResource(R.string.widget_reminders_due_count, dueCount)
                    } else {
                        stringResource(R.string.widget_reminders_all_clear)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.widget_reminders_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = nextReminderText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeNotificationsWidgetCard(
    unreadCount: Int,
    sendersSummary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.testTag("widget_notifications_card"),
        shape = RoundedCornerShape(24.dp),
        contentPadding = 16.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Surface(
                shape = CircleShape,
                color = if (unreadCount > 0) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                }
            ) {
                Text(
                    text = if (unreadCount > 0) {
                        stringResource(R.string.widget_notifications_new_count, unreadCount)
                    } else {
                        stringResource(R.string.widget_notifications_all_read)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (unreadCount > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.widget_notifications_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = sendersSummary.ifEmpty { stringResource(R.string.widget_notifications_empty) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeRecentContextSection(
    assistantName: String,
    latestAssistant: com.example.data.local.ChatMessageEntity?,
    onOpenChat: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.recent_context_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.recent_context_open_chat),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenChat)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .testTag("recent_context_open_chat")
            )
        }

        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recent_context_card"),
            shape = RoundedCornerShape(24.dp),
            contentPadding = 24.dp,
            onClick = onOpenChat
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (latestAssistant != null) {
                        stringResource(R.string.recent_context_card_title)
                    } else {
                        stringResource(R.string.recent_context_empty_title)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (latestAssistant != null) {
                    Text(
                        text = latestAssistant.timestampLabel,
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = latestAssistant?.body
                    ?: stringResource(R.string.recent_context_empty_body, assistantName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun buildDynamicGreeting(hourOfDay: Int, displayName: String): String {
    val cleanName = displayName.trim()
    return if (cleanName.isNotEmpty()) {
        when {
            hourOfDay < 12 -> stringResource(R.string.greeting_morning_named, cleanName)
            hourOfDay < 17 -> stringResource(R.string.greeting_afternoon_named, cleanName)
            else -> stringResource(R.string.greeting_evening_named, cleanName)
        }
    } else {
        when {
            hourOfDay < 12 -> stringResource(R.string.greeting_morning_neutral)
            hourOfDay < 17 -> stringResource(R.string.greeting_afternoon_neutral)
            else -> stringResource(R.string.greeting_evening_neutral)
        }
    }
}

@Composable
private fun QuickPromptPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick, role = Role.Button),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemindersBottomSheet(
    reminders: List<ReminderEntity>,
    onDismiss: () -> Unit,
    onAddReminder: (String, String) -> Unit,
    onToggleReminder: (Long, Boolean) -> Unit,
    onDeleteReminder: (Long) -> Unit
) {
    var titleInput by remember { mutableStateOf("") }
    var timeInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.sheet_reminders_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.sheet_close))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    placeholder = { Text(stringResource(R.string.sheet_add_reminder_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("reminder_title_input"),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    )
                )
                OutlinedTextField(
                    value = timeInput,
                    onValueChange = { timeInput = it },
                    placeholder = { Text(stringResource(R.string.sheet_add_reminder_time_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(0.85f),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    )
                )
            }

            Button(
                onClick = {
                    if (titleInput.isNotBlank()) {
                        onAddReminder(titleInput, timeInput)
                        titleInput = ""
                        timeInput = ""
                    }
                },
                enabled = titleInput.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_reminder_button"),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(text = stringResource(R.string.sheet_add_button))
            }

            if (reminders.isEmpty()) {
                Text(
                    text = stringResource(R.string.sheet_reminders_empty_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(240.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(reminders, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleReminder(item.id, !item.isCompleted) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                    contentDescription = item.title,
                                    tint = if (item.isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (item.isCompleted) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                                        textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                    )
                                    Text(
                                        text = item.timeLabel,
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeleteReminder(item.id) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete reminder",
                                        tint = MaterialTheme.colorScheme.outline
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationsBottomSheet(
    notifications: List<NotificationItemEntity>,
    onDismiss: () -> Unit,
    onMarkRead: (Long) -> Unit,
    onToggleUnread: (Long, Boolean) -> Unit,
    onMarkAllRead: () -> Unit,
    onClearAll: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredNotifications = remember(notifications, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) {
            notifications
        } else {
            notifications.filter {
                it.sender.lowercase().contains(q) ||
                    it.title.lowercase().contains(q) ||
                    it.summary.lowercase().contains(q) ||
                    it.category.lowercase().contains(q)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.sheet_notifications_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (notifications.any { it.isUnread }) {
                        TextButton(
                            onClick = onMarkAllRead,
                            modifier = Modifier.testTag("mark_all_notifications_read")
                        ) {
                            Text(text = stringResource(R.string.sheet_mark_all_read))
                        }
                    }
                    if (notifications.isNotEmpty()) {
                        TextButton(
                            onClick = onClearAll,
                            modifier = Modifier.testTag("clear_all_notifications_button")
                        ) {
                            Text(text = "Clear all", color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        TextButton(onClick = onDismiss) {
                            Text(text = stringResource(R.string.sheet_close))
                        }
                    }
                }
            }

            if (notifications.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search sender, title, or category") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notifications_search_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    )
                )
            }

            if (filteredNotifications.isEmpty()) {
                Text(
                    text = if (notifications.isEmpty()) {
                        stringResource(R.string.sheet_notifications_empty_desc)
                    } else {
                        "No notifications match \"$searchQuery\"."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(270.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredNotifications, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                when {
                                    item.isImportant && item.isUnread -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
                                    item.isUnread -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                }
                            ),
                            modifier = Modifier.clickable {
                                if (item.isUnread) {
                                    onMarkRead(item.id)
                                } else {
                                    onToggleUnread(item.id, true)
                                }
                            }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (item.isUnread) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(SaarthiAccent)
                                            )
                                        }
                                        Text(
                                            text = "${item.sender} · ${item.title}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = item.timeLabel,
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "[${item.category}]",
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (item.isImportant) {
                                        Text(
                                            text = "IMPORTANT",
                                            style = MonoSmallStyle,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    Text(
                                        text = if (item.isUnread) "Tap to mark read" else "Tap to mark unread",
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                                Text(
                                    text = item.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
