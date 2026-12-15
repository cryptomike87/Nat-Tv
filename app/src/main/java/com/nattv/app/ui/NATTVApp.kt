package com.nattv.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.nattv.app.data.IptvRepository
import com.nattv.app.data.SavedAppState
import com.nattv.app.data.SavedIptvAccount
import com.nattv.app.data.SecureIptvStore
import com.nattv.app.data.XmlTvRepository
import com.nattv.app.domain.model.Program
import com.nattv.app.domain.model.TvChannel
import com.nattv.app.ui.theme.Gold
import com.nattv.app.ui.theme.Muted
import com.nattv.app.ui.theme.Obsidian
import com.nattv.app.ui.theme.Panel
import com.nattv.app.ui.theme.SoftWhite
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private enum class NatPage(val label: String) {
    HOME("Home"), LIVE("Live TV"), GUIDE("TV Guide"), FAVORITES("Favorites"),
    ADD_ACCOUNT("Add IPTV"), EPG_SETUP("TV Guide Setup"), SETTINGS("Settings"), PLAYER("Now Playing")
}
private enum class LoginMode(val label: String) { XTREAM("Xtream Codes"), M3U("M3U Playlist") }

@Composable
fun NATTVApp() {
    val context = LocalContext.current
    val store = remember { SecureIptvStore(context) }
    var saved by remember { mutableStateOf(store.load()) }
    var page by remember { mutableStateOf(NatPage.HOME) }
    var activeChannel by remember { mutableStateOf<TvChannel?>(null) }
    var search by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf("All") }
    var loadingRefresh by remember { mutableStateOf(false) }
    var refreshMessage by remember { mutableStateOf<String?>(null) }
    val isTv = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
        Configuration.UI_MODE_TYPE_TELEVISION
    val scope = rememberCoroutineScope()
    val player = remember { ExoPlayer.Builder(context.applicationContext).build() }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    fun persist(next: SavedAppState) {
        saved = next
        store.save(next)
    }

    fun play(channel: TvChannel) {
        activeChannel = channel
        player.setMediaItem(MediaItem.fromUri(channel.streamUrl))
        player.prepare()
        player.playWhenReady = true
        persist(saved.copy(lastChannelId = channel.id))
        page = NatPage.PLAYER
    }

    LaunchedEffect(Unit) {
        if (saved.accounts.isNotEmpty() || saved.epgUrl.isNotBlank()) {
            loadingRefresh = true
            try { persist(refreshSavedState(saved)) } finally { loadingRefresh = false }
        }
    }

    fun refreshNow() {
        scope.launch {
            loadingRefresh = true
            refreshMessage = null
            try {
                persist(refreshSavedState(saved))
                refreshMessage = "Channels and programme listings refreshed."
            } catch (error: Exception) {
                refreshMessage = error.message ?: "Refresh failed. Your saved channel list is still available."
            } finally { loadingRefresh = false }
        }
    }

    val pages = listOf(NatPage.HOME, NatPage.LIVE, NatPage.GUIDE, NatPage.FAVORITES, NatPage.SETTINGS)
    Surface(Modifier.fillMaxSize(), color = Obsidian, contentColor = SoftWhite) {
        if (isTv) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.width(205.dp).fillMaxHeight().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Brand()
                    Spacer(Modifier.height(12.dp))
                    (pages + listOf(NatPage.ADD_ACCOUNT, NatPage.EPG_SETUP)).forEach { item ->
                        TextButton(onClick = { page = item }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                if (page == item) "◆  ${item.label}" else item.label,
                                color = if (page == item) Gold else SoftWhite
                            )
                        }
                    }
                }
                PageBody(
                    page, saved, activeChannel, player, search, { search = it },
                    selectedGroup, { selectedGroup = it }, loadingRefresh, refreshMessage, ::refreshNow,
                    onNavigate = { page = it },
                    onPlay = ::play,
                    onToggleFavorite = { channel ->
                        persist(saved.copy(channels = saved.channels.map {
                            if (it.accountId == channel.accountId && it.id == channel.id)
                                it.copy(isFavorite = !it.isFavorite) else it
                        }))
                    },
                    onConnect = { account, channels ->
                        val retained = saved.channels.filterNot { it.accountId == account.id }
                        persist(saved.copy(
                            accounts = saved.accounts.filterNot { it.id == account.id } + account,
                            channels = retained + channels
                        ))
                        page = NatPage.LIVE
                    },
                    onSaveGuide = { url, user, pass, programs ->
                        persist(saved.copy(epgUrl = url, epgUsername = user, epgPassword = pass, programmes = programs))
                        page = NatPage.GUIDE
                    },
                    onDeleteAccount = { accountId ->
                        persist(saved.copy(
                            accounts = saved.accounts.filterNot { it.id == accountId },
                            channels = saved.channels.filterNot { it.accountId == accountId }
                        ))
                    }
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                PageBody(
                    page, saved, activeChannel, player, search, { search = it },
                    selectedGroup, { selectedGroup = it }, loadingRefresh, refreshMessage, ::refreshNow,
                    onNavigate = { page = it },
                    onPlay = ::play,
                    onToggleFavorite = { channel ->
                        persist(saved.copy(channels = saved.channels.map {
                            if (it.accountId == channel.accountId && it.id == channel.id)
                                it.copy(isFavorite = !it.isFavorite) else it
                        }))
                    },
                    onConnect = { account, channels ->
                        val retained = saved.channels.filterNot { it.accountId == account.id }
                        persist(saved.copy(
                            accounts = saved.accounts.filterNot { it.id == account.id } + account,
                            channels = retained + channels
                        ))
                        page = NatPage.LIVE
                    },
                    onSaveGuide = { url, user, pass, programs ->
                        persist(saved.copy(epgUrl = url, epgUsername = user, epgPassword = pass, programmes = programs))
                        page = NatPage.GUIDE
                    },
                    onDeleteAccount = { accountId ->
                        persist(saved.copy(
                            accounts = saved.accounts.filterNot { it.id == accountId },
                            channels = saved.channels.filterNot { it.accountId == accountId }
                        ))
                    }
                )
                NavigationBar(containerColor = Panel) {
                    listOf(NatPage.HOME, NatPage.LIVE, NatPage.GUIDE, NatPage.FAVORITES, NatPage.SETTINGS)
                        .forEach { item ->
                            NavigationBarItem(
                                selected = page == item,
                                onClick = { page = item },
                                icon = { Text(item.label.take(1), fontWeight = FontWeight.Bold) },
                                label = { Text(item.label, maxLines = 1) }
                            )
                        }
                }
            }
        }
    }
}

