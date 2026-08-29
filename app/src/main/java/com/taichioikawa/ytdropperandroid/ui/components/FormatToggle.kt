package com.taichioikawa.ytdropperandroid.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.taichioikawa.ytdropperandroid.core.model.DownloadFormat
import com.taichioikawa.ytdropperandroid.ui.theme.MonoLabel

/** yt-dropper の MP4 / MP3 切り替えと同じ見た目のトグル */
@Composable
fun FormatToggle(
    selected: DownloadFormat,
    onSelect: (DownloadFormat) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
    ) {
        DownloadFormat.entries.forEach { format ->
            val isSelected = format == selected
            Text(
                text = format.name,
                style = MonoLabel,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .clip(shape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    )
                    .clickable(enabled = enabled) { onSelect(format) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}
