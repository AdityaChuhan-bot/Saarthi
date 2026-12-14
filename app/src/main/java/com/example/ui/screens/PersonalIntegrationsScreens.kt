package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.actions.ActionId
import com.example.actions.ActionRequest
import com.example.actions.PendingApproval
import com.example.actions.PermissionManager
import com.example.data.local.SavedLocationEntity
import com.example.integrations.calendar.FreeTimeSlot
import com.example.integrations.calendar.SaarthiCalendarEvent
import com.example.integrations.contacts.ContactsIntegration
import com.example.integrations.contacts.SaarthiContact
import com.example.integrations.location.LocationIntegration
import com.example.integrations.location.LocationSnapshot
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassIconButton
import com.example.ui.theme.MonoSmallStyle
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SUB_CARD_SHAPE = RoundedCornerShape(20.dp)
private val SUB_FEEDBACK_SHAPE = RoundedCornerShape(18.dp)
private val SUB_INPUT_SHAPE = RoundedCornerShape(16.dp)

private val SYSTEM_SETTINGS_PANELS = listOf(
    "wifi" to "Wi-Fi",
    "bluetooth" to "Bluetooth",
    "display" to "Display",
    "sound" to "Sound",
    "app_details" to "App info"
)

private val CALENDAR_EVENT_DATE_FORMAT = ThreadLocal.withInitial {
    SimpleDateFormat("EEE, MMM d · h:mm a", Locale.getDefault())
}

private val CALENDAR_SLOT_TIME_FORMAT = ThreadLocal.withInitial {
    SimpleDateFormat("h:mm a", Locale.getDefault())
}

private fun formatEventDateTime(millis: Long): String =
    CALENDAR_EVENT_DATE_FORMAT.get()?.format(Date(millis)).orEmpty()

private fun formatSlotTime(millis: Long): String =
    CALENDAR_SLOT_TIME_FORMAT.get()?.format(Date(millis)).orEmpty()

@Composable
internal fun HubSubScreenScaffold(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    feedbackMessage: String?,
    pendingApproval: PendingApproval?,
    onApproveAction: (String) -> Unit,
    onDenyAction: (String) -> Unit,
    content: LazyListScope.() -> Unit
) {
    BackHandler(onBack = onBack)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .widthIn(max = 620.dp),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "sub_header", contentType = "sub_header") {
            HubSubScreenHeader(
                title = title,
                subtitle = subtitle,
                onBack = onBack
            )
        }

        if (!feedbackMessage.isNullOrBlank()) {
            item(key = "sub_feedback", contentType = "sub_feedback") {
                HubSubFeedbackCard(feedbackMessage = feedbackMessage)
            }
        }

        if (pendingApproval != null) {
            item(key = "sub_approval", contentType = "sub_approval") {
                val approveCallback = remember(pendingApproval.approvalId, onApproveAction) {
                    { onApproveAction(pendingApproval.approvalId) }
                }
                val denyCallback = remember(pendingApproval.approvalId, onDenyAction) {
                    { onDenyAction(pendingApproval.approvalId) }
                }
                ActionApprovalGlassCard(
                    approval = pendingApproval,
                    onApprove = approveCallback,
                    onDeny = denyCallback
                )
            }
        }

        content()
    }
}