@Composable
private fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("N", color = Obsidian, fontWeight = FontWeight.Black,
            modifier = Modifier.padding(5.dp))
        Text("NAT TV", color = Gold, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PageBody(
    page: NatPage,
    saved: SavedAppState,
    activeChannel: TvChannel?,
    player: ExoPlayer,
    search: String,
    onSearch: (String) -> Unit,
    selectedGroup: String,
    onGroup: (String) -> Unit,
    loadingRefresh: Boolean,
    refreshMessage: String?,
    onRefresh: () -> Unit,
    onNavigate: (NatPage) -> Unit,
    onPlay: (TvChannel) -> Unit,
    onToggleFavorite: (TvChannel) -> Unit,
    onConnect: (SavedIptvAccount, List<TvChannel>) -> Unit,
    onSaveGuide: (String, String, String, List<Program>) -> Unit,
    onDeleteAccount: (String) -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (page != NatPage.PLAYER) {
            Text(page.label, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        when (page) {
            NatPage.HOME -> {
                Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("YOUR ENTERTAINMENT, ONE PLACE", color = Gold, fontWeight = FontWeight.Bold)
                        Text(
                            if (saved.channels.isEmpty()) "Connect your IPTV provider to bring your channels into NAT TV."
                            else "${saved.channels.size} channels ready across ${saved.accounts.size} account(s).",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (loadingRefresh) CircularProgressIndicator()
                        Text("Xtream Codes • M3U • XMLTV", color = Muted)
                        Button(onClick = { onNavigate(NatPage.ADD_ACCOUNT) }) { Text("Add IPTV Account") }
                        OutlinedButton(onClick = { onNavigate(NatPage.GUIDE) }) { Text("Open TV Guide") }
                    }
                }
                saved.lastChannelId?.let { lastId ->
                    saved.channels.firstOrNull { it.id == lastId }?.let { last ->
                        Text("Continue Watching", color = Gold, fontWeight = FontWeight.SemiBold)
                        OutlinedCard(Modifier.fillMaxWidth().clickable { onPlay(last) }) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(last.name, fontWeight = FontWeight.Bold)
                                    Text("Last channel played", color = Muted, style = MaterialTheme.typography.bodySmall)
                                }
                                Text("▶ Resume", color = Gold)
                            }
                        }
                    }
                }
                if (saved.channels.isNotEmpty()) {
                    Text("Your channels", color = Gold, fontWeight = FontWeight.SemiBold)
                    ChannelList(saved.channels.take(8), saved.programmes, onPlay, onToggleFavorite)
                }
            }
            NatPage.LIVE -> {
                if (saved.channels.isEmpty()) {
                    Text("No channels loaded yet. Add your provider's Xtream login or M3U playlist.", color = Muted)
                    Button(onClick = { onNavigate(NatPage.ADD_ACCOUNT) }) { Text("Add IPTV Account") }
                } else {
                    OutlinedTextField(
                        value = search, onValueChange = onSearch, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Search channels") }, singleLine = true
                    )
                    val groups = listOf("All") + saved.channels.mapNotNull { it.groupName }.distinct().sorted()
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        groups.take(8).forEach { group ->
                            FilterChip(selected = selectedGroup == group, onClick = { onGroup(group) }, label = { Text(group) })
                        }
                    }
                    val visible = saved.channels.filter {
                        (selectedGroup == "All" || it.groupName == selectedGroup) &&
                            (search.isBlank() || it.name.contains(search, true) || it.groupName.orEmpty().contains(search, true))
                    }
                    Text("${visible.size} channels", color = Muted)
                    ChannelList(visible, saved.programmes, onPlay, onToggleFavorite)
                }
            }
            NatPage.FAVORITES -> {
                val favorites = saved.channels.filter { it.isFavorite }
                if (favorites.isEmpty()) Text("Your favorite channels will appear here. Tap ☆ beside a channel to save it.", color = Muted)
                else ChannelList(favorites, saved.programmes, onPlay, onToggleFavorite)
            }
            NatPage.GUIDE -> {
                if (saved.programmes.isEmpty()) {
                    Text("No programme listings loaded. Add your provider's XMLTV guide URL.", color = Muted)
                    Button(onClick = { onNavigate(NatPage.EPG_SETUP) }) { Text("Set up XMLTV Guide") }
                } else {
                    Text("Programme schedule for the next six hours. Scroll sideways to see later programmes.", color = Muted)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("CHANNEL", modifier = Modifier.width(150.dp), color = Gold, fontWeight = FontWeight.Bold)
                        Text("PROGRAMMES  •  LOCAL TIME", color = Gold, fontWeight = FontWeight.Bold)
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(saved.channels, key = { it.accountId + it.id }) { channel ->
                            val now = System.currentTimeMillis()
                            val matched = saved.programmes.filter { p ->
                                p.channelId == channel.tvgId || p.channelId == channel.id ||
                                    p.channelId.equals(channel.name, true)
                            }.filter { it.endUtcMillis > now - 60 * 60 * 1000L &&
                                it.startUtcMillis < now + 6 * 60 * 60 * 1000L }
                                .sortedBy { it.startUtcMillis }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(
                                    Modifier.width(150.dp).clickable { onPlay(channel) }.padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(channel.name, color = Gold, fontWeight = FontWeight.Bold)
                                    Text("▶ Watch", color = Muted, style = MaterialTheme.typography.bodySmall)
                                }
                                Row(
                                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (matched.isEmpty()) {
                                        Text("No listings for this channel", color = Muted, modifier = Modifier.padding(12.dp))
                                    } else {
                                        matched.forEach { programme ->
                                            val hours = (programme.endUtcMillis - programme.startUtcMillis) / 3_600_000f
                                            val cardWidth = (hours * 150f).coerceIn(112f, 300f).dp
                                            OutlinedCard(Modifier.width(cardWidth).heightIn(min = 82.dp)) {
                                                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(
                                                        "${clock(programme.startUtcMillis)} – ${clock(programme.endUtcMillis)}",
                                                        color = Gold, style = MaterialTheme.typography.labelSmall
                                                    )
                                                    Text(programme.title, fontWeight = FontWeight.SemiBold, maxLines = 3)
                                                    programme.description?.let {
                                                        Text(it, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            NatPage.ADD_ACCOUNT -> AccountSetup(onConnect)
            NatPage.EPG_SETUP -> GuideSetup(saved, onSaveGuide)
            NatPage.SETTINGS -> {
                Text("Your provider details and downloaded channel data are stored encrypted using Android Keystore.", color = Muted)
                Button(onClick = onRefresh, enabled = !loadingRefresh) { Text(if (loadingRefresh) "Refreshing…" else "Refresh channels and guide") }
                Text("Connected accounts", color = Gold, fontWeight = FontWeight.Bold)
                if (saved.accounts.isEmpty()) Text("No IPTV accounts saved.", color = Muted)
                saved.accounts.forEach { account ->
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(account.name, fontWeight = FontWeight.Bold)
                                Text("${account.type} • ${account.serverUrl}", color = Muted, maxLines = 1)
                            }
                            TextButton(onClick = { onDeleteAccount(account.id) }) { Text("Remove") }
                        }
                    }
                }
                Button(onClick = { onNavigate(NatPage.ADD_ACCOUNT) }) { Text("Add another account") }
                HorizontalDivider(color = Muted)
                Text("Programme guide", color = Gold, fontWeight = FontWeight.Bold)
                Text(if (saved.epgUrl.isBlank()) "Not configured" else "XMLTV source configured", color = Muted)
                OutlinedButton(onClick = { onNavigate(NatPage.EPG_SETUP) }) { Text("Configure XMLTV") }
                refreshMessage?.let { Text(it, color = Muted) }
            }
            NatPage.PLAYER -> {
                TextButton(onClick = { player.pause(); onNavigate(NatPage.LIVE) }) { Text("← Back to channels", color = Gold) }
                activeChannel?.let { Text(it.name, style = MaterialTheme.typography.titleLarge) }
                AndroidView(
                    factory = { viewContext -> PlayerView(viewContext).apply { this.player = player; useController = true } },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 520.dp)
                )
                activeChannel?.let { channel ->
                    Text(channel.groupName ?: "Live TV", color = Muted)
                    val now = System.currentTimeMillis()
                    val current = saved.programmes.firstOrNull {
                        (it.channelId == channel.tvgId || it.channelId == channel.id) &&
                            it.startUtcMillis <= now && it.endUtcMillis > now
                    }
                    current?.let { Text("Now: ${it.title}") }
                }
            }
        }
    }
}

@Composable
private fun ChannelList(
    channels: List<TvChannel>,
    programmes: List<Program>,
    onPlay: (TvChannel) -> Unit,
    onToggleFavorite: (TvChannel) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        items(channels, key = { it.accountId + it.id }) { channel ->
            val now = System.currentTimeMillis()
            val current = programmes.firstOrNull {
                (it.channelId == channel.tvgId || it.channelId == channel.id) &&
                    it.startUtcMillis <= now && it.endUtcMillis > now
            }
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().clickable { onPlay(channel) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!channel.logoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = channel.logoUrl,
                            contentDescription = "${channel.name} logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(46.dp).padding(end = 8.dp)
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(channel.name, fontWeight = FontWeight.SemiBold)
                        Text(channel.groupName ?: "Live channel", color = Muted, style = MaterialTheme.typography.bodySmall)
                        current?.let { Text("Now: ${it.title}", color = Gold, style = MaterialTheme.typography.bodySmall) }
                    }
                    TextButton(onClick = { onToggleFavorite(channel) }) {
                        Text(if (channel.isFavorite) "★" else "☆", color = Gold, style = MaterialTheme.typography.titleLarge)
                    }
                    TextButton(onClick = { onPlay(channel) }) { Text("Play", color = Gold) }
                }
            }
        }
    }
}

