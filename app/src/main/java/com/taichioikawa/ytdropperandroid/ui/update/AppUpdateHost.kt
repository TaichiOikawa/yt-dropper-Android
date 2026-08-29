package com.taichioikawa.ytdropperandroid.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.taichioikawa.ytdropperandroid.BuildConfig
import com.taichioikawa.ytdropperandroid.YtDropperApplication
import com.taichioikawa.ytdropperandroid.update.UpdateManager
import com.taichioikawa.ytdropperandroid.util.formatFileSizeBytes
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * アプリの新しいリリースが見つかったときに表示するダイアログ。
 * どの画面にいても出せるよう、ナビゲーションの上に重ねて配置する。
 */
@Composable
fun AppUpdateHost() {
    val context = LocalContext.current
    val application = context.applicationContext as? YtDropperApplication ?: return
    val manager = application.container.updateManager

    val release by manager.availableRelease.collectAsStateWithLifecycle()
    val state by manager.appUpdateState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val target = release ?: return
    val downloading = state as? UpdateManager.AppUpdateState.Downloading
    val failure = state as? UpdateManager.AppUpdateState.Failed

    AlertDialog(
        onDismissRequest = {
            if (downloading == null) manager.dismissRelease()
        },
        title = { Text(text = "アプリの新しいバージョン") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${BuildConfig.VERSION_NAME} → ${target.versionName}" +
                        if (target.apkSizeBytes > 0) " (${formatFileSizeBytes(target.apkSizeBytes)})" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (target.releaseNotes.isNotBlank()) {
                    Text(
                        text = target.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (downloading != null) {
                    Text(
                        text = "ダウンロード中… ${downloading.progress.roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LinearProgressIndicator(
                        progress = { (downloading.progress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (failure != null) {
                    Text(
                        text = failure.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { scope.launch { manager.downloadAndInstall(target) } },
                enabled = downloading == null,
            ) {
                Text(text = if (failure != null) "再試行" else "更新する")
            }
        },
        dismissButton = {
            if (downloading == null) {
                TextButton(onClick = { manager.skipRelease(target) }) {
                    Text(text = "このバージョンをスキップ")
                }
            }
        },
    )
}