@Composable
private fun HubSubScreenHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back to capabilities",
            onClick = onBack,
            modifier = Modifier.testTag("hub_sub_back_button")
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HubSubFeedbackCard(feedbackMessage: String) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = SUB_FEEDBACK_SHAPE,
        contentPadding = 12.dp
    ) {
        Text(
            text = feedbackMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun ContactsHubScreen(
    contacts: List<SaarthiContact>,
    hasContactsPermission: Boolean,
    contactsIntegration: ContactsIntegration?,
    feedbackMessage: String?,
    pendingApproval: PendingApproval?,
    onBack: () -> Unit,
    onSearch: (String) -> Unit,
    onContactPicked: (SaarthiContact) -> Unit,
    onDispatchAction: (ActionRequest) -> Unit,
    onApproveAction: (String) -> Unit,
    onDenyAction: (String) -> Unit,
    onPermissionResult: () -> Unit
) {
    val context = LocalContext.current
    val permissionManager = remember(context) { PermissionManager(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var permissionDenied by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, onPermissionResult) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onPermissionResult()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionDenied = !granted
        onPermissionResult()
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri != null && contactsIntegration != null) {
            scope.launch {
                val picked = contactsIntegration.readPickedContact(uri)
                if (picked != null) onContactPicked(picked)
            }
        }
    }

    val onRequestPermission = remember(permLauncher) {
        { permLauncher.launch(Manifest.permission.READ_CONTACTS) }
    }
    val onOpenAppSettings = remember(context, permissionManager) {
        { context.startActivity(permissionManager.createAppDetailsSettingsIntent()) }
    }
    val onPickContact = remember(pickerLauncher) {
        { pickerLauncher.launch(null) }
    }

    HubSubScreenScaffold(
        title = "Contacts",
        subtitle = "Local-only contact search & picker — never uploaded to cloud automatically.",
        onBack = onBack,
        feedbackMessage = feedbackMessage,
        pendingApproval = pendingApproval,
        onApproveAction = onApproveAction,
        onDenyAction = onDenyAction
    ) {
        item(key = "contacts_search_card", contentType = "contacts_search_card") {
            ContactsSearchCard(
                hasContactsPermission = hasContactsPermission,
                permissionDenied = permissionDenied,
                onSearch = onSearch,
                onRequestPermission = onRequestPermission,
                onOpenAppSettings = onOpenAppSettings,
                onPickContact = onPickContact
            )
        }

        items(
            items = contacts,
            key = { it.id },
            contentType = { "contact_card" }
        ) { contact ->
            ContactResultCard(
                contact = contact,
                onDispatchAction = onDispatchAction
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactsSearchCard(
    hasContactsPermission: Boolean,
    permissionDenied: Boolean,
    onSearch: (String) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onPickContact: () -> Unit
) {
    // Scoped locally so typing never recomposes the contact result list below
    var query by remember { mutableStateOf("") }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        if (!hasContactsPermission) {
            Text(
                text = if (permissionDenied) {
                    "Contacts permission was denied. Enable READ_CONTACTS in Settings > Apps > Saarthi > Permissions, or use Android's Contact Picker."
                } else {
                    "READ_CONTACTS is only used on-device to resolve names for calls, SMS drafts, and emails. You can also use Android's Contact Picker without granting full access."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (permissionDenied) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search name, phone, or email") },
            singleLine = true,
            shape = SUB_INPUT_SHAPE,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("contacts_search_input")
        )
        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (hasContactsPermission) onSearch(query)
                    else onRequestPermission()
                },
                shape = CircleShape,
                modifier = Modifier.testTag("contacts_search_button")
            ) {
                Text(if (hasContactsPermission) "Search contacts" else "Grant READ_CONTACTS")
            }
            if (!hasContactsPermission && permissionDenied) {
                Button(
                    onClick = onOpenAppSettings,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("contacts_open_app_settings_button")
                ) {
                    Text("Open App Permissions")
                }
            }
            Button(
                onClick = onPickContact,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.testTag("contacts_picker_button")
            ) {
                Text("Pick contact")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactResultCard(
    contact: SaarthiContact,
    onDispatchAction: (ActionRequest) -> Unit
) {
    val phonesText = remember(contact.phoneNumbers) {
        contact.phoneNumbers.joinToString(" · ").ifEmpty { "No phone number" }
    }
    val emailsText = remember(contact.emails) {
        contact.emails.joinToString(" · ")
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = SUB_CARD_SHAPE,
        contentPadding = 16.dp
    ) {
        Text(
            text = contact.displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = phonesText,
            style = MonoSmallStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (emailsText.isNotEmpty()) {
            Text(
                text = emailsText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            contact.primaryPhone?.let { phone ->
                Button(
                    onClick = {
                        onDispatchAction(
                            ActionRequest(
                                actionId = ActionId.PLACE_CALL_HANDOFF,
                                parameters = mapOf("phone_number" to phone, "contact_name" to contact.displayName),
                                rationale = "Open phone dialer for ${contact.displayName} ($phone)."
                            )
                        )
                    },
                    shape = CircleShape
                ) { Text("Call") }
                Button(
                    onClick = {
                        onDispatchAction(
                            ActionRequest(
                                actionId = ActionId.SEND_SMS_HANDOFF,
                                parameters = mapOf("phone_number" to phone, "body" to "Hi ${contact.displayName}, "),
                                rationale = "Open native SMS composer for ${contact.displayName} ($phone)."
                            )
                        )
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) { Text("SMS draft") }
            }
            contact.primaryEmail?.let { email ->
                Button(
                    onClick = {
                        onDispatchAction(
                            ActionRequest(
                                actionId = ActionId.PREPARE_EMAIL_DRAFT,
                                parameters = mapOf("email" to email, "subject" to "Hello ${contact.displayName}"),
                                rationale = "Open email draft to $email."
                            )
                        )
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) { Text("Email") }
            }
        }
    }
}

@Composable
fun CalendarHubScreen(
    events: List<SaarthiCalendarEvent>,
    freeSlots: List<FreeTimeSlot>,
    conflictsCount: Int,
    hasCalendarRead: Boolean,
    feedbackMessage: String?,
    pendingApproval: PendingApproval?,
    onBack: () -> Unit,
    onRefreshCalendar: () -> Unit,
    onDispatchAction: (ActionRequest) -> Unit,
    onApproveAction: (String) -> Unit,
    onDenyAction: (String) -> Unit,
    onPermissionResult: () -> Unit
) {
    val context = LocalContext.current
    val permissionManager = remember(context) { PermissionManager(context.applicationContext) }
    var permissionDenied by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, onPermissionResult) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onPermissionResult()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionDenied = results.values.any { !it }
        onPermissionResult()
        onRefreshCalendar()
    }

    LaunchedEffect(hasCalendarRead) {
        if (hasCalendarRead) onRefreshCalendar()
    }

    val onRequestPermission = remember(permLauncher) {
        {
            permLauncher.launch(
                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
            )
        }
    }
    val onOpenAppSettings = remember(context, permissionManager) {
        { context.startActivity(permissionManager.createAppDetailsSettingsIntent()) }
    }

    HubSubScreenScaffold(
        title = "Calendar",
        subtitle = "Android Calendar Provider with conflict checks, open slots, and Intent fallback.",
        onBack = onBack,
        feedbackMessage = feedbackMessage,
        pendingApproval = pendingApproval,
        onApproveAction = onApproveAction,
        onDenyAction = onDenyAction
    ) {
        item(key = "calendar_create_card", contentType = "calendar_create_card") {
            CalendarCreateCard(
                hasCalendarRead = hasCalendarRead,
                permissionDenied = permissionDenied,
                onRequestPermission = onRequestPermission,
                onOpenAppSettings = onOpenAppSettings,
                onRefreshCalendar = onRefreshCalendar,
                onDispatchAction = onDispatchAction
            )
        }

        if (hasCalendarRead) {
            item(key = "calendar_free_slots", contentType = "calendar_free_slots") {
                CalendarFreeSlotsCard(
                    conflictsCount = conflictsCount,
                    freeSlots = freeSlots
                )
            }
        }

        items(
            items = events,
            key = { "${it.id}_${it.startMillis}" },
            contentType = { "calendar_event" }
        ) { ev ->
            CalendarEventCard(
                event = ev,
                onDispatchAction = onDispatchAction
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarCreateCard(
    hasCalendarRead: Boolean,
    permissionDenied: Boolean,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRefreshCalendar: () -> Unit,
    onDispatchAction: (ActionRequest) -> Unit
) {
    // Scoped locally so typing never recomposes free-slot or event list items
    var titleInput by remember { mutableStateOf("") }
    var locationInput by remember { mutableStateOf("") }
    var durationMinInput by remember { mutableStateOf("60") }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        if (!hasCalendarRead && permissionDenied) {
            Text(
                text = "Calendar permission was denied. Enable it in Settings > Apps > Saarthi > Permissions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!hasCalendarRead) {
                Button(
                    onClick = onRequestPermission,
                    shape = CircleShape,
                    modifier = Modifier.testTag("calendar_grant_button")
                ) { Text("Grant Calendar access") }
                if (permissionDenied) {
                    Button(
                        onClick = onOpenAppSettings,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("calendar_open_app_settings_button")
                    ) { Text("Open App Permissions") }
                }
            } else {
                Button(onClick = onRefreshCalendar, shape = CircleShape) { Text("Refresh 7 days") }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = titleInput,
            onValueChange = { titleInput = it },
            label = { Text("New event title") },
            singleLine = true,
            shape = SUB_INPUT_SHAPE,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("calendar_title_input")
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = locationInput,
                onValueChange = { locationInput = it },
                label = { Text("Location (optional)") },
                singleLine = true,
                shape = SUB_INPUT_SHAPE,
                modifier = Modifier.weight(1.4f)
            )
            OutlinedTextField(
                value = durationMinInput,
                onValueChange = { durationMinInput = it.filter { ch -> ch.isDigit() } },
                label = { Text("Minutes") },
                singleLine = true,
                shape = SUB_INPUT_SHAPE,
                modifier = Modifier.weight(0.7f)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                val clean = titleInput.trim()
                if (clean.isNotEmpty()) {
                    val startMs = System.currentTimeMillis() + 3_600_000L
                    val durMin = durationMinInput.toLongOrNull()?.coerceIn(15L, 480L) ?: 60L
                    onDispatchAction(
                        ActionRequest(
                            actionId = ActionId.CREATE_CALENDAR_EVENT,
                            parameters = mapOf(
                                "title" to clean,
                                "start_millis" to startMs.toString(),
                                "end_millis" to (startMs + durMin * 60_000L).toString(),
                                "location" to locationInput.trim()
                            ),
                            rationale = "Create calendar event '$clean' (uses Calendar app handoff if write permission is not granted)."
                        )
                    )
                    titleInput = ""
                    locationInput = ""
                }
            },
            enabled = titleInput.isNotBlank(),
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("calendar_create_event_button")
        ) {
            Text("Create event (starts in 1 hr)")
        }
    }
}

@Composable
private fun CalendarFreeSlotsCard(
    conflictsCount: Int,
    freeSlots: List<FreeTimeSlot>
) {
    val formattedSlots = remember(freeSlots) {
        freeSlots.take(4).map { slot ->
            "Open: ${formatSlotTime(slot.startMillis)} – ${formatSlotTime(slot.endMillis)}"
        }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = SUB_CARD_SHAPE,
        contentPadding = 16.dp
    ) {
        Text(
            text = "Schedule analysis · $conflictsCount conflict(s)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(6.dp))
        if (formattedSlots.isEmpty()) {
            Text(
                text = "No open 30-min slots left today before 9 PM.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            formattedSlots.forEach { slotLine ->
                Text(
                    text = slotLine,
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CalendarEventCard(
    event: SaarthiCalendarEvent,
    onDispatchAction: (ActionRequest) -> Unit
) {
    val formattedStart = remember(event.startMillis) { formatEventDateTime(event.startMillis) }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = SUB_CARD_SHAPE,
        contentPadding = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = formattedStart,
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.primary
                )
                if (event.location.isNotBlank()) {
                    Text(
                        text = event.location,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = {
                    onDispatchAction(
                        ActionRequest(
                            actionId = ActionId.DELETE_CALENDAR_EVENT,
                            parameters = mapOf("event_id" to event.id.toString(), "title" to event.title),
                            rationale = "Permanently delete '${event.title}' from Android Calendar."
                        )
                    )
                }
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete event",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun LocationAndSystemHubScreen(
    currentLocation: LocationSnapshot?,
    savedLocations: List<SavedLocationEntity>,
    hasLocationPermission: Boolean,
    feedbackMessage: String?,
    pendingApproval: PendingApproval?,
    onBack: () -> Unit,
    onRefreshLocation: () -> Unit,
    onDeleteSavedLocation: (Long) -> Unit,
    onDispatchAction: (ActionRequest) -> Unit,
    onApproveAction: (String) -> Unit,
    onDenyAction: (String) -> Unit,
    onPermissionResult: () -> Unit
) {
    val context = LocalContext.current
    val permissionManager = remember(context) { PermissionManager(context.applicationContext) }
    var permissionDenied by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, onPermissionResult) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onPermissionResult()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val anyGranted = results.values.any { it }
        permissionDenied = !anyGranted
        onPermissionResult()
        if (anyGranted) onRefreshLocation()
    }

    val onRequestPermission = remember(locPermLauncher) {
        {
            locPermLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
            )
        }
    }
    val onOpenAppSettings = remember(context, permissionManager) {
        { context.startActivity(permissionManager.createAppDetailsSettingsIntent()) }
    }

    HubSubScreenScaffold(
        title = "Location & System",
        subtitle = "Foreground location, saved places, Maps handoff, and Android settings panels.",
        onBack = onBack,
        feedbackMessage = feedbackMessage,
        pendingApproval = pendingApproval,
        onApproveAction = onApproveAction,
        onDenyAction = onDenyAction
    ) {
        item(key = "location_fix_card", contentType = "location_fix_card") {
            LocationFixCard(
                currentLocation = currentLocation,
                hasLocationPermission = hasLocationPermission,
                permissionDenied = permissionDenied,
                onRefreshLocation = onRefreshLocation,
                onRequestPermission = onRequestPermission,
                onOpenAppSettings = onOpenAppSettings,
                onDispatchAction = onDispatchAction
            )
        }

        if (savedLocations.isNotEmpty()) {
            item(key = "saved_locations_header", contentType = "section_header") {
                Text(
                    text = "Saved locations (${savedLocations.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            items(
                items = savedLocations,
                key = { it.id },
                contentType = { "saved_location" }
            ) { loc ->
                SavedLocationItemCard(
                    location = loc,
                    currentLocation = currentLocation,
                    onDeleteSavedLocation = onDeleteSavedLocation
                )
            }
        }

        item(key = "system_handoffs_card", contentType = "system_handoffs_card") {
            SystemHandoffsCard(onDispatchAction = onDispatchAction)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocationFixCard(
    currentLocation: LocationSnapshot?,
    hasLocationPermission: Boolean,
    permissionDenied: Boolean,
    onRefreshLocation: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onDispatchAction: (ActionRequest) -> Unit
) {
    var placeLabel by remember { mutableStateOf("") }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Text(
            text = "Foreground location",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = currentLocation?.let {
                "${it.formattedCoordinates()} (${it.provider}, ±${it.accuracyMeters.toInt()}m)"
            } ?: if (!hasLocationPermission && permissionDenied) {
                "Location permission was denied. Enable it in Settings > Apps > Saarthi > Permissions."
            } else {
                "No foreground fix captured yet. Saarthi never tracks location continuously."
            },
            style = MonoSmallStyle,
            color = if (!hasLocationPermission && permissionDenied) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (hasLocationPermission) onRefreshLocation()
                    else onRequestPermission()
                },
                shape = CircleShape,
                modifier = Modifier.testTag("location_fetch_button")
            ) {
                Text(if (hasLocationPermission) "Get current location" else "Grant location")
            }
            if (!hasLocationPermission && permissionDenied) {
                Button(
                    onClick = onOpenAppSettings,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("location_open_app_settings_button")
                ) { Text("Open App Permissions") }
            }
            Button(
                onClick = {
                    onDispatchAction(
                        ActionRequest(
                            actionId = ActionId.SHARE_LOCATION,
                            parameters = emptyMap(),
                            rationale = "Share your GPS coordinates through Android's share sheet."
                        )
                    )
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) { Text("Share location") }
        }

        if (currentLocation != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = placeLabel,
                    onValueChange = { placeLabel = it },
                    label = { Text("Save place as (e.g. Home)") },
                    singleLine = true,
                    shape = SUB_INPUT_SHAPE,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val label = placeLabel.trim()
                        if (label.isNotEmpty()) {
                            onDispatchAction(
                                ActionRequest(
                                    actionId = ActionId.SAVE_LOCATION,
                                    parameters = mapOf(
                                        "label" to label,
                                        "latitude" to currentLocation.latitude.toString(),
                                        "longitude" to currentLocation.longitude.toString()
                                    ),
                                    rationale = "Save '$label' locally."
                                )
                            )
                            placeLabel = ""
                        }
                    },
                    enabled = placeLabel.isNotBlank(),
                    shape = CircleShape
                ) { Text("Save") }
            }
        }
    }
}

@Composable
private fun SavedLocationItemCard(
    location: SavedLocationEntity,
    currentLocation: LocationSnapshot?,
    onDeleteSavedLocation: (Long) -> Unit
) {
    val labelWithDistance = remember(location.label, location.latitude, location.longitude, currentLocation) {
        val distText = currentLocation?.let {
            val km = LocationIntegration.distanceKm(it.latitude, it.longitude, location.latitude, location.longitude)
            String.format(Locale.US, " · %.2f km away", km)
        }.orEmpty()
        "${location.label}$distText"
    }
    val coordsText = remember(location.latitude, location.longitude) {
        String.format(Locale.US, "%.4f, %.4f", location.latitude, location.longitude)
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = SUB_CARD_SHAPE,
        contentPadding = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = labelWithDistance,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = coordsText,
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            IconButton(onClick = { onDeleteSavedLocation(location.id) }) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete place",
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemHandoffsCard(
    onDispatchAction: (ActionRequest) -> Unit
) {
    // Scoped locally so typing destination or app name never recomposes location cards above
    var destinationInput by remember { mutableStateOf("") }
    var appQueryInput by remember { mutableStateOf("") }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Text(
            text = "Navigation & Android System Handoffs",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = destinationInput,
                onValueChange = { destinationInput = it },
                label = { Text("Maps destination") },
                singleLine = true,
                shape = SUB_INPUT_SHAPE,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    if (destinationInput.isNotBlank()) {
                        onDispatchAction(
                            ActionRequest(
                                actionId = ActionId.OPEN_NAVIGATION,
                                parameters = mapOf("destination" to destinationInput.trim()),
                                rationale = "Hand off destination to Maps app."
                            )
                        )
                    }
                },
                enabled = destinationInput.isNotBlank(),
                shape = CircleShape
            ) { Text("Navigate") }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = appQueryInput,
                onValueChange = { appQueryInput = it },
                label = { Text("Launch app by name") },
                singleLine = true,
                shape = SUB_INPUT_SHAPE,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    if (appQueryInput.isNotBlank()) {
                        onDispatchAction(
                            ActionRequest(
                                actionId = ActionId.OPEN_APP,
                                parameters = mapOf("app_query" to appQueryInput.trim()),
                                rationale = "Open installed app '${appQueryInput.trim()}'."
                            )
                        )
                    }
                },
                enabled = appQueryInput.isNotBlank(),
                shape = CircleShape
            ) { Text("Open") }
        }

        Spacer(modifier = Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SYSTEM_SETTINGS_PANELS.forEach { (panel, label) ->
                Surface(
                    onClick = {
                        onDispatchAction(
                            ActionRequest(
                                actionId = ActionId.OPEN_SYSTEM_SETTINGS,
                                parameters = mapOf("panel" to panel),
                                rationale = "Open Android $label settings panel."
                            )
                        )
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
