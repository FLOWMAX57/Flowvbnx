package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults.SecondaryIndicator
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.CveEntryEntity
import com.example.data.model.DiagnosticCheck
import com.example.data.model.LanDevice
import com.example.data.model.NetworkSnapshot
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FlowCard
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.OnElectricBlue
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusLow
import com.example.ui.theme.StatusMedium
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ScannerScreen(
    networkSnapshot: NetworkSnapshot,
    diagnosticChecks: List<DiagnosticCheck>,
    isRunningDiagnostics: Boolean,
    lanDevices: List<LanDevice>,
    isScanningLan: Boolean,
    lanScanProgress: Float,
    cveQuery: String,
    cveResults: List<CveEntryEntity>,
    onRunDiagnostics: () -> Unit,
    onScanLan: () -> Unit,
    onCveQueryChange: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Diagnostics", "LAN Scan", "Offline CVE")

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = SurfaceDark,
            contentColor = ElectricBlue,
            indicator = { tabPositions ->
                SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                    color = ElectricBlue
                )
            }
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selectedTab == index) ElectricBlue else TextSecondary
                        )
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scanner_tab_$index")
                )
            }
        }

        when (selectedTab) {
            0 -> DiagnosticsTab(
                networkSnapshot = networkSnapshot,
                checks = diagnosticChecks,
                isRunning = isRunningDiagnostics,
                onRun = onRunDiagnostics
            )
            1 -> LanScanTab(
                networkSnapshot = networkSnapshot,
                devices = lanDevices,
                isScanning = isScanningLan,
                progress = lanScanProgress,
                onScan = onScanLan
            )
            else -> OfflineCveTab(
                query = cveQuery,
                entries = cveResults,
                onQueryChange = onCveQueryChange
            )
        }
    }
}

@Composable
private fun DiagnosticsTab(
    networkSnapshot: NetworkSnapshot,
    checks: List<DiagnosticCheck>,
    isRunning: Boolean,
    onRun: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!networkSnapshot.isOnline) {
            item { OfflineStatusBanner() }
        }

        item {
            FlowCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Active Interface Telemetry",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    KeyValueRow("Transport", "${networkSnapshot.transportType} (${if (networkSnapshot.isOnline) "Online" else "Offline"})")
                    KeyValueRow("Interface", networkSnapshot.interfaceName)
                    KeyValueRow("Local IPv4", networkSnapshot.localIp)
                    KeyValueRow("Gateway", networkSnapshot.gatewayIp)
                    KeyValueRow("DNS", networkSnapshot.dnsServers.joinToString(", ").ifEmpty { "None" })
                    KeyValueRow("MTU / Metered", "${networkSnapshot.mtu ?: "—"} / ${if (networkSnapshot.isMetered) "Yes" else "No"}")
                }
            }
        }

        item {
            Button(
                onClick = onRun,
                enabled = !isRunning,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("run_diagnostics_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricBlue,
                    contentColor = OnElectricBlue
                )
            ) {
                if (isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = OnElectricBlue
                    )
                } else {
                    Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.action_scan_network))
            }
        }

        if (checks.isEmpty() && !isRunning) {
            item {
                FlowCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyStateView(
                        icon = Icons.Outlined.Radar,
                        title = "Ready to Analyze",
                        subtitle = "Run diagnostics to test DNS resolution, gateway response, public HTTPS reachability, and your active profile endpoint."
                    )
                }
            }
        } else {
            items(checks) { check ->
                FlowCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (check.passed) StatusConnected.copy(alpha = 0.45f) else StatusError.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (check.passed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                            contentDescription = if (check.passed) "Passed" else "Failed",
                            tint = if (check.passed) StatusConnected else StatusError,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = check.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                check.latencyMs?.let {
                                    Text(
                                        text = "$it ms",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = StatusConnected
                                    )
                                }
                            }
                            Text(
                                text = check.target,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = ElectricBlue
                            )
                            Text(
                                text = check.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanScanTab(
    networkSnapshot: NetworkSnapshot,
    devices: List<LanDevice>,
    isScanning: Boolean,
    progress: Float,
    onScan: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FlowCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = ElectricBlue.copy(alpha = 0.4f)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.WifiFind, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(20.dp))
                        Text(
                            text = stringResource(R.string.lan_auth_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }
                    Text(
                        text = stringResource(R.string.lan_auth_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text(
                        text = "Target Subnet: ${networkSnapshot.subnetPrefix?.let { "$it.0/24" } ?: "Connect to Wi-Fi / LAN"}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = if (networkSnapshot.subnetPrefix != null) StatusConnected else StatusWarning
                    )
                }
            }
        }

        item {
            Button(
                onClick = onScan,
                enabled = !isScanning && networkSnapshot.subnetPrefix != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("scan_lan_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricBlue,
                    contentColor = OnElectricBlue
                )
            ) {
                Text(if (isScanning) "Scanning ${(progress * 100).toInt()}%…" else stringResource(R.string.action_scan_lan))
            }
        }

        if (isScanning) {
            item {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = ElectricBlue,
                    trackColor = SurfaceElevated
                )
            }
        }

        if (devices.isEmpty() && !isScanning) {
            item {
                FlowCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyStateView(
                        icon = Icons.Outlined.DevicesOther,
                        title = "No Devices Scanned",
                        subtitle = "Run an authorized local subnet check to inspect reachable devices and common admin ports (22, 53, 80, 443, 8080)."
                    )
                }
            }
        } else {
            items(devices, key = { it.ipAddress }) { device ->
                FlowCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = device.ipAddress,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = ElectricBlue
                            )
                            Text(
                                text = "${device.reachabilityMs} ms",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = StatusConnected
                            )
                        }
                        Text(
                            text = device.hostname,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        if (device.serviceHints.isNotEmpty()) {
                            Text(
                                text = "Open ports: ${device.serviceHints.joinToString(", ")}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                        Text(
                            text = device.riskSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (22 in device.openPorts || (80 in device.openPorts && 443 !in device.openPorts)) StatusWarning else TextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineCveTab(
    query: String,
    entries: List<CveEntryEntity>,
    onQueryChange: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.cve_search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = ElectricBlue) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cve_search_input"),
                shape = RoundedCornerShape(12.dp)
            )
        }

        item {
            Text(
                text = "${stringResource(R.string.cve_offline_title)} • ${entries.size} entries (Works Offline)",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }

        if (entries.isEmpty()) {
            item {
                FlowCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyStateView(
                        icon = Icons.Outlined.Security,
                        title = "No Matching CVEs",
                        subtitle = "Try searching for SSH, TLS, OpenSSL, DNS, VPN, Wi-Fi, or a port number like 22 or 443."
                    )
                }
            }
        } else {
            items(entries, key = { it.cveId }) { cve ->
                val sevColor = when (cve.severity) {
                    "CRITICAL" -> StatusCritical
                    "HIGH" -> StatusError
                    "MEDIUM" -> StatusMedium
                    else -> StatusLow
                }
                FlowCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = sevColor.copy(alpha = 0.35f)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = cve.cveId,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = ElectricBlue
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = sevColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, sevColor.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "${cve.severity} ${cve.cvssScore}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = sevColor,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = cve.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "${cve.product} • ${cve.category} • Ports: ${cve.affectedPorts} • ${cve.publishedYear}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = TextMuted
                        )
                        Text(
                            text = cve.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = "Remediation: ${cve.remediation}",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusConnected
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyValueRow(key: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            color = TextPrimary
        )
    }
}
