package com.taichioikawa.ytdropperandroid

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.taichioikawa.ytdropperandroid.ui.AppNavHost
import com.taichioikawa.ytdropperandroid.ui.theme.YtDropperAndroidTheme
import com.taichioikawa.ytdropperandroid.util.extractUrls
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val sharedUrls = MutableStateFlow<List<String>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        handleUpdateIntent(intent)

        setContent {
            YtDropperAndroidTheme {
                RequestNotificationPermission()
                val urls by sharedUrls.collectAsStateWithLifecycle()
                AppNavHost(sharedUrls = urls)
            }
        }
    }

    /** 更新通知から起動された場合は、その場でもう一度リリースを確認する */
    private fun handleUpdateIntent(intent: Intent?) {
        if (intent?.action != ACTION_SHOW_APP_UPDATE) return
        val application = application as? YtDropperApplication ?: return
        application.applicationScope.launch {
            application.container.updateManager.checkAppUpdate(manual = true)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
        handleUpdateIntent(intent)
    }

    /** 共有シートや URL の「アプリで開く」から起動されたときに URL を取り込む */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return

        val urls = extractUrls(text)
        if (urls.isNotEmpty()) {
            sharedUrls.value = urls
        }
    }

    companion object {
        const val ACTION_SHOW_APP_UPDATE = "com.taichioikawa.ytdropperandroid.action.SHOW_APP_UPDATE"
    }
}

@Composable
private fun RequestNotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    var requested by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {},
    )

    LaunchedEffect(Unit) {
        if (!requested) {
            requested = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
