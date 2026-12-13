package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.ModelLoadState
import com.example.data.preferences.SaarthiSettingsState
import com.example.ui.components.GlassCard
import com.example.ui.components.SaarthiBrandPill
import com.example.ui.components.SaarthiSwitch
import com.example.ui.theme.MonoSmallStyle

@Composable
fun SettingsScreen(
    settings: SaarthiSettingsState,
    modelState: ModelLoadState,
    onReloadModel: () -> Unit,
    onToggleLocalMemory: (Boolean) -> Unit,
    onToggleAutoClearVoice: (Boolean) -> Unit,
    onToggleMicrophone: (Boolean) -> Unit,
    onToggleNotificationsDigest: (Boolean) -> Unit,
    onToggleCalendarReminders: (Boolean) -> Unit,
    onToggleCloudFallback: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 120.dp)
            .widthIn(max = 600.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top App Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SaarthiBrandPill(modifier = Modifier.testTag("settings_brand_pill"))

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.76f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_badge_encrypted),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Settings Headline
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.settings_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Privacy Glass Section
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_privacy_card"),
            shape = RoundedCornerShape(24.dp),
            contentPadding = 24.dp
        ) {
            SectionHeader(
                icon = Icons.Outlined.Shield,
                title = stringResource(R.string.settings_section_privacy)
            )
            Spacer(modifier = Modifier.height(14.dp))

            SettingsToggleRow(
                title = stringResource(R.string.settings_local_memory_title),
                description = stringResource(R.string.settings_local_memory_desc),
                checked = settings.localMemoryOnly,
                onCheckedChange = onToggleLocalMemory,
                testTag = "toggle_local_memory"
            )
            Spacer(modifier = Modifier.height(10.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_auto_clear_title),
                description = stringResource(R.string.settings_auto_clear_desc),
                checked = settings.autoClearVoiceAudio,
                onCheckedChange = onToggleAutoClearVoice,
                testTag = "toggle_auto_clear_voice"
            )
        }

        // Permissions Glass Section
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_permissions_card"),
            shape = RoundedCornerShape(24.dp),
            contentPadding = 24.dp
        ) {
            SectionHeader(
                icon = Icons.Outlined.AdminPanelSettings,
                title = stringResource(R.string.settings_section_permissions)
            )
            Spacer(modifier = Modifier.height(12.dp))

            SettingsToggleRow(
                title = stringResource(R.string.settings_perm_microphone),
                description = null,
                checked = settings.microphoneAccess,
                onCheckedChange = onToggleMicrophone,
                testTag = "toggle_microphone_access"
            )
            Spacer(modifier = Modifier.height(6.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_perm_notifications),
                description = null,
                checked = settings.notificationsDigest,
                onCheckedChange = onToggleNotificationsDigest,
                testTag = "toggle_notifications_digest"
            )
            Spacer(modifier = Modifier.height(6.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_perm_calendar),
                description = null,
                checked = settings.calendarAndReminders,
                onCheckedChange = onToggleCalendarReminders,
                testTag = "toggle_calendar_reminders"
            )
        }

        // Model Glass Section wired to LlmManager ModelLoadState using existing UI elements only
        val modelSizeLabel = when (modelState) {
            is ModelLoadState.Loaded -> modelState.formattedSize
            else -> stringResource(R.string.settings_model_size)
        }
        val modelDescription = when (modelState) {
            is ModelLoadState.Loaded -> stringResource(R.string.settings_model_desc_loaded)
            is ModelLoadState.Loading -> stringResource(R.string.settings_model_desc_loading)
            is ModelLoadState.NotLoaded -> stringResource(R.string.settings_model_desc_not_loaded)
            is ModelLoadState.Error -> modelState.message
        }
        val modelStatusLabel = when (modelState) {
            is ModelLoadState.Loaded -> stringResource(R.string.settings_model_status_loaded)
            is ModelLoadState.Loading -> stringResource(R.string.settings_model_status_loading)
            is ModelLoadState.NotLoaded -> stringResource(R.string.settings_model_status_not_loaded)
            is ModelLoadState.Error -> stringResource(R.string.settings_model_status_error)
        }
        val modelStatusTextColor = when (modelState) {
            is ModelLoadState.Loaded -> MaterialTheme.colorScheme.primary
            is ModelLoadState.Error -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurface
        }
        val modelStatusBorderColor = when (modelState) {
            is ModelLoadState.Loaded -> MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
            is ModelLoadState.Error -> MaterialTheme.colorScheme.error.copy(alpha = 0.48f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f)
        }

        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_model_card"),
            shape = RoundedCornerShape(24.dp),
            contentPadding = 24.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(
                    icon = Icons.Outlined.Memory,
                    title = stringResource(R.string.settings_section_model)
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = modelSizeLabel,
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = modelState !is ModelLoadState.Loading) { onReloadModel() }
                    .padding(vertical = 2.dp)
                    .testTag("settings_model_status_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_model_nano_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = modelDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (modelState is ModelLoadState.Error) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, modelStatusBorderColor),
                    modifier = Modifier.testTag("settings_model_status_badge")
                ) {
                    Text(
                        text = modelStatusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = modelStatusTextColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            SettingsToggleRow(
                title = stringResource(R.string.settings_cloud_fallback_title),
                description = stringResource(R.string.settings_cloud_fallback_desc),
                checked = settings.cloudFallback,
                onCheckedChange = onToggleCloudFallback,
                testTag = "toggle_cloud_fallback"
            )
        }

        // About Glass Section
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_about_card"),
            shape = RoundedCornerShape(24.dp),
            contentPadding = 24.dp
        ) {
            SectionHeader(
                icon = Icons.Outlined.Info,
                title = stringResource(R.string.settings_section_about)
            )
            Spacer(modifier = Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_about_version_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.settings_about_version_value),
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_about_engine_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.settings_about_engine_value),
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    description: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SaarthiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescriptionText = title,
            modifier = Modifier.testTag(testTag)
        )
    }
}
