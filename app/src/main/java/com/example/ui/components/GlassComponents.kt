package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.SaarthiAccent
import com.example.ui.theme.SaarthiSecondaryContainer
import com.example.ui.theme.SaarthiShadow

enum class SaarthiTab(val route: String) {
    HOME("home_dashboard"),
    ASSISTANT("assistant_chat"),
    HUB("hub_capabilities"),
    SETTINGS("settings")
}

/**
 * Full-screen stationary atmospheric dark backdrop with top radial sapphire glow
 * matching the Stitch glassmorphic screens.
 */
@Composable
fun AtmosphericBackdrop(
    modifier: Modifier = Modifier,
    glowTopOffsetRatio: Float = 0.04f,
    content: @Composable BoxScope.() -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .drawBehind {
                // Top vertical atmospheric wash
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to SaarthiAccent.copy(alpha = 0.16f),
                            0.22f to SaarthiSecondaryContainer.copy(alpha = 0.10f),
                            0.46f to Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height
                    )
                )
                // Soft centered sapphire radial glow behind top glass surfaces
                val glowCenter = Offset(size.width * 0.5f, size.height * glowTopOffsetRatio)
                val glowRadius = size.width * 0.72f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SaarthiAccent.copy(alpha = 0.20f),
                            SaarthiAccent.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = glowCenter,
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = glowCenter
                )
            },
        content = content
    )
}

/**
 * Translucent dark glass panel with specular top sheen and hairline border.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.76f),
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f),
    shadowElevation: Dp = 10.dp,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val baseModifier = modifier
        .shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = SaarthiShadow.copy(alpha = 0.45f),
            spotColor = SaarthiShadow.copy(alpha = 0.45f)
        )
        .clip(shape)
        .background(containerColor)
        .background(
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.045f),
                    Color.Transparent
                )
            )
        )
        .border(BorderStroke(1.dp, borderColor), shape)
        .then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
        )

    Column(
        modifier = baseModifier.padding(contentPadding),
        content = content
    )
}

/**
 * Top-left Saarthi · Nano glass pill indicator.
 */
@Composable
fun SaarthiBrandPill(
    modifier: Modifier = Modifier,
    brandName: String = stringResource(R.string.brand_name)
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.76f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .shadow(4.dp, CircleShape, ambientColor = SaarthiAccent, spotColor = SaarthiAccent)
                    .clip(CircleShape)
                    .background(SaarthiAccent)
            )
            Text(
                text = brandName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.brand_model_badge),
                style = MonoSmallStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Circular glass icon button with 48.dp minimum accessible touch target.
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.76f),
    iconTint: Color = MaterialTheme.colorScheme.onSurface
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick, role = Role.Button),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .shadow(6.dp, CircleShape, ambientColor = SaarthiShadow.copy(alpha = 0.35f))
                .clip(CircleShape)
                .background(containerColor)
                .border(
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Custom Saarthi pill toggle switch matching the Stitch Settings design.
 */
@Composable
fun SaarthiSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescriptionText: String,
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        label = "switch_track"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "switch_thumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "switch_thumb_offset"
    )

    Box(
        modifier = modifier
            .size(width = 52.dp, height = 48.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = contentDescriptionText
            }
            .clickable(role = Role.Switch) { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(CircleShape)
                .background(trackColor)
                .then(
                    if (!checked) {
                        Modifier.border(
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            CircleShape
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}

/**
 * Floating glass bottom pill navigation bar for compact/medium screens.
 */
@Composable
fun FloatingGlassNavBar(
    currentTab: SaarthiTab,
    onSelectTab: (SaarthiTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
            shadowElevation = 16.dp
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavPillItem(
                    label = stringResource(R.string.nav_home),
                    icon = if (currentTab == SaarthiTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                    selected = currentTab == SaarthiTab.HOME,
                    onClick = { onSelectTab(SaarthiTab.HOME) },
                    modifier = Modifier.testTag("nav_tab_home")
                )
                NavPillItem(
                    label = stringResource(R.string.nav_assistant),
                    icon = if (currentTab == SaarthiTab.ASSISTANT) Icons.Filled.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                    selected = currentTab == SaarthiTab.ASSISTANT,
                    onClick = { onSelectTab(SaarthiTab.ASSISTANT) },
                    modifier = Modifier.testTag("nav_tab_assistant")
                )
                NavPillItem(
                    label = stringResource(R.string.nav_hub),
                    icon = if (currentTab == SaarthiTab.HUB) Icons.Filled.GridView else Icons.Outlined.GridView,
                    selected = currentTab == SaarthiTab.HUB,
                    onClick = { onSelectTab(SaarthiTab.HUB) },
                    modifier = Modifier.testTag("nav_tab_hub")
                )
                NavPillItem(
                    label = stringResource(R.string.nav_settings),
                    icon = if (currentTab == SaarthiTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                    selected = currentTab == SaarthiTab.SETTINGS,
                    onClick = { onSelectTab(SaarthiTab.SETTINGS) },
                    modifier = Modifier.testTag("nav_tab_settings")
                )
            }
        }
    }
}

@Composable
private fun NavPillItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "nav_pill_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "nav_pill_fg"
    )

    Row(
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(onClick = onClick, role = Role.Tab)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1
        )
    }
}

/**
 * Adaptive vertical glass navigation rail for expanded screens (tablets / foldables).
 */
@Composable
fun GlassNavRail(
    currentTab: SaarthiTab,
    onSelectTab: (SaarthiTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.padding(vertical = 24.dp, horizontal = 12.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RailItem(
                label = stringResource(R.string.nav_home),
                icon = if (currentTab == SaarthiTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                selected = currentTab == SaarthiTab.HOME,
                onClick = { onSelectTab(SaarthiTab.HOME) },
                modifier = Modifier.testTag("nav_rail_home")
            )
            RailItem(
                label = stringResource(R.string.nav_assistant),
                icon = if (currentTab == SaarthiTab.ASSISTANT) Icons.Filled.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                selected = currentTab == SaarthiTab.ASSISTANT,
                onClick = { onSelectTab(SaarthiTab.ASSISTANT) },
                modifier = Modifier.testTag("nav_rail_assistant")
            )
            RailItem(
                label = stringResource(R.string.nav_hub),
                icon = if (currentTab == SaarthiTab.HUB) Icons.Filled.GridView else Icons.Outlined.GridView,
                selected = currentTab == SaarthiTab.HUB,
                onClick = { onSelectTab(SaarthiTab.HUB) },
                modifier = Modifier.testTag("nav_rail_hub")
            )
            RailItem(
                label = stringResource(R.string.nav_settings),
                icon = if (currentTab == SaarthiTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                selected = currentTab == SaarthiTab.SETTINGS,
                onClick = { onSelectTab(SaarthiTab.SETTINGS) },
                modifier = Modifier.testTag("nav_rail_settings")
            )
        }
    }
}

@Composable
private fun RailItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .width(68.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(onClick = onClick, role = Role.Tab)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = fg, modifier = Modifier.size(20.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
    }
}
