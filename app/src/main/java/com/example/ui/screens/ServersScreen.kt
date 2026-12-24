package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.VpnProfileEntity
import com.example.data.model.TunnelProtocol
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FlowCard
import com.example.ui.components.ProtocolBadge
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.OnElectricBlue
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ServersScreen(
    profiles: List<VpnProfileEntity>,
    activeProfileId: Long?,
    testingIds: Set<Long>,
    onSelectServer: (VpnProfileEntity) -> Unit,
    onTestServer: (VpnProfileEntity) -> Unit,
    onTestAll: () -> Unit,
    onAddServer: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf<String?>("ALL") }

    val filtered = remember(profiles, selectedFilter) {
        if (selectedFilter == null || selectedFilter == "ALL") profiles
        else profiles.filter { it.protocol == selectedFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Authorized Servers",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Real TCP & handshake latency tests for configured nodes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                IconButton(
                    onClick = onAddServer,
                    modifier = Modifier.testTag("servers_add_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add server", tint = ElectricBlue)
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedFilter == "ALL",
                        onClick = { selectedFilter = "ALL" },
                        label = { Text("ALL (${profiles.size})") },
                        modifier = Modifier.height(48.dp)
                    )
                }
                items(TunnelProtocol.entries) { protocol ->
                    FilterChip(
                        selected = selectedFilter == protocol.name,
                        onClick = { selectedFilter = protocol.name },
                        label = { Text(protocol.shortCode) },
                        modifier = Modifier.height(48.dp)
                    )
                }
            }
        }

        if (profiles.isNotEmpty()) {
            item {
                Button(
                    onClick = onTestAll,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("servers_test_all_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = OnElectricBlue
                    )
                ) {
                    Icon(Icons.Outlined.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Test All Server Connectivity")
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                FlowCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyStateView(
                        icon = Icons.Outlined.Dns,
                        title = "No Servers Configured",
                        subtitle = "Flow VPN X never lists fake servers. Add your own authorized server or import a configuration file."
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { profile ->
                val isSelected = profile.id == activeProfileId
                val isTesting = profile.id in testingIds
                val pingColor = when {
                    profile.lastPingMs == null -> TextMuted
                    profile.lastPingMs < 120 -> StatusConnected
                    profile.lastPingMs < 300 -> StatusWarning
                    else -> MaterialTheme.colorScheme.error
                }

                FlowCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectServer(profile) }
                        .testTag("server_item_${profile.id}"),
                    borderColor = if (isSelected) StatusConnected.copy(alpha = 0.6f) else HairlineBorder
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProtocolBadge(protocol = profile.protocol)
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isSelected) {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = StatusConnected,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${profile.host}:${profile.port}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = profile.lastPingMs?.let { "$it ms" } ?: "— ms",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = pingColor
                            )
                            IconButton(
                                onClick = { onTestServer(profile) },
                                enabled = !isTesting
                            ) {
                                if (isTesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = ElectricBlue
                                    )
                                } else {
                                    Icon(
                                        Icons.Outlined.NetworkCheck,
                                        contentDescription = "Test server",
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
