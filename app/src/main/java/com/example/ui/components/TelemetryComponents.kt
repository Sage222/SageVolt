package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ShizukuState
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle

@Composable
fun TelemetryCard(
    modifier: Modifier = Modifier,
    accentBorder: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val accents = LocalTelemetryAccents.current
    val borderColor = accentBorder ?: accents.cardBorder.copy(alpha = 0.65f)
    val shape = MaterialTheme.shapes.medium

    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier
            ),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    trailing: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun MetricPillTile(
    label: String,
    value: String,
    accentColor: Color,
    sublabel: String? = null,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, accents.cardBorder.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.merge(TelemetryMonoStyle),
                color = accentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (sublabel != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = sublabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ShizukuStatusBanner(
    state: ShizukuState,
    onGrantClick: () -> Unit,
    onOpenShizukuClick: () -> Unit,
    onInstallShizukuClick: () -> Unit,
    onRetryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    val accent by animateColorAsState(
        targetValue = when (state) {
            is ShizukuState.Connected -> accents.emerald
            is ShizukuState.PermissionRequired -> accents.amber
            is ShizukuState.Binding -> accents.cyan
            is ShizukuState.NotRunning, ShizukuState.NotInstalled -> accents.coral
            is ShizukuState.Error -> accents.coral
        },
        label = "shizukuAccent"
    )

    val icon = when (state) {
        is ShizukuState.Connected -> Icons.Rounded.CheckCircle
        is ShizukuState.PermissionRequired -> Icons.Rounded.LockOpen
        is ShizukuState.Binding -> Icons.Rounded.Sync
        is ShizukuState.NotRunning, ShizukuState.NotInstalled -> Icons.Rounded.Security
        is ShizukuState.Error -> Icons.Rounded.ErrorOutline
    }

    val title = when (state) {
        is ShizukuState.Connected -> stringResource(R.string.shizuku_status_connected)
        is ShizukuState.PermissionRequired -> stringResource(R.string.shizuku_status_unauthorized)
        is ShizukuState.Binding -> stringResource(R.string.shizuku_status_binding)
        is ShizukuState.NotRunning -> stringResource(R.string.shizuku_status_not_running)
        is ShizukuState.NotInstalled -> stringResource(R.string.shizuku_status_not_installed)
        is ShizukuState.Error -> "Shizuku Error"
    }

    val subtitle = when (state) {
        is ShizukuState.Connected -> "${state.modeLabel} · API v${state.shizukuVersion}"
        is ShizukuState.PermissionRequired -> "Authorize SageDevTools to inspect dumpsys batterystats, meminfo & app storage"
        is ShizukuState.Binding -> "Establishing privileged Binder telemetry pipe…"
        is ShizukuState.NotRunning -> "Start Shizuku via Wireless Debugging or ADB to unlock deep per-app telemetry"
        is ShizukuState.NotInstalled -> "Install Shizuku to unlock full per-app wakelocks, SoT, and RAM profiling"
        is ShizukuState.Error -> state.message
    }

    TelemetryCard(
        modifier = modifier.testTag("shizuku_status_banner"),
        accentBorder = accent.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (state !is ShizukuState.Connected && state !is ShizukuState.Binding) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (state) {
                    is ShizukuState.PermissionRequired -> {
                        Button(
                            onClick = onGrantClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("grant_shizuku_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = accents.amber, contentColor = Color.Black)
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_grant_shizuku))
                        }
                    }
                    is ShizukuState.NotRunning -> {
                        Button(
                            onClick = onOpenShizukuClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_shizuku_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_open_shizuku))
                        }
                        OutlinedButton(
                            onClick = onRetryClick,
                            modifier = Modifier.testTag("retry_shizuku_button")
                        ) {
                            Text("Check")
                        }
                    }
                    is ShizukuState.NotInstalled -> {
                        Button(
                            onClick = onInstallShizukuClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("install_shizuku_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_get_shizuku))
                        }
                        OutlinedButton(
                            onClick = onRetryClick,
                            modifier = Modifier.testTag("retry_shizuku_button")
                        ) {
                            Text("Recheck")
                        }
                    }
                    is ShizukuState.Error -> {
                        Button(
                            onClick = onRetryClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("retry_shizuku_button")
                        ) {
                            Text("Reconnect Shizuku")
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

/**
 * Illustrated Shizuku activation card displayed on privileged Battery/RAM tabs
 * when Shizuku is not yet connected (no fake/mock data ever shown).
 */
@Composable
fun ShizukuLockedHeroCard(
    title: String,
    description: String,
    unlockedCapabilities: List<String>,
    shizukuState: ShizukuState,
    onGrantClick: () -> Unit,
    onOpenShizukuClick: () -> Unit,
    onInstallShizukuClick: () -> Unit,
    onRetryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current

    TelemetryCard(
        modifier = modifier.testTag("shizuku_locked_hero"),
        accentBorder = accents.cyan.copy(alpha = 0.45f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .clip(RoundedCornerShape(14.dp))
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_shizuku_bridge_1797809197404),
                contentDescription = stringResource(R.string.desc_shizuku_hero),
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC0B0F14))
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = accents.cyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            unlockedCapabilities.forEach { cap ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accents.cyan)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = cap,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (shizukuState) {
                is ShizukuState.PermissionRequired -> {
                    Button(
                        onClick = onGrantClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.action_grant_shizuku))
                    }
                }
                is ShizukuState.NotInstalled -> {
                    Button(
                        onClick = onInstallShizukuClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.action_get_shizuku))
                    }
                }
                else -> {
                    Button(
                        onClick = onOpenShizukuClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.action_open_shizuku))
                    }
                }
            }
            OutlinedButton(onClick = onRetryClick) {
                Text("Recheck")
            }
        }
    }
}

@Composable
fun TelemetrySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_clear_search),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("telemetry_search_input")
    )
}

@Composable
fun MonogramBadge(
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val initial = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accentColor.copy(alpha = 0.16f))
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.titleMedium,
            color = accentColor,
            fontWeight = FontWeight.Bold
        )
    }
}
