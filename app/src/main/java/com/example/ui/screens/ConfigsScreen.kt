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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ConfigImportOutcome
import com.example.data.model.TunnelProtocol
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FlowCard
import com.example.ui.components.ProtocolBadge
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.OnElectricBlue
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ConfigsScreen(
    profiles: List<VpnProfileEntity>,
    activeProfileId: Long?,
    testingIds: Set<Long>,
    lastImportOutcome: ConfigImportOutcome?,
    onImportClick: () -> Unit,
    onCreateClick: () -> Unit,
    onEditClick: (VpnProfileEntity) -> Unit,
    onExportClick: (VpnProfileEntity) -> Unit,
    onDeleteClick: (VpnProfileEntity) -> Unit,
    onTestClick: (VpnProfileEntity) -> Unit,
    onSelectClick: (VpnProfileEntity) -> Unit,
    onAddTemplate: (TunnelProtocol) -> Unit,
    onDismissImportNotice: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Configuration Manager",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "Import .json, .conf, .ehi, .hat, or .hc files. Proprietary formats generate an honest editable stub without bypassing encryption.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onImportClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("configs_import_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = OnElectricBlue
                        )
                    ) {
                        Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_import))
                    }
                    FilledTonalButton(
                        onClick = onCreateClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("configs_create_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = SurfaceElevated,
                            contentColor = TextPrimary
                        )
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_add_profile))
                    }
                }
            }
        }

        lastImportOutcome?.let { outcome ->
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = if (outcome.requiresManualCompletion || !outcome.success) StatusWarningContainer else SurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        when {
                            !outcome.success -> StatusError.copy(alpha = 0.5f)
                            outcome.requiresManualCompletion -> StatusWarning.copy(alpha = 0.5f)
                            else -> StatusConnected.copy(alpha = 0.5f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = if (outcome.success) StatusWarning else StatusError,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = outcome.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                            if (outcome.rawMetadata.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = outcome.rawMetadata.entries.joinToString(" • ") { "${it.key}: ${it.value}" },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                        IconButton(onClick = onDismissImportNotice) {
                            Text("OK", color = ElectricBlue, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Editable Templates",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TunnelProtocol.entries) { protocol ->
                        AssistChip(
                            onClick = { onAddTemplate(protocol) },
                            label = {
                                Text(
                                    text = "+ ${protocol.shortCode}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp
                                )
                            },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
            }
        }

        if (profiles.isEmpty()) {
            item {
                FlowCard(modifier = Modifier.fillMaxWidth()) {
                    EmptyStateView(
                        icon = Icons.Outlined.Description,
                        title = "No Saved Profiles",
                        subtitle = "Import a .json, .conf, .ehi, .hat, or .hc config file, or create a custom profile for your authorized VPN server."
                    )
                }
            }
        } else {
            items(profiles, key = { it.id }) { profile ->
                val isSelected = profile.id == activeProfileId
                val isTesting = profile.id in testingIds
                FlowCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (isSelected) ElectricBlue.copy(alpha = 0.65f) else HairlineBorder
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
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
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Active",
                                    tint = StatusConnected,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Text(
                            text = "${profile.host.ifBlank { "(incomplete host)" }}:${profile.port} • ${profile.sourceFormat} • MTU ${profile.mtu}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = if (profile.isTemplate) StatusWarning else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (profile.notes.isNotBlank()) {
                            Text(
                                text = profile.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val pingLabel = profile.lastPingMs?.let { "$it ms" } ?: "Not tested"
                            Text(
                                text = "TCP: $pingLabel",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                color = if (profile.lastPingMs != null) StatusConnected else TextMuted
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onSelectClick(profile) },
                                    modifier = Modifier.testTag("select_profile_${profile.id}")
                                ) {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = "Select active",
                                        tint = if (isSelected) StatusConnected else TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onTestClick(profile) },
                                    enabled = !isTesting,
                                    modifier = Modifier.testTag("test_profile_${profile.id}")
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
                                            contentDescription = stringResource(R.string.action_test),
                                            tint = ElectricBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onEditClick(profile) },
                                    modifier = Modifier.testTag("edit_profile_${profile.id}")
                                ) {
                                    Icon(
                                        Icons.Outlined.Edit,
                                        contentDescription = stringResource(R.string.action_edit),
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onExportClick(profile) },
                                    modifier = Modifier.testTag("export_profile_${profile.id}")
                                ) {
                                    Icon(
                                        Icons.Outlined.FileDownload,
                                        contentDescription = stringResource(R.string.action_export),
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteClick(profile) },
                                    modifier = Modifier.testTag("delete_profile_${profile.id}")
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = StatusError,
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
