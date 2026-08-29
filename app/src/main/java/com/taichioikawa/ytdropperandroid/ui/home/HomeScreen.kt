package com.taichioikawa.ytdropperandroid.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.taichioikawa.ytdropperandroid.core.YoutubeDlEngine
import com.taichioikawa.ytdropperandroid.download.SavedFileActions
import com.taichioikawa.ytdropperandroid.ui.components.FormatToggle
import com.taichioikawa.ytdropperandroid.ui.components.VideoCard
import com.taichioikawa.ytdropperandroid.ui.theme.MonoLabel
import com.taichioikawa.ytdropperandroid.ui.theme.MonoSmall

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    sharedUrls: List<String> = emptyList(),
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val liveProgress by viewModel.liveProgress.collectAsStateWithLifecycle()
    val initState by viewModel.initState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(sharedUrls) {
        viewModel.appendUrls(sharedUrls)
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "yt-dropper Android") },
                actions = {
                    IconButton(onClick = onOpenHistory) {
                        Icon(Icons.Filled.History, contentDescription = "履歴")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "設定")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "input") {
                InputSection(
                    state = state,
                    onInputChange = viewModel::onInputChange,
                    onFormatChange = viewModel::onFormatChange,
                    onFetch = viewModel::fetch,
                )
            }

            if (initState is YoutubeDlEngine.InitState.Failed) {
                item(key = "init-error") {
                    Text(
                        text = "yt-dlp の初期化に失敗しました。アプリを再起動してください。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            items(items = state.videos, key = { it.id }) { video ->
                val jobId = state.jobIdByVideoId[video.id]
                VideoCard(
                    video = video,
                    format = state.format,
                    selectedFormatId = state.selectedFormatIds[video.id],
                    job = jobId?.let { jobs[it] },
                    progress = jobId?.let { liveProgress[it] },
                    onSelectFormat = { viewModel.onFormatOptionSelected(video.id, it) },
                    onDownload = { viewModel.download(video) },
                    onCancel = { jobId?.let(viewModel::cancel) },
                    onRetry = { jobId?.let(viewModel::retry) },
                    onOpen = {
                        val job = jobId?.let { jobs[it] }
                        if (job == null || !SavedFileActions.open(context, job)) {
                            viewModel.notifyOpenFailed()
                        }
                    },
                )
            }

            if (state.isFetching) {
                val skeletonCount = (state.expectedCount - state.videos.size).coerceIn(1, 6)
                items(count = skeletonCount, key = { "skeleton-$it" }) {
                    VideoCardSkeleton()
                }
            }

            if (state.videos.isEmpty() && !state.isFetching) {
                item(key = "empty") {
                    EmptyPlaceholder(
                        text = when (initState) {
                            is YoutubeDlEngine.InitState.Ready ->
                                "URL を貼り付けて FETCH を押してください"

                            is YoutubeDlEngine.InitState.Failed -> ""
                            else -> "yt-dlp を初期化しています…"
                        },
                    )
                }
            }

            if (state.videos.size >= 2) {
                item(key = "download-all") {
                    Button(
                        onClick = viewModel::downloadAll,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isFetching,
                    ) {
                        Text(text = "DOWNLOAD ALL", style = MonoLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun InputSection(
    state: HomeUiState,
    onInputChange: (String) -> Unit,
    onFormatChange: (com.taichioikawa.ytdropperandroid.core.model.DownloadFormat) -> Unit,
    onFetch: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.input,
            onValueChange = onInputChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp, max = 180.dp),
            placeholder = { Text(text = "URL を 1 行ずつ貼り付け") },
            isError = state.isInputTooLong || state.inputError != null,
            supportingText = {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = state.inputError
                            ?: "プレイリスト URL は自動的に展開されます",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.inputError != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${state.input.length}/$MAX_INPUT_LENGTH",
                        style = MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FormatToggle(
                selected = state.format,
                onSelect = onFormatChange,
                enabled = !state.isFetching,
            )
            Button(
                onClick = onFetch,
                enabled = state.canFetch,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
            ) {
                if (state.isFetching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Text(text = "  Loading...", style = MonoLabel)
                } else {
                    Text(text = "FETCH", style = MonoLabel)
                }
            }
        }
    }
}

@Composable
private fun VideoCardSkeleton() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(68.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SkeletonLine(widthFraction = 0.8f)
            SkeletonLine(widthFraction = 0.5f)
            SkeletonLine(widthFraction = 0.3f)
        }
    }
}

@Composable
private fun SkeletonLine(widthFraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(12.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun EmptyPlaceholder(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}
