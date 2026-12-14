package com.example.ui.screens

import android.graphics.BitmapFactory
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ContactPage
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.ModelLoadState
import com.example.data.local.NotificationAppFilterEntity
import com.example.data.preferences.CloudProviderType
import com.example.data.preferences.ResponseStyle
import com.example.data.preferences.SaarthiSettingsState
import com.example.data.profile.ProfileLocalHelper
import com.example.ui.components.GlassCard
import com.example.ui.components.SaarthiBrandPill
import com.example.ui.components.SaarthiSwitch
import com.example.ui.theme.MonoSmallStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: SaarthiSettingsState,
    modelState: ModelLoadState,
    onReloadModel: () -> Unit,
    onSaveProfile: (preferredName: String, fullName: String, formOfAddress: String) -> Unit,
    onProfilePhotoSelected: (localPath: String) -> Unit,
    onRemoveProfilePhoto: () -> Unit,
    onUpdateAssistantName: (String) -> Unit,
    onSelectResponseStyle: (ResponseStyle) -> Unit,
    onToggleGreetingPersonalization: (Boolean) -> Unit,
    onToggleIdentitySuggestion: (Boolean) -> Unit,
    onResetPersonalization: () -> Unit,
    onToggleLocalMemory: (Boolean) -> Unit,
    onToggleAutoClearVoice: (Boolean) -> Unit,
    onToggleMicrophone: (Boolean) -> Unit,
    onToggleNotificationsDigest: (Boolean) -> Unit,
    onToggleCalendarReminders: (Boolean) -> Unit,
    onToggleCloudFallback: (Boolean) -> Unit,
    hasCloudApiKey: Boolean = false,
    notificationAppFilters: List<NotificationAppFilterEntity> = emptyList(),
    onOpenCapabilitiesHub: () -> Unit = {},
    onToggleLocalOnlyMode: (Boolean) -> Unit = {},
    onToggleCloudSharePrivateContext: (Boolean) -> Unit = {},
    onSaveCloudProviderConfig: (CloudProviderType, String, String) -> Unit = { _, _, _ -> },
    onSaveCloudApiKey: (String) -> Unit = {},
    onClearCloudApiKey: () -> Unit = {},
    onToggleVoiceSpokenResponses: (Boolean) -> Unit = {},
    onSelectVoiceLanguage: (String) -> Unit = {},
    onToggleVoiceHistory: (Boolean) -> Unit = {},
    onUpdateNotificationAppFilter: (NotificationAppFilterEntity) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var preferredNameInput by remember(settings.profile.preferredName) {
        mutableStateOf(settings.profile.preferredName)
    }
    var fullNameInput by remember(settings.profile.fullName) {
        mutableStateOf(settings.profile.fullName)
    }
    var formOfAddressInput by remember(settings.profile.preferredFormOfAddress) {
        mutableStateOf(settings.profile.preferredFormOfAddress)
    }
    var assistantNameInput by remember(settings.personalization.assistantDisplayName) {
        mutableStateOf(settings.personalization.assistantDisplayName)
    }
    var cloudProviderSelection by remember(settings.cloudProviderType) {
        mutableStateOf(settings.cloudProviderType)
    }
    var cloudEndpointInput by remember(settings.cloudProviderEndpoint) {
        mutableStateOf(settings.cloudProviderEndpoint)
    }
    var cloudModelInput by remember(settings.cloudModelName) {
        mutableStateOf(settings.cloudModelName)
    }
    var cloudApiKeyInput by remember { mutableStateOf("") }
    var cloudSavedFeedback by remember { mutableStateOf(false) }

    var profileSavedFeedback by remember { mutableStateOf(false) }
    var showContactConsentDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(cloudSavedFeedback) {
        if (cloudSavedFeedback) {
            kotlinx.coroutines.delay(2000L)
            cloudSavedFeedback = false
        }
    }

    LaunchedEffect(profileSavedFeedback) {
        if (profileSavedFeedback) {
            kotlinx.coroutines.delay(2000L)
            profileSavedFeedback = false
        }
    }

    // Zero-permission Android Photo Picker for optional profile photo
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val savedPath = ProfileLocalHelper.saveProfilePhoto(context, uri)
                if (savedPath != null) {
                    onProfilePhotoSelected(savedPath)
                }
            }
        }
    }

    // Explicit opt-in system Contact Picker — never silently enumerates contacts
    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { contactUri ->
        if (contactUri != null) {
            coroutineScope.launch {
                val suggestion = ProfileLocalHelper.readSelectedContactSuggestion(context, contactUri)
                if (suggestion != null) {
                    // Populate editable inputs; manual values always remain editable before saving
                    if (preferredNameInput.isBlank()) {
                        preferredNameInput = suggestion.preferredName
                    }
                    if (fullNameInput.isBlank()) {
                        fullNameInput = suggestion.fullName
                    }
                }
            }
        }
    }

    // Decode saved profile bitmap off the main thread
    val avatarBitmap by produceState<ImageBitmap?>(initialValue = null, settings.profile.profileImagePath) {
        value = withContext(Dispatchers.IO) {
            val path = settings.profile.profileImagePath
            if (path.isBlank()) {
                null
            } else {
                val file = File(path)
                if (file.exists()) {
                    BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                } else {
                    null
                }
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .widthIn(max = 600.dp),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top App Header
        item(key = "settings_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SaarthiBrandPill(
                    brandName = settings.personalization.effectiveAssistantName,
                    modifier = Modifier.testTag("settings_brand_pill")
                )

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)),
                    shadowElevation = 0.dp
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
        }

        // Settings Headline
        item(key = "settings_headline") {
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
        }

        // Profile Glass Section
        item(key = "settings_profile") {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_profile_card"),
                shape = RoundedCornerShape(24.dp),
                contentPadding = 24.dp
            ) {
            SectionHeader(
                icon = Icons.Outlined.Person,
                title = stringResource(R.string.settings_section_profile)
            )
            Spacer(modifier = Modifier.height(14.dp))

            // Profile Avatar + Photo Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(
                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (avatarBitmap != null) {
                        Image(
                            bitmap = avatarBitmap!!,
                            contentDescription = stringResource(R.string.cd_profile_avatar),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val initials = preferredNameInput.trim().take(1).uppercase()
                        if (initials.isNotEmpty()) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = stringResource(R.string.cd_profile_avatar),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    GlassActionPill(
                        label = stringResource(R.string.settings_profile_pick_photo),
                        icon = Icons.Outlined.PhotoCamera,
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("profile_pick_photo_button")
                    )
                    if (settings.profile.profileImagePath.isNotBlank()) {
                        GlassActionPill(
                            label = stringResource(R.string.settings_profile_remove_photo),
                            onClick = onRemoveProfilePhoto,
                            modifier = Modifier.testTag("profile_remove_photo_button")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            SettingsInputField(
                value = preferredNameInput,
                onValueChange = { preferredNameInput = it },
                label = stringResource(R.string.settings_profile_preferred_name_label),
                placeholder = stringResource(R.string.settings_profile_preferred_name_hint),
                modifier = Modifier.testTag("profile_preferred_name_input")
            )
            Spacer(modifier = Modifier.height(10.dp))

            SettingsInputField(
                value = fullNameInput,
                onValueChange = { fullNameInput = it },
                label = stringResource(R.string.settings_profile_full_name_label),
                placeholder = stringResource(R.string.settings_profile_full_name_hint),
                modifier = Modifier.testTag("profile_full_name_input")
            )
            Spacer(modifier = Modifier.height(10.dp))

            SettingsInputField(
                value = formOfAddressInput,
                onValueChange = { formOfAddressInput = it },
                label = stringResource(R.string.settings_profile_address_label),
                placeholder = stringResource(R.string.settings_profile_address_hint),
                modifier = Modifier.testTag("profile_address_input")
            )

            Spacer(modifier = Modifier.height(14.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        onSaveProfile(preferredNameInput, fullNameInput, formOfAddressInput)
                        profileSavedFeedback = true
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("profile_save_button")
                ) {
                    Text(
                        text = if (profileSavedFeedback) {
                            stringResource(R.string.settings_profile_saved)
                        } else {
                            stringResource(R.string.settings_profile_save)
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                if (settings.personalization.identitySuggestionEnabled) {
                    GlassActionPill(
                        label = stringResource(R.string.settings_profile_suggest_contact),
                        icon = Icons.Outlined.ContactPage,
                        onClick = { showContactConsentDialog = true },
                        modifier = Modifier.testTag("profile_suggest_contact_button")
                    )
                }
            }
        }
        }

        // Personalization Glass Section
        item(key = "settings_personalization") {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_personalization_card"),
                shape = RoundedCornerShape(24.dp),
                contentPadding = 24.dp
            ) {
            SectionHeader(
                icon = Icons.Outlined.Tune,
                title = stringResource(R.string.settings_section_personalization)
            )
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsInputField(
                    value = assistantNameInput,
                    onValueChange = { assistantNameInput = it },
                    label = stringResource(R.string.settings_assistant_name_label),
                    placeholder = stringResource(R.string.settings_assistant_name_hint),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("personalization_assistant_name_input")
                )
                Button(
                    onClick = { onUpdateAssistantName(assistantNameInput) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("personalization_save_assistant_name")
                ) {
                    Text(
                        text = stringResource(R.string.sheet_close),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.settings_response_style_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResponseStylePill(
                    label = stringResource(R.string.settings_style_concise),
                    selected = settings.personalization.responseStyle == ResponseStyle.CONCISE,
                    onClick = { onSelectResponseStyle(ResponseStyle.CONCISE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("style_concise")
                )
                ResponseStylePill(
                    label = stringResource(R.string.settings_style_balanced),
                    selected = settings.personalization.responseStyle == ResponseStyle.BALANCED,
                    onClick = { onSelectResponseStyle(ResponseStyle.BALANCED) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("style_balanced")
                )
                ResponseStylePill(
                    label = stringResource(R.string.settings_style_detailed),
                    selected = settings.personalization.responseStyle == ResponseStyle.DETAILED,
                    onClick = { onSelectResponseStyle(ResponseStyle.DETAILED) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("style_detailed")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            SettingsToggleRow(
                title = stringResource(R.string.settings_greeting_toggle_title),
                description = stringResource(R.string.settings_greeting_toggle_desc),
                checked = settings.personalization.greetingPersonalizationEnabled,
                onCheckedChange = onToggleGreetingPersonalization,
                testTag = "toggle_greeting_personalization"
            )
            Spacer(modifier = Modifier.height(10.dp))

            SettingsToggleRow(
                title = stringResource(R.string.settings_identity_suggestion_title),
                description = stringResource(R.string.settings_identity_suggestion_desc),
                checked = settings.personalization.identitySuggestionEnabled,
                onCheckedChange = onToggleIdentitySuggestion,
                testTag = "toggle_identity_suggestion"
            )

            Spacer(modifier = Modifier.height(14.dp))

            GlassActionPill(
                label = stringResource(R.string.settings_profile_reset),
                icon = Icons.Outlined.RestartAlt,
                onClick = { showResetConfirmDialog = true },
                modifier = Modifier.testTag("profile_reset_personalization_button")
            )
        }
        }

        // Privacy Glass Section
        item(key = "settings_privacy") {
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
        }

        // Permissions Glass Section
        item(key = "settings_permissions") {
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
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.testTag("open_notification_access_settings")
                ) {
                    Text("Notification access")
                }

                GlassActionPill(
                    label = "Capabilities & Permissions Hub",
                    icon = Icons.Outlined.Widgets,
                    onClick = onOpenCapabilitiesHub,
                    modifier = Modifier.testTag("open_capabilities_hub_button")
                )
            }

            if (notificationAppFilters.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Per-app notification capture filters",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
                notificationAppFilters.take(8).forEach { filter ->
                    SettingsToggleRow(
                        title = filter.appLabel.ifBlank { filter.packageName },
                        description = if (filter.markImportant) "Marked as important app" else "Standard notification capture",
                        checked = filter.captureEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateNotificationAppFilter(filter.copy(captureEnabled = enabled))
                        },
                        testTag = "notif_filter_${filter.packageName}"
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
        }

        // Voice Experience Section
        item(key = "settings_voice") {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_voice_card"),
                shape = RoundedCornerShape(24.dp),
                contentPadding = 24.dp
            ) {
            SectionHeader(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "Voice experience"
            )
            Spacer(modifier = Modifier.height(14.dp))

            SettingsToggleRow(
                title = "Spoken responses (local TTS)",
                description = "Read assistant replies aloud using Android Text-to-Speech. Interrupt anytime from chat.",
                checked = settings.voiceSpokenResponses,
                onCheckedChange = onToggleVoiceSpokenResponses,
                testTag = "toggle_voice_spoken_responses"
            )
            Spacer(modifier = Modifier.height(10.dp))
            SettingsToggleRow(
                title = "Save voice transcripts in chat",
                description = "Keep spoken prompts in local conversation history.",
                checked = settings.voiceHistoryEnabled,
                onCheckedChange = onToggleVoiceHistory,
                testTag = "toggle_voice_history"
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Speech & voice language",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            val languages = listOf("" to "System", "en-US" to "en-US", "en-IN" to "en-IN", "hi-IN" to "hi-IN")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                languages.forEach { (tag, label) ->
                    ResponseStylePill(
                        label = label,
                        selected = settings.voiceLanguageTag == tag,
                        onClick = { onSelectVoiceLanguage(tag) },
                        modifier = Modifier
                            .widthIn(min = 72.dp)
                            .testTag("voice_lang_${tag.ifBlank { "system" }}")
                    )
                }
            }
        }
        }

        // Model Glass Section wired to LlmManager ModelLoadState
        item(key = "settings_model") {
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
                title = "Local-only mode",
                description = "Keep 100% of inference on-device with Gemma 3n. Disables all cloud AI requests.",
                checked = settings.localOnlyMode,
                onCheckedChange = onToggleLocalOnlyMode,
                testTag = "toggle_local_only_mode"
            )
        }
        }

        // Optional Hybrid Cloud AI Section (Disabled by default; Keystore AES-256-GCM key storage)
        item(key = "settings_cloud_ai") {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_cloud_ai_card"),
                shape = RoundedCornerShape(24.dp),
                contentPadding = 24.dp
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(
                    icon = Icons.Outlined.Cloud,
                    title = "Optional Cloud AI"
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                    border = BorderStroke(
                        1.dp,
                        if (hasCloudApiKey) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f)
                        }
                    )
                ) {
                    Text(
                        text = if (hasCloudApiKey) "Keystore encrypted" else "No API key",
                        style = MonoSmallStyle,
                        color = if (hasCloudApiKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            SettingsToggleRow(
                title = "Enable optional cloud AI escalation",
                description = if (settings.localOnlyMode) {
                    "Turn off Local-only mode above to enable cloud fallback."
                } else {
                    "Used only for explicit cloud prompts, long documents, or if Gemma 3n is unavailable. Automatically falls back to local Gemma on error."
                },
                checked = settings.cloudFallback && !settings.localOnlyMode,
                onCheckedChange = { enabled ->
                    if (!settings.localOnlyMode) onToggleCloudFallback(enabled)
                },
                testTag = "toggle_cloud_fallback"
            )

            Spacer(modifier = Modifier.height(10.dp))

            SettingsToggleRow(
                title = "Allow sharing private context with cloud",
                description = "Off by default. When off, prompts referencing notifications, contacts, calendar, or location always stay on-device.",
                checked = settings.cloudSharePrivateContext,
                onCheckedChange = onToggleCloudSharePrivateContext,
                testTag = "toggle_cloud_share_private_context"
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResponseStylePill(
                    label = "OpenAI-Compat",
                    selected = cloudProviderSelection == CloudProviderType.OPENAI_COMPATIBLE,
                    onClick = {
                        cloudProviderSelection = CloudProviderType.OPENAI_COMPATIBLE
                        if (cloudEndpointInput.contains("generativelanguage.googleapis.com") || cloudEndpointInput.isBlank()) {
                            cloudEndpointInput = CloudProviderType.OPENAI_COMPATIBLE.defaultEndpoint
                            cloudModelInput = CloudProviderType.OPENAI_COMPATIBLE.defaultModel
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("cloud_provider_openai")
                )
                ResponseStylePill(
                    label = "Gemini REST",
                    selected = cloudProviderSelection == CloudProviderType.GEMINI_REST,
                    onClick = {
                        cloudProviderSelection = CloudProviderType.GEMINI_REST
                        if (cloudEndpointInput.contains("api.openai.com") || cloudEndpointInput.isBlank()) {
                            cloudEndpointInput = CloudProviderType.GEMINI_REST.defaultEndpoint
                            cloudModelInput = CloudProviderType.GEMINI_REST.defaultModel
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("cloud_provider_gemini")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            SettingsInputField(
                value = cloudEndpointInput,
                onValueChange = { cloudEndpointInput = it },
                label = "HTTPS endpoint URL",
                placeholder = "https://api.openai.com/v1/chat/completions",
                modifier = Modifier.testTag("cloud_endpoint_input")
            )
            Spacer(modifier = Modifier.height(10.dp))
            SettingsInputField(
                value = cloudModelInput,
                onValueChange = { cloudModelInput = it },
                label = "Cloud model ID",
                placeholder = "gpt-4o-mini or gemini-2.5-flash",
                modifier = Modifier.testTag("cloud_model_input")
            )
            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = cloudApiKeyInput,
                onValueChange = { cloudApiKeyInput = it },
                label = {
                    Text(
                        if (hasCloudApiKey) "Replace API key (stored in Keystore)" else "Provider API key",
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                placeholder = { Text("Paste key (never logged or hardcoded)", style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(16.dp),
                textStyle = MaterialTheme.typography.bodyMedium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.30f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cloud_api_key_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onSaveCloudProviderConfig(cloudProviderSelection, cloudEndpointInput, cloudModelInput)
                        if (cloudApiKeyInput.isNotBlank()) {
                            onSaveCloudApiKey(cloudApiKeyInput)
                            cloudApiKeyInput = ""
                        }
                        cloudSavedFeedback = true
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("cloud_save_config_button")
                ) {
                    Text(
                        text = if (cloudSavedFeedback) "Saved" else "Save cloud config",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                if (hasCloudApiKey) {
                    GlassActionPill(
                        label = "Remove key",
                        onClick = {
                            cloudApiKeyInput = ""
                            onClearCloudApiKey()
                        },
                        modifier = Modifier.testTag("cloud_clear_key_button")
                    )
                }
            }
        }
        }

        // About Glass Section
        item(key = "settings_about") {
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

    if (showContactConsentDialog) {
        AlertDialog(
            onDismissRequest = { showContactConsentDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    text = stringResource(R.string.settings_contact_consent_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_contact_consent_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showContactConsentDialog = false
                        contactPickerLauncher.launch(null)
                    }
                ) {
                    Text(stringResource(R.string.settings_contact_consent_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { showContactConsentDialog = false }) {
                    Text(stringResource(R.string.chat_cancel))
                }
            }
        )
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    text = stringResource(R.string.settings_reset_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_reset_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirmDialog = false
                        preferredNameInput = ""
                        fullNameInput = ""
                        formOfAddressInput = ""
                        assistantNameInput = "Saarthi"
                        onResetPersonalization()
                    },
                    modifier = Modifier.testTag("confirm_reset_personalization")
                ) {
                    Text(
                        text = stringResource(R.string.settings_reset_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text(stringResource(R.string.chat_cancel))
                }
            }
        )
    }
}

@Composable
private fun SettingsInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.30f)
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun ResponseStylePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick, role = Role.RadioButton),
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        },
        border = if (selected) {
            null
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f))
        }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GlassActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Surface(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick, role = Role.Button),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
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
