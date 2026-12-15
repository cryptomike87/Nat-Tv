package com.nattv.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.nattv.app.data.IptvRefreshWorker
import com.nattv.app.ui.NATTVApp
import com.nattv.app.ui.theme.NATTVTheme
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val refresh = PeriodicWorkRequestBuilder<IptvRefreshWorker>(12, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        WorkManager.getInstance(applicationContext).enqueueUniquePeriodicWork(
            "nattv_playlist_epg_refresh",
            ExistingPeriodicWorkPolicy.KEEP,
            refresh
        )
        setContent { NATTVTheme { NATTVApp() } }
    }
}