@Composable
private fun AccountSetup(onConnect: (SavedIptvAccount, List<TvChannel>) -> Unit) {
    var mode by remember { mutableStateOf(LoginMode.XTREAM) }
    var name by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Use details supplied by your IPTV provider. NAT TV does not provide channels or subscriptions.", color = Muted)
        TabRow(selectedTabIndex = mode.ordinal) {
            LoginMode.entries.forEach { item ->
                Tab(selected = mode == item, onClick = { mode = item; message = null }, text = { Text(item.label) })
            }
        }
        OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Account name (optional)") }, singleLine = true)
        OutlinedTextField(
            server, { server = it; message = null }, modifier = Modifier.fillMaxWidth(),
            label = { Text(if (mode == LoginMode.XTREAM) "Server URL" else "M3U playlist URL") },
            placeholder = { Text(if (mode == LoginMode.XTREAM) "https://provider.example:port" else "https://provider.example/get.php?...") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        if (mode == LoginMode.XTREAM) {
            OutlinedTextField(username, { username = it; message = null }, modifier = Modifier.fillMaxWidth(), label = { Text("Username") }, singleLine = true)
            OutlinedTextField(password, { password = it; message = null }, modifier = Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        }
        Button(
            onClick = {
                loading = true
                message = null
                scope.launch {
                    try {
                        val accountId = UUID.randomUUID().toString()
                        val loaded = if (mode == LoginMode.XTREAM) {
                            IptvRepository().loadXtream(server, username, password)
                        } else {
                            IptvRepository().loadM3u(server)
                        }
                        val account = SavedIptvAccount(
                            accountId, name.ifBlank { if (mode == LoginMode.XTREAM) "Xtream account" else "M3U playlist" },
                            mode.name, server.trim(), username.trim(), password
                        )
                        val channels = loaded.channels.map { c ->
                            TvChannel(c.id, accountId, c.name, c.streamUrl, c.logoUrl, c.category, c.tvgId)
                        }
                        onConnect(account, channels)
                    } catch (error: Exception) {
                        message = error.message ?: "Could not connect to your IPTV provider."
                    } finally { loading = false }
                }
            },
            enabled = !loading && server.isNotBlank() &&
                (mode == LoginMode.M3U || (username.isNotBlank() && password.isNotBlank())),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (loading) CircularProgressIndicator() else Text("Connect and import channels")
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text("Provider credentials are encrypted on this device. HTTPS connections are required.", color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun GuideSetup(
    saved: SavedAppState,
    onSave: (String, String, String, List<Program>) -> Unit
) {
    var url by remember { mutableStateOf(saved.epgUrl) }
    var username by remember { mutableStateOf(saved.epgUsername) }
    var password by remember { mutableStateOf(saved.epgPassword) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Add the XMLTV guide URL supplied by your provider. This is separate from your IPTV login.", color = Muted)
        OutlinedTextField(url, { url = it; message = null }, modifier = Modifier.fillMaxWidth(), label = { Text("XMLTV URL (HTTPS)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(username, { username = it; message = null }, modifier = Modifier.fillMaxWidth(), label = { Text("EPG username (optional)") }, singleLine = true)
        OutlinedTextField(password, { password = it; message = null }, modifier = Modifier.fillMaxWidth(), label = { Text("EPG password (optional)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button(
            onClick = {
                loading = true
                message = null
                scope.launch {
                    try {
                        val guide = XmlTvRepository().loadGuide(url, username.takeIf { it.isNotBlank() }, password.takeIf { it.isNotBlank() })
                        val programs = guide.programmes.map { p ->
                            Program("${p.channelId}_${p.startUtcMillis}", "", p.channelId, p.title, p.description, p.startUtcMillis, p.endUtcMillis)
                        }
                        onSave(url.trim(), username, password, programs)
                    } catch (error: Exception) {
                        message = error.message ?: "Could not load the XMLTV guide."
                    } finally { loading = false }
                }
            },
            enabled = !loading && url.isNotBlank(), modifier = Modifier.fillMaxWidth()
        ) {
            if (loading) CircularProgressIndicator() else Text("Test connection and load guide")
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (saved.programmes.isNotEmpty()) Text("${saved.programmes.size} programme entries currently saved.", color = Gold)
        Text("Guide details are encrypted on this device and refreshed automatically when online.", color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

private suspend fun refreshSavedState(saved: SavedAppState): SavedAppState {
    val updatedChannels = mutableListOf<TvChannel>()
    saved.accounts.forEach { account ->
        try {
            val loaded = if (account.type == "XTREAM") {
                IptvRepository().loadXtream(account.serverUrl, account.username, account.password).channels
            } else {
                IptvRepository().loadM3u(account.serverUrl).channels
            }
            updatedChannels += loaded.map { item ->
                val old = saved.channels.firstOrNull { it.accountId == account.id && it.id == item.id }
                TvChannel(
                    item.id, account.id, item.name, item.streamUrl, item.logoUrl,
                    item.category, item.tvgId, old?.isFavorite ?: false
                )
            }
        } catch (_: Exception) {
            updatedChannels += saved.channels.filter { it.accountId == account.id }
        }
    }
    var programs = saved.programmes
    if (saved.epgUrl.isNotBlank()) {
        try {
            val guide = XmlTvRepository().loadGuide(
                saved.epgUrl,
                saved.epgUsername.takeIf { it.isNotBlank() },
                saved.epgPassword.takeIf { it.isNotBlank() }
            )
            programs = guide.programmes.map { p ->
                Program(
                    "${p.channelId}_${p.startUtcMillis}", "", p.channelId,
                    p.title, p.description, p.startUtcMillis, p.endUtcMillis
                )
            }
        } catch (_: Exception) { }
    }
    return saved.copy(
        channels = updatedChannels.distinctBy { it.accountId to it.id }.ifEmpty { saved.channels },
        programmes = programs
    )
}

private fun clock(millis: Long): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))
