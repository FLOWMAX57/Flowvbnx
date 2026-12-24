package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.VpnProfileEntity
import com.example.data.model.TunnelProtocol
import com.example.data.model.ValidationResult
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.OnElectricBlue
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.utils.ConfigValidator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditorSheet(
    initialProfile: VpnProfileEntity?,
    defaultDns: String,
    secondaryDns: String,
    defaultMtu: Int,
    onDismiss: () -> Unit,
    onSave: (VpnProfileEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(initialProfile?.name.orEmpty()) }
    var protocol by remember {
        mutableStateOf(TunnelProtocol.fromString(initialProfile?.protocol))
    }
    var host by remember { mutableStateOf(initialProfile?.host.orEmpty()) }
    var portText by remember { mutableStateOf((initialProfile?.port ?: protocol.defaultPort).toString()) }
    var username by remember { mutableStateOf(initialProfile?.username.orEmpty()) }
    var passwordOrKey by remember { mutableStateOf(initialProfile?.passwordOrKey.orEmpty()) }
    var sniHost by remember { mutableStateOf(initialProfile?.sniHost.orEmpty()) }
    var wsPath by remember { mutableStateOf(initialProfile?.wsPath ?: "/") }
    var dnsPrimary by remember { mutableStateOf(initialProfile?.dnsPrimary ?: defaultDns) }
    var dnsSecondary by remember { mutableStateOf(initialProfile?.dnsSecondary ?: secondaryDns) }
    var mtuText by remember { mutableStateOf((initialProfile?.mtu ?: defaultMtu).toString()) }
    var useTls by remember { mutableStateOf(initialProfile?.useTls ?: protocol.supportsTls) }
    var wgPrivateKey by remember { mutableStateOf(initialProfile?.wgPrivateKey.orEmpty()) }
    var wgPeerPublicKey by remember { mutableStateOf(initialProfile?.wgPeerPublicKey.orEmpty()) }
    var wgAddress by remember { mutableStateOf(initialProfile?.wgAddress ?: "10.0.0.2/32") }
    var wgAllowedIps by remember { mutableStateOf(initialProfile?.wgAllowedIps ?: "0.0.0.0/0") }
    var notes by remember { mutableStateOf(initialProfile?.notes.orEmpty()) }
    var protocolMenuExpanded by remember { mutableStateOf(false) }
    var validationResult by remember { mutableStateOf<ValidationResult?>(null) }

    fun buildCandidate(): VpnProfileEntity {
        val port = portText.toIntOrNull() ?: protocol.defaultPort
        val mtu = mtuText.toIntOrNull() ?: defaultMtu
        return VpnProfileEntity(
            id = initialProfile?.id ?: 0L,
            name = name.trim(),
            protocol = protocol.name,
            host = host.trim(),
            port = port,
            username = username.trim(),
            passwordOrKey = passwordOrKey,
            sniHost = sniHost.trim(),
            wsPath = wsPath.trim().ifEmpty { "/" },
            dnsPrimary = dnsPrimary.trim(),
            dnsSecondary = dnsSecondary.trim(),
            mtu = mtu,
            useTls = useTls,
            sourceFormat = initialProfile?.sourceFormat ?: "CUSTOM",
            wgPrivateKey = wgPrivateKey.trim(),
            wgPeerPublicKey = wgPeerPublicKey.trim(),
            wgAddress = wgAddress.trim().ifEmpty { "10.0.0.2/32" },
            wgAllowedIps = wgAllowedIps.trim().ifEmpty { "0.0.0.0/0" },
            notes = notes.trim(),
            isTemplate = false,
            lastPingMs = initialProfile?.lastPingMs,
            lastTestedAt = initialProfile?.lastTestedAt,
            createdAt = initialProfile?.createdAt ?: System.currentTimeMillis()
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceDark,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initialProfile == null) stringResource(R.string.action_add_profile) else "Edit Profile",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Profile Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_name_input")
            )

            ExposedDropdownMenuBox(
                expanded = protocolMenuExpanded,
                onExpandedChange = { protocolMenuExpanded = !protocolMenuExpanded }
            ) {
                OutlinedTextField(
                    value = protocol.displayName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.label_protocol)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = protocolMenuExpanded) },
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = protocolMenuExpanded,
                    onDismissRequest = { protocolMenuExpanded = false }
                ) {
                    TunnelProtocol.entries.forEach { item ->
                        DropdownMenuItem(
                            text = { Text("${item.displayName} (:${item.defaultPort})") },
                            onClick = {
                                protocol = item
                                portText = item.defaultPort.toString()
                                useTls = item.supportsTls
                                protocolMenuExpanded = false
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Server Host / IP") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("profile_host_input")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { c -> c.isDigit() } },
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .width(104.dp)
                        .testTag("profile_port_input")
                )
            }

            if (protocol == TunnelProtocol.WIREGUARD) {
                OutlinedTextField(
                    value = wgPrivateKey,
                    onValueChange = { wgPrivateKey = it },
                    label = { Text("WireGuard PrivateKey (Base64)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = wgPeerPublicKey,
                    onValueChange = { wgPeerPublicKey = it },
                    label = { Text("Peer PublicKey (Base64)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = wgAddress,
                        onValueChange = { wgAddress = it },
                        label = { Text("Interface CIDR") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = wgAllowedIps,
                        onValueChange = { wgAllowedIps = it },
                        label = { Text("AllowedIPs") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = passwordOrKey,
                        onValueChange = { passwordOrKey = it },
                        label = { Text("Password / Token") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (protocol == TunnelProtocol.SSL_TLS || protocol == TunnelProtocol.WEBSOCKET || protocol == TunnelProtocol.HTTP_CONNECT) {
                    OutlinedTextField(
                        value = sniHost,
                        onValueChange = { sniHost = it },
                        label = { Text("SNI / Host Header (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (protocol == TunnelProtocol.WEBSOCKET || protocol == TunnelProtocol.DOH_TUNNEL) {
                    OutlinedTextField(
                        value = wsPath,
                        onValueChange = { wsPath = it },
                        label = { Text(if (protocol == TunnelProtocol.DOH_TUNNEL) "DoH Path (e.g. /dns-query)" else "WebSocket Path") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (protocol == TunnelProtocol.WEBSOCKET) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Use TLS (wss://)", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = useTls, onCheckedChange = { useTls = it })
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = dnsPrimary,
                    onValueChange = { dnsPrimary = it },
                    label = { Text("Primary DNS") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = dnsSecondary,
                    onValueChange = { dnsSecondary = it },
                    label = { Text("Secondary DNS") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = mtuText,
                onValueChange = { mtuText = it.filter { c -> c.isDigit() } },
                label = { Text("MTU (1280–1500)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                minLines = 2,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            validationResult?.let { result ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    result.errors.forEach { err ->
                        Text("• $err", style = MaterialTheme.typography.bodySmall, color = StatusError)
                    }
                    result.warnings.forEach { warn ->
                        Text("• $warn", style = MaterialTheme.typography.bodySmall, color = StatusWarning)
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { validationResult = ConfigValidator.validate(buildCandidate()) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("validate_profile_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.action_validate))
                }
                Button(
                    onClick = {
                        val candidate = buildCandidate()
                        val res = ConfigValidator.validate(candidate)
                        validationResult = res
                        if (res.isValid) {
                            onSave(candidate)
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_profile_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = OnElectricBlue
                    )
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}
