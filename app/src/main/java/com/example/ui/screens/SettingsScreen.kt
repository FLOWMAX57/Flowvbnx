package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AppSettings
import com.example.ui.components.FlowCard
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.OnElectricBlue
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onAutoReconnectChange: (Boolean) -> Unit,
    onTimeoutChange: (Int) -> Unit,
    onDnsSave: (String, String) -> Unit,
    onMtuChange: (Int) -> Unit,
    onBatterySaverChange: (Boolean) -> Unit,
    onRouteIpv6Change: (Boolean) -> Unit,
    onLanguageChange: (String) -> Unit
) {
    var primaryDns by remember(settings.defaultDns) { mutableStateOf(settings.defaultDns) }
    var secondaryDns by remember(settings.secondaryDns) { mutableStateOf(settings.secondaryDns) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
            }
        }

        // Language / RTL
        item {
            FlowCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_language),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = settings.languageTag == "en",
                            onClick = { onLanguageChange("en") },
                            label = { Text("English (LTR)") },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("lang_en_chip")
                        )
                        FilterChip(
                            selected = settings.languageTag == "ar",
                            onClick = { onLanguageChange("ar") },
                            label = { Text("العربية (RTL)") },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("lang_ar_chip")
                        )
                    }
                }
            }
        }

        // Connection Engine Controls
        item {
            FlowCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ToggleRow(
                        title = stringResource(R.string.settings_auto_reconnect),
                        subtitle = stringResource(R.string.settings_auto_reconnect_desc),
                        checked = settings.autoReconnect,
                        onCheckedChange = onAutoReconnectChange,
                        tag = "auto_reconnect_switch"
                    )
                    ToggleRow(
                        title = stringResource(R.string.settings_battery_mode),
                        subtitle = stringResource(R.string.settings_battery_mode_desc),
                        checked = settings.batterySaverMode,
                        onCheckedChange = onBatterySaverChange,
                        tag = "battery_saver_switch"
                    )
                    ToggleRow(
                        title = stringResource(R.string.settings_ipv6_block),
                        subtitle = stringResource(R.string.settings_ipv6_block_desc),
                        checked = settings.routeIpv6Safely,
                        onCheckedChange = onRouteIpv6Change,
                        tag = "ipv6_safe_switch"
                    )
                }
            }
        }

        // Timeout & MTU Sliders
        item {
            FlowCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.settings_timeout), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text("${settings.connectionTimeoutSec}s", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = ElectricBlue)
                    }
                    Slider(
                        value = settings.connectionTimeoutSec.toFloat(),
                        onValueChange = { onTimeoutChange(it.toInt()) },
                        valueRange = 5f..45f,
                        colors = SliderDefaults.colors(thumbColor = ElectricBlue, activeTrackColor = ElectricBlue)
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.settings_mtu), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text("${settings.mtu}", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = ElectricBlue)
                    }
                    Slider(
                        value = settings.mtu.toFloat(),
                        onValueChange = { onMtuChange(it.toInt()) },
                        valueRange = 1280f..1500f,
                        colors = SliderDefaults.colors(thumbColor = ElectricBlue, activeTrackColor = ElectricBlue)
                    )
                }
            }
        }

        // DNS Configuration
        item {
            FlowCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(stringResource(R.string.settings_dns), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = primaryDns,
                            onValueChange = { primaryDns = it },
                            label = { Text("Primary") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = secondaryDns,
                            onValueChange = { secondaryDns = it },
                            label = { Text("Secondary") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = { onDnsSave(primaryDns, secondaryDns) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_dns_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = OnElectricBlue
                        )
                    ) {
                        Text("Apply Default DNS")
                    }
                }
            }
        }

        // System Info & Policy
        item {
            FlowCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Engine Information", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = "FLOW VPN X v${BuildConfig.VERSION_NAME} • Android 10–16 • ARM64 Ready",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = ElectricBlue
                    )
                    Text(
                        text = stringResource(R.string.authorized_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    Text(
                        text = "Tunneling note: SSH, SSL/TLS, WebSocket, SOCKS5, HTTP CONNECT, and WireGuard perform real protected upstream handshake verification. Full proprietary WireGuard Noise_IKpsk2 packet encryption requires linking the native libwg-go binary.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
