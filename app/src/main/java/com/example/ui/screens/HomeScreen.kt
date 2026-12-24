package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.VpnProfileEntity
import com.example.data.model.NetworkSnapshot
import com.example.data.model.TrafficStats
import com.example.data.model.TunnelState
import com.example.ui.components.FlowCard
import com.example.ui.components.MetricTile
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.components.ProtocolBadge
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueDeep
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorContainer
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.utils.FormatUtils

@Composable
fun HomeScreen(
    tunnelState: TunnelState,
    trafficStats: TrafficStats,
    activeProfile: VpnProfileEntity?,
    networkSnapshot: NetworkSnapshot,
    isTestingLiveQuery: Boolean,
    onConnectClick: (VpnProfileEntity) -> Unit,
    onDisconnectClick: () -> Unit,
    onTestQueryClick: () -> Unit,
    onOpenConfigs: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenScanner: () -> Unit,
    onImportClick: () -> Unit
) {
    val scrollState = rememberScrollState()
    val statusColor = when (tunnelState) {
        is TunnelState.Connected -> StatusConnected
        is TunnelState.Connecting -> ElectricBlue
        is TunnelState.Error -> StatusError
        is TunnelState.Stopping -> StatusWarning
        is TunnelState.Disconnected -> if (networkSnapshot.isOnline) ElectricBlue else StatusWarning
    }

    val statusText = when (tunnelState) {
        is TunnelState.Connected -> stringResource(R.string.status_connected)
        is TunnelState.Connecting -> stringResource(R.string.status_connecting)
        is TunnelState.Error -> stringResource(R.string.status_error)
        is TunnelState.Stopping -> stringResource(R.string.status_stopping)
        is TunnelState.Disconnected -> if (networkSnapshot.isOnline) {
            stringResource(R.string.status_disconnected)
        } else {
            stringResource(R.string.status_offline)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!networkSnapshot.isOnline) {
                OfflineStatusBanner(modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            }

            // Status Capsule
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = statusColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = statusText,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        color = statusColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Session timer or honest stage subtitle
            val subtitle = when (tunnelState) {
                is TunnelState.Connected -> if (tunnelState.isDnsTunnel) {
                    "DoH ENCRYPTED • ${trafficStats.queriesRelayed} QUERIES • ${FormatUtils.formatDuration(trafficStats.sessionDurationSec)}"
                } else {
                    "SESSION ${FormatUtils.formatDuration(trafficStats.sessionDurationSec)} • ${tunnelState.tunnelAddress}"
                }
                is TunnelState.Connecting -> tunnelState.stage
                is TunnelState.Error -> "${tunnelState.code}: ${tunnelState.message}"
                is TunnelState.Stopping -> "Closing TUN descriptor & upstream socket…"
                is TunnelState.Disconnected -> if (networkSnapshot.isOnline) {
                    "${networkSnapshot.transportType} • ${networkSnapshot.localIp}"
                } else {
                    "Offline diagnostic & profile tools ready"
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = if (tunnelState is TunnelState.Error) StatusError else TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Primary Honest Connect Button (no fake animation when disconnected)
            ConnectOrbButton(
                tunnelState = tunnelState,
                enabled = activeProfile != null || tunnelState is TunnelState.Connected || tunnelState is TunnelState.Connecting,
                onClick = {
                    when (tunnelState) {
                        is TunnelState.Connected, is TunnelState.Connecting -> onDisconnectClick()
                        else -> if (activeProfile != null) onConnectClick(activeProfile) else onOpenConfigs()
                    }
                }
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Active error card for complete transparency
            if (tunnelState is TunnelState.Error) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = StatusErrorContainer,
                    border = BorderStroke(1.dp, StatusError.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = "Error",
                            tint = StatusError,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tunnelState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Active Server / Profile Selector Card
            FlowCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenServers)
                    .testTag("active_server_card"),
                borderColor = if (tunnelState is TunnelState.Connected) StatusConnected.copy(alpha = 0.5f) else HairlineBorder
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Dns,
                                contentDescription = stringResource(R.string.label_active_server),
                                tint = if (tunnelState is TunnelState.Connected) StatusConnected else ElectricBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.label_active_server).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            if (activeProfile != null) {
                                Text(
                                    text = activeProfile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${activeProfile.host}:${activeProfile.port}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.label_no_profile),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = stringResource(R.string.label_select_or_import),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    if (activeProfile != null) {
                        ProtocolBadge(protocol = activeProfile.protocol)
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.SwapHoriz,
                            contentDescription = "Select",
                            tint = ElectricBlue
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 2x2 Real Traffic Telemetry Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = stringResource(R.string.metric_download),
                    value = FormatUtils.formatSpeed(trafficStats.downloadBytesPerSec),
                    icon = Icons.Outlined.ArrowDownward,
                    accent = StatusConnected,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = stringResource(R.string.metric_upload),
                    value = FormatUtils.formatSpeed(trafficStats.uploadBytesPerSec),
                    icon = Icons.Outlined.ArrowUpward,
                    accent = ElectricBlue,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val pingValue = trafficStats.pingMs ?: activeProfile?.lastPingMs
                MetricTile(
                    label = stringResource(R.string.metric_ping),
                    value = pingValue?.let { "$it ms" } ?: "— ms",
                    icon = Icons.Outlined.Speed,
                    accent = Color(0xFFFFB020),
                    modifier = Modifier.weight(1f)
                )
                val totalData = trafficStats.totalDownloadBytes + trafficStats.totalUploadBytes
                MetricTile(
                    label = stringResource(R.string.metric_data_used),
                    value = FormatUtils.formatBytes(totalData),
                    icon = Icons.Outlined.DataUsage,
                    accent = Color(0xFF7B8BFF),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Quick Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onTestQueryClick,
                    enabled = !isTestingLiveQuery && activeProfile != null,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_test_query_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = SurfaceElevated,
                        contentColor = StatusConnected
                    )
                ) {
                    if (isTestingLiveQuery) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = StatusConnected
                        )
                    } else {
                        Icon(Icons.Outlined.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_test_query), style = MaterialTheme.typography.labelLarge)
                }
                FilledTonalButton(
                    onClick = onOpenScanner,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_scanner_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = SurfaceElevated,
                        contentColor = ElectricBlue
                    )
                ) {
                    Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.nav_scanner), style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            FilledTonalButton(
                onClick = onImportClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("home_import_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = SurfaceDark,
                    contentColor = TextSecondary
                ),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("${stringResource(R.string.action_import)} (.json / .conf / .ehi / .hat / .hc)", style = MaterialTheme.typography.labelLarge)
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Authorized use & transparency badge
            FlowCard(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = ObsidianBg,
                borderColor = HairlineBorder.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.authorized_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ConnectOrbButton(
    tunnelState: TunnelState,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val ringColor = when (tunnelState) {
        is TunnelState.Connected -> StatusConnected
        is TunnelState.Connecting -> ElectricBlue
        is TunnelState.Error -> StatusError
        is TunnelState.Stopping -> StatusWarning
        is TunnelState.Disconnected -> ElectricBlue
    }
    val actionText = when (tunnelState) {
        is TunnelState.Connected -> stringResource(R.string.action_disconnect)
        is TunnelState.Connecting -> stringResource(R.string.action_cancel)
        is TunnelState.Stopping -> stringResource(R.string.status_stopping)
        else -> stringResource(R.string.action_connect)
    }

    Box(
        modifier = Modifier.size(196.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer structural ring
        Box(
            modifier = Modifier
                .size(192.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(ringColor.copy(alpha = 0.14f), Color.Transparent)
                    )
                )
        )
        Surface(
            onClick = onClick,
            enabled = enabled && tunnelState !is TunnelState.Stopping,
            shape = CircleShape,
            color = SurfaceDark,
            border = BorderStroke(
                width = if (tunnelState is TunnelState.Connected) 3.dp else 2.dp,
                brush = Brush.linearGradient(
                    listOf(ringColor, if (tunnelState is TunnelState.Connected) StatusConnected else ElectricBlueDeep)
                )
            ),
            modifier = Modifier
                .size(164.dp)
                .testTag("connect_vpn_button")
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (tunnelState is TunnelState.Connecting || tunnelState is TunnelState.Stopping) {
                    CircularProgressIndicator(
                        color = ringColor,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(40.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.PowerSettingsNew,
                        contentDescription = actionText,
                        tint = ringColor,
                        modifier = Modifier.size(44.dp)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = actionText,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    letterSpacing = 1.2.sp,
                    color = TextPrimary
                )
            }
        }
    }
}
