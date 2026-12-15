package com.nattv.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nattv.app.data.XmlTvRepository
import com.nattv.app.ui.theme.Gold
import com.nattv.app.ui.theme.Muted
import kotlinx.coroutines.launch

@Composable
fun XmlTvSetupScreen() {
    var epgUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var resultMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Connect your programme guide",
            style = MaterialTheme.typography.titleLarge,
            color = Gold
        )
        Text(
            "Enter the XMLTV EPG address supplied by your IPTV provider. " +
                "Username and password are optional and are used only if the EPG server requires login.",
            color = Muted,
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedTextField(
            value = epgUrl,
            onValueChange = { epgUrl = it; resultMessage = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("XMLTV URL (HTTPS)") },
            placeholder = { Text("https://provider.example/epg.xml") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it; resultMessage = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Username (optional)") },
            singleLine = true
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; resultMessage = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Password (optional)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        Button(
            onClick = {
                loading = true
                resultMessage = null
                scope.launch {
                    try {
                        val guide = XmlTvRepository().loadGuide(
                            epgUrl = epgUrl,
                            username = username.takeIf { it.isNotBlank() },
                            password = password.takeIf { it.isNotBlank() }
                        )
                        isError = false
                        resultMessage = "Connection successful. Loaded ${guide.channels.size} channels " +
                            "and ${guide.programmes.size} programme entries."
                    } catch (error: Exception) {
                        isError = true
                        resultMessage = error.message ?: "Could not load the XMLTV guide."
                    } finally {
                        loading = false
                    }
                }
            },
            enabled = !loading && epgUrl.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (loading) {
                CircularProgressIndicator()
            } else {
                Text("Test Connection & Load Guide")
            }
        }
        resultMessage?.let { message ->
            Text(
                text = message,
                color = if (isError) MaterialTheme.colorScheme.error else Gold,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Text(
            "Security: NAT TV requires HTTPS for XMLTV connections. Login details are not written to logs or saved by this setup screen.",
            color = Muted,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
