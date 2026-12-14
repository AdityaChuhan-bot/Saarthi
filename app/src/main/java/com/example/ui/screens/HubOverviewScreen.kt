package com.example.ui.screens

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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SettingsApplications
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.actions.ActionRiskLevel
import com.example.actions.CapabilityDescriptor
import com.example.actions.CapabilityId
import com.example.actions.CapabilityStatus
import com.example.actions.PendingApproval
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
    modifier: Modifier = Modifier
) {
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
                text = "Live Android integration status, permissions, approvals, and local tools.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                        onClick = {
                            when (cap.id) {
                                CapabilityId.CONTACTS -> onOpenSection(HubSection.CONTACTS)
                                CapabilityId.CALENDAR -> onOpenSection(HubSection.CALENDAR)
                                CapabilityId.LOCATION -> onOpenSection(HubSection.LOCATION)
                                CapabilityId.SMS, CapabilityId.CALL_SCREENING, CapabilityId.ASSISTANT_ROLE ->
                                    onOpenSection(HubSection.COMMUNICATION)
                                CapabilityId.AUTOMATION -> onOpenSection(HubSection.AUTOMATION)
                                CapabilityId.MEMORY -> onOpenSection(HubSection.MEMORY_AUDIT)
                                else -> onOpenSettings()
                            }
                        }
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
    val badgeColor = when (descriptor.status) {
        CapabilityStatus.CONNECTED -> MaterialTheme.colorScheme.primary
        CapabilityStatus.AVAILABLE -> MaterialTheme.colorScheme.tertiary
        CapabilityStatus.PERMISSION_REQUIRED, CapabilityStatus.ROLE_REQUIRED -> MaterialTheme.colorScheme.secondary
        CapabilityStatus.ERROR -> MaterialTheme.colorScheme.error
        CapabilityStatus.DISABLED, CapabilityStatus.UNSUPPORTED -> MaterialTheme.colorScheme.outline
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
        ) {
            Text(
                text = descriptor.status.label,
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
