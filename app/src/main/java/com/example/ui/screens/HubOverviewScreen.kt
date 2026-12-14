package com.example.ui.screens

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.actions.ActionRiskLevel
import com.example.actions.CapabilityDescriptor
import com.example.actions.CapabilityId
import com.example.actions.CapabilityPermissionBadge
import com.example.actions.PendingApproval
import com.example.actions.PermissionManager
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassIconButton
import com.example.ui.components.SaarthiBrandPill
import com.example.ui.theme.MonoSmallStyle

enum class HubSection(val title: String) {
    OVERVIEW("Capabilities"),
    CONTACTS("Contacts"),
    CALENDAR("Calendar"),
    LOCATION("Location & System"),
    COMMUNICATION("SMS, Calls & Assistant"),
    AUTOMATION("Automation"),
    MEMORY_AUDIT("Memory & Audit")
}

private data class HubSettingsPrompt(
    val title: String,
    val message: String,
    val actionLabel: String,
    val settingsIntent: Intent
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubOverviewScreen(
    assistantName: String,
    capabilities: List<CapabilityDescriptor>,
    pendingApproval: PendingApproval?,
    feedbackMessage: String?,
    onDismissFeedback: () -> Unit,
    onRefreshCapabilities: () -> Unit,
    onOpenSection: (HubSection) -> Unit,
    onApproveAction: (String) -> Unit,
    onDenyAction: (String) -> Unit,
    onOpenSettings: () -> Unit,
    permissionManager: PermissionManager? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resolvedPermissionManager = remember(context, permissionManager) {
        permissionManager ?: PermissionManager(context.applicationContext)
    }

    var pendingRequestedCapability by remember { mutableStateOf<CapabilityId?>(null) }
    var pendingSystemFlowCapability by remember { mutableStateOf<CapabilityId?>(null) }
    var settingsPrompt by remember { mutableStateOf<HubSettingsPrompt?>(null) }

    // Always re-query real Android permission/listener/role state when returning to foreground
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshCapabilities()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val systemSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRefreshCapabilities()
        when (pendingSystemFlowCapability) {
            CapabilityId.NOTIFICATIONS -> {
                if (resolvedPermissionManager.isNotificationListenerEnabled()) {
                    settingsPrompt = null
                } else {
                    settingsPrompt = HubSettingsPrompt(
                        title = "Notification Access not granted",
                        message = "Enable Saarthi under Settings > Notifications > Special app access > Notification access > Saarthi.",
                        actionLabel = "Open Notification access",
                        settingsIntent = resolvedPermissionManager.createNotificationAccessSettingsIntent()
                    )
                }
            }
            CapabilityId.CALL_SCREENING -> {
                if (resolvedPermissionManager.isCallScreeningRoleHeld()) {
                    settingsPrompt = null
                } else {
                    settingsPrompt = HubSettingsPrompt(
                        title = "Call Screening app not set",
                        message = "Select Saarthi under Settings > Apps > Default apps > Caller ID & spam app. Default for unmatched calls is ALLOW.",
                        actionLabel = "Open Default apps settings",
                        settingsIntent = resolvedPermissionManager.createDefaultAppsSettingsIntent()
                    )
                }
            }
            CapabilityId.LOCATION -> {
                if (resolvedPermissionManager.hasAnyLocationPermission() &&
                    resolvedPermissionManager.isLocationServiceEnabled()
                ) {
                    settingsPrompt = null
                }
            }
            else -> Unit
        }
        pendingSystemFlowCapability = null
    }

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        onRefreshCapabilities()
        val requestedCap = pendingRequestedCapability
        pendingRequestedCapability = null

        when (requestedCap) {
            CapabilityId.CONTACTS -> {
                if (resolvedPermissionManager.hasContactsPermission()) {
                    settingsPrompt = null
                } else {
                    settingsPrompt = HubSettingsPrompt(
                        title = "Contacts permission denied",
                        message = "Contacts access was not granted. You can enable it anytime in Settings > Apps > Saarthi > Permissions.",
                        actionLabel = "Open App Permissions Settings",
                        settingsIntent = resolvedPermissionManager.createAppDetailsSettingsIntent()
                    )
                }
            }
            CapabilityId.CALENDAR -> {
                if (resolvedPermissionManager.hasCalendarWritePermission()) {
                    settingsPrompt = null
                } else {
                    val partial = resolvedPermissionManager.hasCalendarReadPermission()
                    settingsPrompt = HubSettingsPrompt(
                        title = if (partial) "Calendar write permission denied" else "Calendar permission denied",
                        message = "Enable Calendar permission in Settings > Apps > Saarthi > Permissions for full schedule reading and event creation.",
                        actionLabel = "Open App Permissions Settings",
                        settingsIntent = resolvedPermissionManager.createAppDetailsSettingsIntent()
                    )
                }
            }
            CapabilityId.LOCATION -> {
                if (resolvedPermissionManager.hasAnyLocationPermission()) {
                    if (!resolvedPermissionManager.isLocationServiceEnabled()) {
                        settingsPrompt = HubSettingsPrompt(
                            title = "Location permission granted, GPS is off",
                            message = "Turn on device Location Services to capture a foreground fix.",
                            actionLabel = "Open Location settings",
                            settingsIntent = resolvedPermissionManager.createLocationSettingsIntent()
                        )
                    } else {
                        settingsPrompt = null
                    }
                } else {
                    settingsPrompt = HubSettingsPrompt(
                        title = "Location permission denied",
                        message = "Foreground location was not granted. You can enable it in Settings > Apps > Saarthi > Permissions.",
                        actionLabel = "Open App Permissions Settings",
                        settingsIntent = resolvedPermissionManager.createAppDetailsSettingsIntent()
                    )
                }
            }
            else -> {
                val anyDenied = results.values.any { !it }
                if (!anyDenied) settingsPrompt = null
            }
        }
    }

    fun handleCapabilityCardClick(cap: CapabilityDescriptor) {
        when (cap.id) {
            CapabilityId.CONTACTS -> {
                if (!resolvedPermissionManager.hasContactsPermission()) {
                    pendingRequestedCapability = CapabilityId.CONTACTS
                    runtimePermissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                } else {
                    settingsPrompt = null
                    onOpenSection(HubSection.CONTACTS)
                }
            }
            CapabilityId.CALENDAR -> {
                if (!resolvedPermissionManager.hasCalendarWritePermission()) {
                    pendingRequestedCapability = CapabilityId.CALENDAR
                    runtimePermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_CALENDAR,
                            Manifest.permission.WRITE_CALENDAR
                        )
                    )
                } else {
                    settingsPrompt = null
                    onOpenSection(HubSection.CALENDAR)
                }
            }
            CapabilityId.LOCATION -> {
                if (!resolvedPermissionManager.hasAnyLocationPermission()) {
                    pendingRequestedCapability = CapabilityId.LOCATION
                    runtimePermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                } else if (!resolvedPermissionManager.isLocationServiceEnabled()) {
                    pendingSystemFlowCapability = CapabilityId.LOCATION
                    systemSettingsLauncher.launch(resolvedPermissionManager.createLocationSettingsIntent())
                } else {
                    settingsPrompt = null
                    onOpenSection(HubSection.LOCATION)
                }
            }
            CapabilityId.NOTIFICATIONS -> {
                if (!resolvedPermissionManager.isNotificationListenerEnabled()) {
                    pendingSystemFlowCapability = CapabilityId.NOTIFICATIONS
                    systemSettingsLauncher.launch(resolvedPermissionManager.createNotificationAccessSettingsIntent())
                } else {
                    settingsPrompt = null
                    onOpenSettings()
                }
            }
            CapabilityId.SMS -> {
                // Zero SMS permission required: opens manual SMS draft screen directly
                settingsPrompt = null
                onOpenSection(HubSection.COMMUNICATION)
            }
            CapabilityId.CALL_SCREENING -> {
                if (!resolvedPermissionManager.isCallScreeningRoleHeld()) {
                    pendingSystemFlowCapability = CapabilityId.CALL_SCREENING
                    val roleIntent = resolvedPermissionManager.createCallScreeningRoleIntent()
                        ?: resolvedPermissionManager.createDefaultAppsSettingsIntent()
                    systemSettingsLauncher.launch(roleIntent)
                } else {
                    settingsPrompt = null
                    onOpenSection(HubSection.COMMUNICATION)
                }
            }
            CapabilityId.ASSISTANT_ROLE -> onOpenSection(HubSection.COMMUNICATION)
            CapabilityId.AUTOMATION -> onOpenSection(HubSection.AUTOMATION)
            CapabilityId.MEMORY -> onOpenSection(HubSection.MEMORY_AUDIT)
            else -> onOpenSettings()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 120.dp)
            .widthIn(max = 620.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SaarthiBrandPill(brandName = assistantName)
            GlassIconButton(
                icon = Icons.Outlined.Refresh,
                contentDescription = "Refresh integration statuses",
                onClick = onRefreshCapabilities,
                modifier = Modifier.testTag("hub_refresh_button")
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Assistant Capabilities",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Live Android permission & role status. Tap any capability to grant access or open its tools.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (settingsPrompt != null) {
            val prompt = settingsPrompt!!
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hub_permission_denied_banner"),
                shape = RoundedCornerShape(20.dp),
                borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f),
                contentPadding = 16.dp
            ) {
                Text(
                    text = prompt.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = prompt.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { systemSettingsLauncher.launch(prompt.settingsIntent) },
                        shape = CircleShape,
                        modifier = Modifier.testTag("hub_open_system_settings_button")
                    ) {
                        Text(prompt.actionLabel)
                    }
                    Button(
                        onClick = { settingsPrompt = null },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Text("Dismiss")
                    }
                }
            }
        }

        if (!feedbackMessage.isNullOrBlank()) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                contentPadding = 14.dp,
                onClick = onDismissFeedback
            ) {
                Text(
                    text = feedbackMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (pendingApproval != null) {
            ActionApprovalGlassCard(
                approval = pendingApproval,
                onApprove = { onApproveAction(pendingApproval.approvalId) },
                onDeny = { onDenyAction(pendingApproval.approvalId) }
            )
        }

        // Quick Module Navigation Tiles
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HubQuickChip("Contacts", Icons.Outlined.Contacts, "hub_nav_contacts") {
                onOpenSection(HubSection.CONTACTS)
            }
            HubQuickChip("Calendar", Icons.Outlined.CalendarMonth, "hub_nav_calendar") {
                onOpenSection(HubSection.CALENDAR)
            }
            HubQuickChip("Location & System", Icons.Outlined.LocationOn, "hub_nav_location") {
                onOpenSection(HubSection.LOCATION)
            }
            HubQuickChip("SMS, Calls & Role", Icons.Outlined.PhoneInTalk, "hub_nav_comms") {
                onOpenSection(HubSection.COMMUNICATION)
            }
            HubQuickChip("Automation", Icons.Outlined.Schedule, "hub_nav_automation") {
                onOpenSection(HubSection.AUTOMATION)
            }
            HubQuickChip("Memory & Audit", Icons.Outlined.History, "hub_nav_memory") {
                onOpenSection(HubSection.MEMORY_AUDIT)
            }
        }

        // Live Honest Capability Status List
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("hub_capabilities_card"),
            shape = RoundedCornerShape(24.dp),
            contentPadding = 20.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Live Integration & Permission Status",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                capabilities.forEach { cap ->
                    CapabilityStatusRow(
                        descriptor = cap,
                        onClick = { handleCapabilityCardClick(cap) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HubQuickChip(
    label: String,
    icon: ImageVector,
    testTagName: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick, role = Role.Button)
            .testTag(testTagName),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun CapabilityStatusRow(
    descriptor: CapabilityDescriptor,
    onClick: () -> Unit
) {
    val badgeColor = when (descriptor.permissionBadge) {
        CapabilityPermissionBadge.GRANTED -> MaterialTheme.colorScheme.primary
        CapabilityPermissionBadge.NOT_GRANTED -> MaterialTheme.colorScheme.error
        CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS -> MaterialTheme.colorScheme.secondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag("capability_card_${descriptor.id.name.lowercase()}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = descriptor.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = descriptor.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
            modifier = Modifier.testTag("capability_badge_${descriptor.id.name.lowercase()}")
        ) {
            Text(
                text = descriptor.permissionBadge.label,
                style = MonoSmallStyle,
                color = badgeColor,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Reusable explicit approval card displayed inline in Chat and Hub whenever a MEDIUM or HIGH risk
 * assistant action requires confirmation before Android execution.
 */
@Composable
fun ActionApprovalGlassCard(
    approval: PendingApproval,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier
) {
    val riskColor = when (approval.definition.riskLevel) {
        ActionRiskLevel.HIGH -> MaterialTheme.colorScheme.error
        ActionRiskLevel.MEDIUM -> MaterialTheme.colorScheme.primary
        ActionRiskLevel.LOW -> MaterialTheme.colorScheme.tertiary
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("action_approval_card"),
        shape = RoundedCornerShape(22.dp),
        borderColor = riskColor.copy(alpha = 0.55f),
        contentPadding = 18.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Approval required",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = CircleShape,
                color = riskColor.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, riskColor.copy(alpha = 0.5f))
            ) {
                Text(
                    text = "${approval.definition.riskLevel.name} RISK",
                    style = MonoSmallStyle,
                    color = riskColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = approval.definition.title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = approval.request.rationale.ifBlank { approval.definition.description },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (approval.normalizedParameters.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            approval.normalizedParameters.forEach { (k, v) ->
                Text(
                    text = "$k: $v",
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onApprove,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("action_approve_button")
            ) {
                Text("Approve & run")
            }
            Button(
                onClick = onDeny,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("action_deny_button")
            ) {
                Text("Decline")
            }
        }
    }
}
