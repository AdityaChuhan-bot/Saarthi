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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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

@Composable
internal fun HubSubScreenScaffold(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    feedbackMessage: String?,
    pendingApproval: PendingApproval?,
    onApproveAction: (String) -> Unit,
    onDenyAction: (String) -> Unit,
    content: @Composable () -> Unit
) {
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 120.dp)
            .widthIn(max = 620.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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
                Text(text = title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (!feedbackMessage.isNullOrBlank()) {
            GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), contentPadding = 12.dp) {
                Text(text = feedbackMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (pendingApproval != null) {
            ActionApprovalGlassCard(
                approval = pendingApproval,
                onApprove = { onApproveAction(pendingApproval.approvalId) },
                onDeny = { onDenyAction(pendingApproval.approvalId) }
            )
        }

        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var permissionDenied by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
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

    HubSubScreenScaffold(
        title = "Contacts",
        subtitle = "Local-only contact search & picker — never uploaded to cloud automatically.",
        onBack = onBack,
        feedbackMessage = feedbackMessage,
        pendingApproval = pendingApproval,
        onApproveAction = onApproveAction,
        onDenyAction = onDenyAction
    ) {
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
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth().testTag("contacts_search_input")
            )
            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (hasContactsPermission) onSearch(query)
                        else permLauncher.launch(Manifest.permission.READ_CONTACTS)
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag("contacts_search_button")
                ) {
                    Text(if (hasContactsPermission) "Search contacts" else "Grant READ_CONTACTS")
                }
                if (!hasContactsPermission && permissionDenied) {
                    Button(
                        onClick = {
                            context.startActivity(PermissionManager(context).createAppDetailsSettingsIntent())
                        },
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
                    onClick = { pickerLauncher.launch(null) },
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

        contacts.forEach { contact ->
            GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), contentPadding = 16.dp) {
                Text(text = contact.displayName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = contact.phoneNumbers.joinToString(" · ").ifEmpty { "No phone number" },
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (contact.emails.isNotEmpty()) {
                    Text(
                        text = contact.emails.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    var titleInput by remember { mutableStateOf("") }
    var locationInput by remember { mutableStateOf("") }
    var durationMinInput by remember { mutableStateOf("60") }
    var permissionDenied by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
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

    val fmt = remember { SimpleDateFormat("EEE, MMM d · h:mm a", Locale.getDefault()) }
    val slotFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    HubSubScreenScaffold(
        title = "Calendar",
        subtitle = "Android Calendar Provider with conflict checks, open slots, and Intent fallback.",
        onBack = onBack,
        feedbackMessage = feedbackMessage,
        pendingApproval = pendingApproval,
        onApproveAction = onApproveAction,
        onDenyAction = onDenyAction
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
            if (!hasCalendarRead && permissionDenied) {
                Text(
                    text = "Calendar permission was denied. Enable it in Settings > Apps > Saarthi > Permissions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasCalendarRead) {
                    Button(
                        onClick = {
                            permLauncher.launch(
                                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                            )
                        },
                        shape = CircleShape,
                        modifier = Modifier.testTag("calendar_grant_button")
                    ) { Text("Grant Calendar access") }
                    if (permissionDenied) {
                        Button(
                            onClick = {
                                context.startActivity(PermissionManager(context).createAppDetailsSettingsIntent())
                            },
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
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("calendar_title_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = locationInput,
                    onValueChange = { locationInput = it },
                    label = { Text("Location (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1.4f)
                )
                OutlinedTextField(
                    value = durationMinInput,
                    onValueChange = { durationMinInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Minutes") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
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
                modifier = Modifier.fillMaxWidth().testTag("calendar_create_event_button")
            ) {
                Text("Create event (starts in 1 hr)")
            }
        }

        if (hasCalendarRead) {
            GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), contentPadding = 16.dp) {
                Text(
                    text = "Schedule analysis · $conflictsCount conflict(s)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (freeSlots.isEmpty()) {
                    Text("No open 30-min slots left today before 9 PM.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    freeSlots.take(4).forEach { slot ->
                        Text(
                            text = "Open: ${slotFmt.format(Date(slot.startMillis))} – ${slotFmt.format(Date(slot.endMillis))}",
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        events.forEach { ev ->
            GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = ev.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(text = fmt.format(Date(ev.startMillis)), style = MonoSmallStyle, color = MaterialTheme.colorScheme.primary)
                        if (ev.location.isNotBlank()) {
                            Text(text = ev.location, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(
                        onClick = {
                            onDispatchAction(
                                ActionRequest(
                                    actionId = ActionId.DELETE_CALENDAR_EVENT,
                                    parameters = mapOf("event_id" to ev.id.toString(), "title" to ev.title),
                                    rationale = "Permanently delete '${ev.title}' from Android Calendar."
                                )
                            )
                        }
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete event", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    var placeLabel by remember { mutableStateOf("") }
    var destinationInput by remember { mutableStateOf("") }
    var appQueryInput by remember { mutableStateOf("") }
    var permissionDenied by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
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

    HubSubScreenScaffold(
        title = "Location & System",
        subtitle = "Foreground location, saved places, Maps handoff, and Android settings panels.",
        onBack = onBack,
        feedbackMessage = feedbackMessage,
        pendingApproval = pendingApproval,
        onApproveAction = onApproveAction,
        onDenyAction = onDenyAction
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
            Text("Foreground location", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (hasLocationPermission) onRefreshLocation()
                        else locPermLauncher.launch(
                            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
                        )
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag("location_fetch_button")
                ) {
                    Text(if (hasLocationPermission) "Get current location" else "Grant location")
                }
                if (!hasLocationPermission && permissionDenied) {
                    Button(
                        onClick = {
                            context.startActivity(PermissionManager(context).createAppDetailsSettingsIntent())
                        },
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = placeLabel,
                        onValueChange = { placeLabel = it },
                        label = { Text("Save place as (e.g. Home)") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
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

        if (savedLocations.isNotEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Text("Saved locations", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(8.dp))
                savedLocations.forEach { loc ->
                    val distText = currentLocation?.let {
                        val km = LocationIntegration.distanceKm(it.latitude, it.longitude, loc.latitude, loc.longitude)
                        String.format(Locale.US, " · %.2f km away", km)
                    }.orEmpty()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${loc.label}$distText", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text(String.format(Locale.US, "%.4f, %.4f", loc.latitude, loc.longitude), style = MonoSmallStyle, color = MaterialTheme.colorScheme.outline)
                        }
                        IconButton(onClick = { onDeleteSavedLocation(loc.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete place", tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }

        // System Intents & Navigation Handoffs
        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
            Text("Navigation & Android System Handoffs", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = destinationInput,
                    onValueChange = { destinationInput = it },
                    label = { Text("Maps destination") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = appQueryInput,
                    onValueChange = { appQueryInput = it },
                    label = { Text("Launch app by name") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("wifi" to "Wi-Fi", "bluetooth" to "Bluetooth", "display" to "Display", "sound" to "Sound", "app_details" to "App info").forEach { (panel, label) ->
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
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}
