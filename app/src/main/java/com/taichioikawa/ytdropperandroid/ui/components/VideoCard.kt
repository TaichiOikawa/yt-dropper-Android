package com.taichioikawa.ytdropperandroid.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.taichioikawa.ytdropperandroid.core.model.DownloadFormat
import com.taichioikawa.ytdropperandroid.core.model.VideoItem
import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import com.taichioikawa.ytdropperandroid.data.db.DownloadStatus
import com.taichioikawa.ytdropperandroid.download.DownloadProgress
import com.taichioikawa.ytdropperandroid.download.DownloadStage
import com.taichioikawa.ytdropperandroid.ui.theme.MonoLabel
import com.taichioikawa.ytdropperandroid.ui.theme.MonoSmall
import com.taichioikawa.ytdropperandroid.util.formatDuration
import com.taichioikawa.ytdropperandroid.util.formatFileSizeBytes
import com.taichioikawa.ytdropperandroid.util.formatFileSizeKb
import kotlin.math.roundToInt

/**
 * 1 本の動画を表すカード。yt-dropper の `VideoCard.tsx` を Compose に移植したもの。
 */
@Composable
fun VideoCard(
    video: VideoItem,
    format: DownloadFormat,
    selectedFormatId: String?,
    job: DownloadJob?,
    progress: DownloadProgress?,
    onSelectFormat: (String) -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val activeFormat = video.formats.firstOrNull { it.id == selectedFormatId }
        ?: video.formats.firstOrNull()

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AsyncImage(
                    model = video.thumbnail.ifBlank { null },
                    contentDescription = null,
                    modifier = Modifier
                        .width(120.dp)
                        .height(68.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable {
                            runCatching { uriHandler.openUri(video.url) }
                        },
                    )
                    Text(
                        text = buildSubtitle(video, format, activeFormat?.sizeKb),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when {
                job != null && job.status == DownloadStatus.DOWNLOADING ||
                    job != null && job.status == DownloadStatus.QUEUED -> {
                    DownloadingRow(job = job, progress = progress, onCancel = onCancel)
                }

                job != null && job.status == DownloadStatus.DONE -> {
                    SavedRow(job = job, onOpen = onOpen)
                }

                else -> {
                    if (job != null && job.status == DownloadStatus.ERROR && job.error != null) {
                        Text(
                            text = job.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (format == DownloadFormat.MP4 && video.formats.isNotEmpty()) {
                        QualityChips(
                            video = video,
                            selectedFormatId = activeFormat?.id,
                            onSelectFormat = onSelectFormat,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(onClick = onDownload) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(text = "  DOWNLOAD", style = MonoLabel)
                        }
                        if (job != null && job.status.isFinished && job.status != DownloadStatus.DONE) {
                            OutlinedButton(onClick = onRetry) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(text = "  RETRY", style = MonoLabel)
                            }
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(buildCommand(video, format, activeFormat?.id)))
                            },
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "yt-dlp コマンドをコピー")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QualityChips(
    video: VideoItem,
    selectedFormatId: String?,
    onSelectFormat: (String) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        video.formats.forEach { option ->
            val isSelected = option.id == selectedFormatId
            val shape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .clip(shape)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        shape = shape,
                    )
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                    )
                    .clickable { onSelectFormat(option.id) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = option.label,
                    style = MonoSmall,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun DownloadingRow(job: DownloadJob, progress: DownloadProgress?, onCancel: () -> Unit) {
    val queued = job.status == DownloadStatus.QUEUED
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (queued) "QUEUED..." else (progress?.stage ?: DownloadStage.DOWNLOADING).label,
                style = MonoLabel,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${job.progress.roundToInt()}%",
                style = MonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onCancel, modifier = Modifier.padding(start = 8.dp)) {
                Text(text = "STOP", style = MonoLabel)
            }
        }
        DownloadSteps(progress = progress.takeUnless { queued })
    }
}

@Composable
private fun SavedRow(job: DownloadJob, onOpen: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onOpen) {
            Text(text = "SAVED", style = MonoLabel)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = job.fileName.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatFileSizeBytes(job.fileSizeBytes),
                style = MonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun buildSubtitle(video: VideoItem, format: DownloadFormat, sizeKb: Double?): String {
    val size = when (format) {
        DownloadFormat.MP3 -> formatFileSizeKb(video.audioSizeKb)
        DownloadFormat.MP4 -> formatFileSizeKb(sizeKb)
    }
    return listOf(video.uploader.ifBlank { "不明" }, size, formatDuration(video.durationSeconds))
        .joinToString("・")
}

/** yt-dropper の CMD ボタンと同じ内容をクリップボードにコピーする */
private fun buildCommand(video: VideoItem, format: DownloadFormat, formatId: String?): String =
    when (format) {
        DownloadFormat.MP3 ->
            """yt-dlp -x --audio-format mp3 -S acodec:aac "${video.url}""""

        DownloadFormat.MP4 -> {
            val selector = formatId?.takeIf { it.isNotBlank() } ?: "bestvideo"
            """yt-dlp -f $selector+bestaudio/best --merge-output-format mp4 -S acodec:aac "${video.url}""""
        }
    }
