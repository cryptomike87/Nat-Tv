package com.nattv.app.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nattv.app.domain.model.Program
import com.nattv.app.domain.model.TvChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class IptvRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = SecureIptvStore(applicationContext)
        val saved = store.load()
        if (saved.accounts.isEmpty() && saved.epgUrl.isBlank()) return@withContext Result.success()

        val refreshedChannels = mutableListOf<TvChannel>()
        saved.accounts.forEach { account ->
            try {
                val loaded = when (account.type) {
                    "XTREAM" -> IptvRepository().loadXtream(
                        account.serverUrl, account.username, account.password
                    ).channels
                    else -> IptvRepository().loadM3u(account.serverUrl).channels
                }
                refreshedChannels += loaded.map { channel ->
                    val old = saved.channels.firstOrNull {
                        it.accountId == account.id && it.id == channel.id
                    }
                    TvChannel(
                        id = channel.id,
                        accountId = account.id,
                        name = channel.name,
                        streamUrl = channel.streamUrl,
                        logoUrl = channel.logoUrl,
                        groupName = channel.category,
                        tvgId = channel.tvgId,
                        isFavorite = old?.isFavorite ?: false
                    )
                }
            } catch (_: Exception) {
                refreshedChannels += saved.channels.filter { it.accountId == account.id }
            }
        }

        var programmes = saved.programmes
        if (saved.epgUrl.isNotBlank()) {
            try {
                val guide = XmlTvRepository().loadGuide(
                    saved.epgUrl,
                    saved.epgUsername.takeIf { it.isNotBlank() },
                    saved.epgPassword.takeIf { it.isNotBlank() }
                )
                programmes = guide.programmes.map { p ->
                    Program(
                        id = "${p.channelId}_${p.startUtcMillis}",
                        accountId = "",
                        channelId = p.channelId,
                        title = p.title,
                        description = p.description,
                        startUtcMillis = p.startUtcMillis,
                        endUtcMillis = p.endUtcMillis
                    )
                }
            } catch (_: Exception) {
                // Keep the last successfully loaded guide when the provider is temporarily unavailable.
            }
        }
        store.save(saved.copy(channels = refreshedChannels.distinctBy { it.accountId to it.id }, programmes = programmes))
        Result.success()
    }
}
