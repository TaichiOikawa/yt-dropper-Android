package com.taichioikawa.ytdropperandroid.ui.settings

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.taichioikawa.ytdropperandroid.BuildConfig
import com.taichioikawa.ytdropperandroid.core.model.DownloadFormat
import com.taichioikawa.ytdropperandroid.data.AppSettings
import com.taichioikawa.ytdropperandroid.data.SaveLocation
import com.taichioikawa.ytdropperandroid.data.YtDlpUpdateChannel
import com.taichioikawa.ytdropperandroid.update.UpdateManager
import com.taichioikawa.ytdropperandroid.util.formatFileSizeBytes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val cookies by viewModel.cookiesState.collectAsStateWithLifecycle()
    val ytDlpUpdateState by viewModel.ytDlpUpdateState.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    val pickCookies = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let(viewModel::importCookies) },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "設定") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SettingsSection(title = "ダウンロード") {
                Text(text = "既定のフォーマット", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DownloadFormat.entries.forEach { format ->
                        FilterChip(
                            selected = settings.defaultFormat == format,
                            onClick = { viewModel.setDefaultFormat(format) },
                            label = { Text(text = format.name) },
                        )
                    }
                }

                Text(
                    text = "同時ダウンロード数: ${settings.maxConcurrentDownloads}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..AppSettings.MAX_CONCURRENCY).forEach { value ->
                        FilterChip(
                            selected = settings.maxConcurrentDownloads == value,
                            onClick = { viewModel.setMaxConcurrentDownloads(value) },
                            label = { Text(text = value.toString()) },
                        )
                    }
                }
            }

            SettingsSection(title = "保存先") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.saveLocation == SaveLocation.MEDIA,
                        onClick = { viewModel.setSaveLocation(SaveLocation.MEDIA) },
                        label = { Text(text = "Movies / Music") },
                    )
                    FilterChip(
                        selected = settings.saveLocation == SaveLocation.DOWNLOADS,
                        onClick = { viewModel.setSaveLocation(SaveLocation.DOWNLOADS) },
                        label = { Text(text = "Download") },
                    )
                }

                SubDirectoryField(
                    value = settings.saveSubDirectory,
                    onCommit = viewModel::setSaveSubDirectory,
                )
            }

            SettingsSection(title = "cookies.txt") {
                Text(
                    text = if (cookies.exists) {
                        "登録済み (${formatFileSizeBytes(cookies.sizeBytes)})"
                    } else {
                        "未登録"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "年齢制限やメンバー限定の動画を取得する場合に、ブラウザから書き出した " +
                        "Netscape 形式の cookies.txt を登録してください。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickCookies.launch(arrayOf("text/plain", "text/*", "*/*")) }) {
                        Text(text = "ファイルを選択")
                    }
                    OutlinedButton(
                        onClick = { viewModel.importCookiesFromText(readClipboardText(context)) },
                    ) {
                        Text(text = "貼り付け")
                    }
                    if (cookies.exists) {
                        OutlinedButton(onClick = viewModel::deleteCookies) {
                            Text(text = "削除")
                        }
                    }
                }

                SettingsSwitch(
                    label = "cookies.txt を使用する",
                    checked = settings.useCookies,
                    onCheckedChange = viewModel::setUseCookies,
                )
            }

            SettingsSection(title = "yt-dlp オプション") {
                SettingsSwitch(
                    label = "サムネイルを埋め込む",
                    checked = settings.embedThumbnail,
                    onCheckedChange = viewModel::setEmbedThumbnail,
                )
                SettingsSwitch(
                    label = "字幕を埋め込む (MP4・ja/en)",
                    checked = settings.writeSubtitles,
                    onCheckedChange = viewModel::setWriteSubtitles,
                )
                CustomArgumentsField(
                    value = settings.customArguments,
                    onCommit = viewModel::setCustomArguments,
                )
            }

            SettingsSection(title = "自動更新") {
                SettingsSwitch(
                    label = "yt-dlp を自動更新する (1 日 1 回)",
                    checked = settings.autoUpdateYtDlp,
                    onCheckedChange = viewModel::setAutoUpdateYtDlp,
                )
                Text(text = "更新チャンネル", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    YtDlpUpdateChannel.entries.forEach { channel ->
                        FilterChip(
                            selected = settings.ytDlpUpdateChannel == channel,
                            onClick = { viewModel.setYtDlpUpdateChannel(channel) },
                            label = { Text(text = channel.label) },
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = viewModel::updateYtDlpNow,
                        enabled = ytDlpUpdateState !is UpdateManager.YtDlpUpdateState.Updating,
                    ) {
                        Text(text = "yt-dlp を今すぐ更新")
                    }
                    if (ytDlpUpdateState is UpdateManager.YtDlpUpdateState.Updating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
                Text(
                    text = "最終更新: ${formatUpdateTimestamp(settings.lastYtDlpUpdateAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                SettingsSwitch(
                    label = "アプリの更新を自動で確認する",
                    checked = settings.autoCheckAppUpdate,
                    onCheckedChange = viewModel::setAutoCheckAppUpdate,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = viewModel::checkAppUpdateNow,
                        enabled = appUpdateState !is UpdateManager.AppUpdateState.Checking,
                    ) {
                        Text(text = "アプリの更新を確認")
                    }
                    if (appUpdateState is UpdateManager.AppUpdateState.Checking) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
                Text(
                    text = "最終確認: ${formatUpdateTimestamp(settings.lastAppUpdateCheckAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SettingsSection(title = "情報") {
                Text(
                    text = "アプリのバージョン: ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "yt-dlp のバージョン: ${viewModel.ytDlpVersion ?: "未取得"}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        content()
        HorizontalDivider()
    }
}

@Composable
private fun SettingsSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SubDirectoryField(value: String, onCommit: (String) -> Unit) {
    var draft by rememberSaveable(value) { mutableStateOf(value) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text(text = "保存先のフォルダ名") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (draft != value) {
            Button(onClick = { onCommit(draft) }) {
                Text(text = "保存")
            }
        }
    }
}

@Composable
private fun CustomArgumentsField(value: String, onCommit: (String) -> Unit) {
    var draft by rememberSaveable(value) { mutableStateOf(value) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text(text = "追加の yt-dlp 引数") },
            placeholder = { Text(text = "--limit-rate 2M") },
            modifier = Modifier.fillMaxWidth(),
        )
        if (draft != value) {
            Button(onClick = { onCommit(draft) }) {
                Text(text = "保存")
            }
        }
    }
}

private fun formatUpdateTimestamp(millis: Long): String =
    if (millis <= 0L) {
        "まだありません"
    } else {
        java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(millis))
    }

private fun readClipboardText(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}
