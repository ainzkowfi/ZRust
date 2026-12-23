package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.FtpProfile
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.DangerRed
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextCodeBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZArchiverGreen
import java.util.UUID

@Composable
fun FtpPanelLoginView(
    profile: FtpProfile,
    errorMessage: String?,
    isConnecting: Boolean,
    onConnect: (FtpProfile) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    var host by remember(profile.id, profile.host) { mutableStateOf(profile.host) }
    var portText by remember(profile.id, profile.port) { mutableStateOf(profile.port.toString()) }
    var username by remember(profile.id, profile.username) { mutableStateOf(profile.username) }
    var password by remember(profile.id, profile.password) { mutableStateOf(profile.password) }
    var passwordVisible by remember { mutableStateOf(false) }
    var initialPath by remember(profile.id, profile.initialPath) { mutableStateOf(profile.initialPath) }
    var passiveMode by remember(profile.id, profile.passiveMode) { mutableStateOf(profile.passiveMode) }
    var useFtps by remember(profile.id, profile.useFtps) { mutableStateOf(profile.useFtps) }

    val canSubmit = !isConnecting && host.isNotBlank() && (portText.toIntOrNull() in 1..65535)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Router,
                    contentDescription = "FTP server",
                    tint = TextCodeBlue,
                    modifier = Modifier.size(26.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.label,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "FTP Panel Login",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
            }

            HorizontalDivider(color = HairlineDivider)

            if (!errorMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceElevated, RoundedCornerShape(4.dp))
                        .border(1.dp, DangerRed.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall.copy(color = DangerRed)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Host / IP") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_ftp_host_input")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { v -> portText = v.filter { it.isDigit() }.take(5) },
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .width(90.dp)
                        .testTag("panel_ftp_port_input")
                )
            }

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Username") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("panel_ftp_user_input")
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                            tint = TextSecondary
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("panel_ftp_pass_input")
            )

            OutlinedTextField(
                value = initialPath,
                onValueChange = { initialPath = it },
                label = { Text("Remote Path") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("panel_ftp_path_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Passive Mode (PASV)",
                    style = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary)
                )
                Switch(
                    checked = passiveMode,
                    onCheckedChange = { passiveMode = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AmoledBlack,
                        checkedTrackColor = ZArchiverGreen
                    ),
                    modifier = Modifier.testTag("panel_ftp_pasv_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "FTPS (TLS)",
                        style = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary)
                    )
                    Text(
                        text = "Requires native Rust build with --features ftps",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
                Switch(
                    checked = useFtps,
                    onCheckedChange = { useFtps = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AmoledBlack,
                        checkedTrackColor = ZArchiverGreen
                    ),
                    modifier = Modifier.testTag("panel_ftp_ftps_switch")
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDisconnect,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Close FTP", color = TextSecondary)
                }
                Button(
                    onClick = {
                        val updated = profile.copy(
                            host = host.trim(),
                            port = (portText.toIntOrNull() ?: 21).coerceIn(1, 65535),
                            username = username.trim(),
                            password = password,
                            initialPath = initialPath.trim().ifEmpty { "/" }.let {
                                if (it.startsWith("/")) it else "/$it"
                            },
                            passiveMode = passiveMode,
                            useFtps = useFtps
                        )
                        onConnect(updated)
                    },
                    enabled = canSubmit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZArchiverGreen,
                        contentColor = AmoledBlack
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("panel_ftp_connect_button")
                ) {
                    Text(if (isConnecting) "Connecting..." else "Connect")
                }
            }
        }
    }
}

@Composable
fun FtpProfileDialog(
    initialProfile: FtpProfile?,
    onDismiss: () -> Unit,
    onSave: (FtpProfile, Boolean) -> Unit
) {
    var label by remember(initialProfile) { mutableStateOf(initialProfile?.label ?: "MikroTik Main") }
    var host by remember(initialProfile) { mutableStateOf(initialProfile?.host ?: "192.168.88.1") }
    var portText by remember(initialProfile) { mutableStateOf((initialProfile?.port ?: 21).toString()) }
    var username by remember(initialProfile) { mutableStateOf(initialProfile?.username ?: "admin") }
    var password by remember(initialProfile) { mutableStateOf(initialProfile?.password ?: "") }
    var passwordVisible by remember { mutableStateOf(false) }
    var initialPath by remember(initialProfile) { mutableStateOf(initialProfile?.initialPath ?: "/") }
    var passiveMode by remember(initialProfile) { mutableStateOf(initialProfile?.passiveMode ?: true) }
    var useFtps by remember(initialProfile) { mutableStateOf(initialProfile?.useFtps ?: false) }

    val canSubmit = host.isNotBlank() && (portText.toIntOrNull() in 1..65535)

    fun buildProfile(): FtpProfile {
        val cleanHost = host.trim()
        val cleanLabel = label.trim().ifEmpty { cleanHost }
        val cleanPort = (portText.toIntOrNull() ?: 21).coerceIn(1, 65535)
        val cleanPath = initialPath.trim().ifEmpty { "/" }.let { if (it.startsWith("/")) it else "/$it" }
        return FtpProfile(
            id = initialProfile?.id ?: UUID.randomUUID().toString(),
            label = cleanLabel,
            host = cleanHost,
            port = cleanPort,
            username = username.trim(),
            password = password,
            initialPath = cleanPath,
            passiveMode = passiveMode,
            useFtps = useFtps
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .background(SurfaceSheet, RoundedCornerShape(8.dp))
                .border(1.dp, HairlineDivider, RoundedCornerShape(8.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (initialProfile == null) "Add FTP Server" else "Edit FTP Server",
                style = MaterialTheme.typography.titleMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            )
            HorizontalDivider(color = HairlineDivider)

            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Label (e.g. MikroTik Main)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ftp_label_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Host / IP") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ftp_host_input")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { v -> portText = v.filter { it.isDigit() }.take(5) },
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .width(90.dp)
                        .testTag("ftp_port_input")
                )
            }

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Username") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ftp_user_input")
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                            tint = TextSecondary
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ftp_pass_input")
            )

            OutlinedTextField(
                value = initialPath,
                onValueChange = { initialPath = it },
                label = { Text("Initial Path") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ftp_path_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Passive Mode (PASV)",
                        style = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary)
                    )
                    Text(
                        text = "Recommended for RouterOS & NAT firewalls",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
                Switch(
                    checked = passiveMode,
                    onCheckedChange = { passiveMode = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AmoledBlack,
                        checkedTrackColor = ZArchiverGreen
                    ),
                    modifier = Modifier.testTag("ftp_pasv_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "FTPS (TLS)",
                        style = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary)
                    )
                    Text(
                        text = "Requires native Rust build with --features ftps",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
                Switch(
                    checked = useFtps,
                    onCheckedChange = { useFtps = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AmoledBlack,
                        checkedTrackColor = ZArchiverGreen
                    ),
                    modifier = Modifier.testTag("ftp_ftps_switch")
                )
            }

            HorizontalDivider(color = HairlineDivider)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { onSave(buildProfile(), false) },
                    enabled = canSubmit,
                    modifier = Modifier.testTag("ftp_save_button")
                ) {
                    Text("Save", color = ZArchiverGreen)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSave(buildProfile(), true) },
                    enabled = canSubmit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZArchiverGreen,
                        contentColor = AmoledBlack
                    ),
                    modifier = Modifier.testTag("ftp_connect_button")
                ) {
                    Text("Connect")
                }
            }
        }
    }
}
