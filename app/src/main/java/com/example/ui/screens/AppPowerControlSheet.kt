package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.AppPowerPolicy
import com.example.domain.model.StandbyBucket
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppPowerControlSheet(
    policy: AppPowerPolicy?,
    isLoading: Boolean,
    isMutating: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSelectBucket: (String, StandbyBucket) -> Unit,
    onToggleRunInBackground: (String, Boolean) -> Unit,
    onToggleWakeLock: (String, Boolean) -> Unit,
    onToggleDozeWhitelist: (String, Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accents = LocalTelemetryAccents.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.testTag("app_power_control_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.BatterySaver,
                    contentDescription = null,
                    tint = accents.emerald,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = policy?.appLabel ?: "Background & Wakelock Controls",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (policy != null) {
                        Text(
                            text = policy.packageName,
                            style = MaterialTheme.typography.labelSmall.merge(TelemetryMonoStyle),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (isMutating) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when {
                isLoading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Querying live AppOps, Standby Bucket & Doze state…")
                    }
                }

                error != null -> {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = accents.coral,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }

                policy != null -> {
                    // 1. App Standby Bucket
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "App Standby Bucket",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Controls job scheduler, alarm deferral, and background network frequency.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                StandbyBucket.ACTIVE,
                                StandbyBucket.WORKING_SET,
                                StandbyBucket.FREQUENT,
                                StandbyBucket.RARE,
                                StandbyBucket.RESTRICTED
                            ).forEach { bucket ->
                                FilterChip(
                                    selected = policy.standbyBucket == bucket,
                                    enabled = !isMutating,
                                    onClick = { onSelectBucket(policy.packageName, bucket) },
                                    label = { Text(bucket.label) },
                                    modifier = Modifier.testTag("standby_bucket_${bucket.cliValue}")
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    // 2. RUN_ANY_IN_BACKGROUND
                    PowerToggleRow(
                        icon = Icons.Rounded.Shield,
                        tint = accents.cyan,
                        title = "Allow Background Execution",
                        subtitle = "AppOp: RUN_ANY_IN_BACKGROUND (${if (policy.runAnyInBackgroundAllowed) "allow" else "ignore"})",
                        checked = policy.runAnyInBackgroundAllowed,
                        enabled = !isMutating,
                        testTag = "toggle_run_in_background",
                        onCheckedChange = { onToggleRunInBackground(policy.packageName, it) }
                    )

                    // 3. WAKE_LOCK
                    PowerToggleRow(
                        icon = Icons.Rounded.Bolt,
                        tint = accents.amber,
                        title = "Allow Partial Wakelocks",
                        subtitle = "AppOp: WAKE_LOCK (${if (policy.wakeLockAllowed) "allow" else "ignore"})",
                        checked = policy.wakeLockAllowed,
                        enabled = !isMutating,
                        testTag = "toggle_wakelock_op",
                        onCheckedChange = { onToggleWakeLock(policy.packageName, it) }
                    )

                    // 4. Doze Whitelist
                    PowerToggleRow(
                        icon = Icons.Rounded.Bedtime,
                        tint = accents.violet,
                        title = "Exempt from Deep Doze",
                        subtitle = if (policy.isDozeWhitelisted) "Whitelisted (unrestricted during Doze)" else "Optimized (deferred during Deep Doze)",
                        checked = policy.isDozeWhitelisted,
                        enabled = !isMutating,
                        testTag = "toggle_doze_whitelist",
                        onCheckedChange = { onToggleDozeWhitelist(policy.packageName, it) }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun PowerToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
