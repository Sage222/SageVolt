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
fun PrivilegeStatusBanner(
    state: com.example.domain.model.PrivilegeState,
    selectedMode: com.example.data.local.PrivilegeBackendMode,
    onSelectMode: (com.example.data.local.PrivilegeBackendMode) -> Unit,
    onGrantRootClick: () -> Unit,
    onGrantShizukuClick: () -> Unit,
    onOpenShizukuClick: () -> Unit,
    onInstallShizukuClick: () -> Unit,
    onRetryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    val accent by animateColorAsState(
        targetValue = when (state) {
            is com.example.domain.model.PrivilegeState.Connected -> {
                if (state.engine == com.example.domain.model.ActivePrivilegeEngine.DIRECT_ROOT) accents.violet else accents.emerald
            }
            is com.example.domain.model.PrivilegeState.Connecting -> accents.cyan
            is com.example.domain.model.PrivilegeState.Disconnected -> {
                if (state.shizukuState is ShizukuState.PermissionRequired) accents.amber else accents.coral
            }
        },
        label = "privilegeAccent"
    )

    val icon = when (state) {
        is com.example.domain.model.PrivilegeState.Connected -> Icons.Rounded.CheckCircle
        is com.example.domain.model.PrivilegeState.Connecting -> Icons.Rounded.Sync
        is com.example.domain.model.PrivilegeState.Disconnected -> {
            if (state.shizukuState is ShizukuState.PermissionRequired) Icons.Rounded.LockOpen
            else Icons.Rounded.Security
        }
    }

    val title = when (state) {
        is com.example.domain.model.PrivilegeState.Connected -> {
            if (state.engine == com.example.domain.model.ActivePrivilegeEngine.DIRECT_ROOT) {
                "Direct Root Connected"
            } else {
                stringResource(R.string.shizuku_status_connected)
            }
        }
        is com.example.domain.model.PrivilegeState.Connecting -> "Connecting Privilege Engine"
        is com.example.domain.model.PrivilegeState.Disconnected -> when {
            state.mode == com.example.data.local.PrivilegeBackendMode.ROOT && state.rootDenied -> "Root (su) Permission Denied"
            state.mode == com.example.data.local.PrivilegeBackendMode.ROOT && !state.rootAvailable -> "Root (su) Not Detected"
            state.mode == com.example.data.local.PrivilegeBackendMode.ROOT -> "Root (su) Ready to Authorize"
            state.shizukuState is ShizukuState.PermissionRequired -> stringResource(R.string.shizuku_status_unauthorized)
            state.shizukuState is ShizukuState.NotRunning -> "Privilege Engine Offline"
            state.shizukuState is ShizukuState.NotInstalled -> "Connect Root or Shizuku"
            state.shizukuState is ShizukuState.Error -> "Shizuku Error"
            else -> "Connect Root or Shizuku"
        }
    }

    val subtitle = when (state) {
        is com.example.domain.model.PrivilegeState.Connected -> "${state.engineLabel} · ${state.detailLabel}"
        is com.example.domain.model.PrivilegeState.Connecting -> state.message
        is com.example.domain.model.PrivilegeState.Disconnected -> when {
            state.mode == com.example.data.local.PrivilegeBackendMode.ROOT && !state.rootAvailable ->
                "No `su` binary detected (Magisk / KernelSU / APatch). Switch to Auto or Shizuku."
            state.mode == com.example.data.local.PrivilegeBackendMode.ROOT ->
                "Tap Grant Root to elevate via `su` for full UID 0 telemetry, dmesg, and kernel tools."
            state.shizukuState is ShizukuState.PermissionRequired ->
                "Authorize Shizuku or grant Direct Root for full battery, RAM, app, CPU & logcat access."
            state.shizukuState is ShizukuState.Error -> state.shizukuState.message
            state.rootAvailable ->
                "`su` binary detected on device — grant Direct Root or start Shizuku to unlock deep telemetry."
            else ->
                "Start Shizuku via Wireless Debugging/ADB or use a rooted device (Magisk/KernelSU/APatch)."
        }
    }

    TelemetryCard(
        modifier = modifier.testTag("privilege_status_banner"),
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

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            com.example.data.local.PrivilegeBackendMode.entries.forEach { mode ->
                val active = selectedMode == mode
                androidx.compose.material3.FilterChip(
                    selected = active,
                    onClick = { onSelectMode(mode) },
                    label = {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("privilege_mode_${mode.name.lowercase()}")
                )
            }
        }

        if (state is com.example.domain.model.PrivilegeState.Disconnected) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val showRootBtn = state.rootAvailable && selectedMode != com.example.data.local.PrivilegeBackendMode.SHIZUKU
                if (showRootBtn) {
                    Button(
                        onClick = onGrantRootClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("grant_root_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accents.violet,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Grant Root")
                    }
                }

                if (selectedMode != com.example.data.local.PrivilegeBackendMode.ROOT) {
                    when (state.shizukuState) {
                        is ShizukuState.PermissionRequired -> {
                            Button(
                                onClick = onGrantShizukuClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("grant_shizuku_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accents.amber,
                                    contentColor = Color.Black
                                )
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
                        }
                        is ShizukuState.NotInstalled -> {
                            if (!showRootBtn) {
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
                            }
                        }
                        else -> Unit
                    }
                }

                OutlinedButton(
                    onClick = onRetryClick,
                    modifier = Modifier.testTag("retry_privilege_button")
                ) {
                    Text("Check")
                }
            }
        }
    }
}

/**
 * Illustrated activation card displayed on privileged Battery/RAM/Apps/Logcat tabs
 * when neither Root nor Shizuku is connected (no fake/mock data ever shown).
 */
@Composable
fun PrivilegeLockedHeroCard(
    title: String,
    description: String,
    unlockedCapabilities: List<String>,
    privilegeState: com.example.domain.model.PrivilegeState,
    onGrantRootClick: () -> Unit,
    onGrantShizukuClick: () -> Unit,
    onOpenShizukuClick: () -> Unit,
    onInstallShizukuClick: () -> Unit,
    onRetryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    val disconnected = privilegeState as? com.example.domain.model.PrivilegeState.Disconnected
    val shizukuState = disconnected?.shizukuState ?: ShizukuState.NotRunning
    val rootAvailable = disconnected?.rootAvailable ?: false

    TelemetryCard(
        modifier = modifier.testTag("privilege_locked_hero"),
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
            if (rootAvailable) {
                Button(
                    onClick = onGrantRootClick,
                    modifier = Modifier.weight(1f).testTag("hero_grant_root_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accents.violet,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Grant Root")
                }
            }
            when (shizukuState) {
                is ShizukuState.PermissionRequired -> {
                    Button(
                        onClick = onGrantShizukuClick,
                        modifier = Modifier.weight(1f).testTag("hero_grant_shizuku_button")
                    ) {
                        Text(stringResource(R.string.action_grant_shizuku))
                    }
                }
                is ShizukuState.NotInstalled -> {
                    Button(
                        onClick = onInstallShizukuClick,
                        modifier = Modifier.weight(1f).testTag("hero_install_shizuku_button")
                    ) {
                        Text(stringResource(R.string.action_get_shizuku))
                    }
                }
                else -> {
                    Button(
                        onClick = onOpenShizukuClick,
                        modifier = Modifier.weight(1f).testTag("hero_open_shizuku_button")
                    ) {
                        Text(stringResource(R.string.action_open_shizuku))
                    }
                }
            }
            OutlinedButton(onClick = onRetryClick) {
                Text("Check")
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
