package com.nattv.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nattv.app.data.IptvChannel
import com.nattv.app.data.IptvRepository
import com.nattv.app.ui.theme.Gold
import com.nattv.app.ui.theme.Muted
import kotlinx.coroutines.launch

private enum class IptvLoginMethod(val label: String) { XTREAM("Xtream Codes"), M3U("M3U URL") }

@Composable
fun IptvSetupScreen() {
    var method by remember { mutableStateOf(IptvLoginMethod.XTREAM) }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var playlistUrl by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var channels by remember { mutableStateOf<List<IptvChannel>>(emptyList()) }
    var accountStatus by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Connect your IPTV provider", color = Gold, style = MaterialTheme.typography.titleLarge)
        Text(
            "Use login details or a playlist URL supplied by your IPTV provider. NAT TV does not provide channels or subscriptions.",
            color = Muted, style = MaterialTheme.typography.bodyMedium
        )
        TabRow(selectedTabIndex = method.ordinal) {
            IptvLoginMethod.entries.forEach { item ->
                Tab(
                    selected = method == item,
                    onClick = { method = item; message = null; channels = emptyList() },
                    text = { Text(item.label) }
                )
            }
        }
        if (method == IptvLoginMethod.XTREAM) {
            OutlinedTextField(
                value = serverUrl, onValueChange = { serverUrl = it; message = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("Server URL") },
                placeholder = { Text("https://provider.example:port") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
            )
            OutlinedTextField(
                value = username, onValueChange = { username = it; message = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("Username") }, singleLine = true
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it; message = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("Password") },
                singleLine = true, visualTransformation = PasswordVisualTransformation()
            )
        } else {
            OutlinedTextField(
                value = playlistUrl, onValueChange = { playlistUrl = it; message = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("M3U playlist URL") },
                placeholder = { Text("https://provider.example/get.php?...") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
            )
        }
        Button(
            onClick = {
                loading = true
                message = null
                channels = emptyList()
                scope.launch {
                    try {
                        val result = if (method == IptvLoginMethod.XTREAM) {
                            IptvRepository().loadXtream(serverUrl, username, password)
                        } else {
                            IptvRepository().loadM3u(playlistUrl)
                        }
                        channels = result.channels
                        accountStatus = result.accountStatus
                        message = "Connected. Loaded ${result.channels.size} live channels."
                    } catch (error: Exception) {
                        message = error.message ?: "Could not connect to your IPTV provider."
                    } finally {
                        loading = false
                    }
                }
            },
            enabled = !loading && if (method == IptvLoginMethod.XTREAM) {
                serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
            } else playlistUrl.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (loading) CircularProgressIndicator() else Text("Connect & Load Channels")
        }
        message?.let { Text(it, color = if (channels.isEmpty()) MaterialTheme.colorScheme.error else Gold) }
        accountStatus?.let { Text("Account status: $it", color = Muted) }
        if (channels.isNotEmpty()) {
            Text("LIVE CHANNELS", color = Gold, style = MaterialTheme.typography.titleMedium)
            Text("Channel list loaded. Playback selection will be connected in the player update.", color = Muted)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(channels.take(300), key = { it.id + it.name }) { channel ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(channel.name, style = MaterialTheme.typography.bodyLarge)
                        channel.category?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                if (channels.size > 300) {
                    item { Text("Showing first 300 of ${channels.size} channels.", color = Muted) }
                }
            }
        }
        Text(
            "Security: NAT TV currently requires HTTPS. Login details are used for this connection only and are not saved. Add your XMLTV guide separately in Settings.",
            color = Muted, style = MaterialTheme.typography.bodySmall
        )
    }
}
