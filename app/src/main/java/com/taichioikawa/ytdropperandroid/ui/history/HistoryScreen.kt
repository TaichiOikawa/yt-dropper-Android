package com.taichioikawa.ytdropperandroid.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import com.taichioikawa.ytdropperandroid.data.db.DownloadStatus
import com.taichioikawa.ytdropperandroid.download.DownloadProgress
import com.taichioikawa.ytdropperandroid.download.DownloadStage
import com.taichioikawa.ytdropperandroid.download.SavedFileActions
import com.taichioikawa.ytdropperandroid.ui.components.DownloadSteps
import com.taichioikawa.ytdropperandroid.ui.theme.MonoSmall
import com.taichioikawa.ytdropperandroid.util.formatFileSizeBytes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    viewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.Factory),
) {
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val liveProgress by viewModel.liveProgress.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "ダウンロード履歴") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::clearFinished) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "完了済みを削除")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(HistoryFilter.entries.toList()) { entry ->
                    FilterChip(
                        selected = entry == filter,
                        onClick = { viewModel.setFilter(entry) },
                        label = { Text(text = entry.label) },
                    )
                }
            }

            if (jobs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "履歴はまだありません",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items = jobs, key = { it.id }) { job ->
                        HistoryCard(
                            job = job,
                            progress = liveProgress[job.id],
                            onOpen = {
                                if (!SavedFileActions.open(context, job)) {
                                    viewModel.notify("ファイルを開けませんでした")
                                }
                            },
                            onShare = {
                                if (!SavedFileActions.share(context, job)) {
                                    viewModel.notify("ファイルを共有できませんでした")
                                }
                            },
                            onRetry = { viewModel.retry(job.id) },
                            onCancel = { viewModel.cancel(job.id) },
                            onDelete = { viewModel.delete(job.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(
    job: DownloadJob,
    progress: DownloadProgress?,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AsyncImage(
                    model = job.thumbnail.ifBlank { null },
                    contentDescription = null,
                    modifier = Modifier
                        .width(96.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(
                            job.format.name,
                            job.formatLabel,
                            formatFileSizeBytes(job.fileSizeBytes).takeIf { it != "N/A" },
                            formatTimestamp(job.createdAt),
                        ).joinToString("・"),
                        style = MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusBadge(status = job.status)
            }

            if (job.status.isActive) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (job.status == DownloadStatus.QUEUED) {
                            "QUEUED..."
                        } else {
                            (progress?.stage ?: DownloadStage.DOWNLOADING).label
                        },
                        style = MonoSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${job.progress.roundToInt()}%",
                        style = MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DownloadSteps(
                    progress = progress.takeIf { job.status == DownloadStatus.DOWNLOADING },
                )
            }

            val errorMessage = job.error
            if (job.status != DownloadStatus.DONE && !errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (job.status == DownloadStatus.DONE) {
                    IconButton(onClick = onOpen) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = "開く", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Filled.Share, contentDescription = "共有", modifier = Modifier.size(20.dp))
                    }
                }
                if (job.status.isActive) {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Filled.Stop, contentDescription = "中断", modifier = Modifier.size(20.dp))
                    }
                } else {
                    IconButton(onClick = onRetry) {
                        Icon(Icons.Filled.Refresh, contentDescription = "再ダウンロード", modifier = Modifier.size(20.dp))
                    }
                }
                Box(modifier = Modifier.weight(1f))
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "履歴から削除", modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: DownloadStatus) {
    val (label, color) = when (status) {
        DownloadStatus.QUEUED -> "待機中" to MaterialTheme.colorScheme.onSurfaceVariant
        DownloadStatus.DOWNLOADING -> "取得中" to MaterialTheme.colorScheme.primary
        DownloadStatus.DONE -> "完了" to MaterialTheme.colorScheme.primary
        DownloadStatus.ERROR -> "失敗" to MaterialTheme.colorScheme.error
        DownloadStatus.CANCELED -> "中断" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = label,
        style = MonoSmall,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.1f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

private fun formatTimestamp(millis: Long): String =
    SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(millis))
