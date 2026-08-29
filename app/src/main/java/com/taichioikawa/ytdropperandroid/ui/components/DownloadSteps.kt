package com.taichioikawa.ytdropperandroid.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.taichioikawa.ytdropperandroid.download.DownloadProgress
import com.taichioikawa.ytdropperandroid.download.DownloadStep
import com.taichioikawa.ytdropperandroid.download.StepState
import com.taichioikawa.ytdropperandroid.ui.theme.MonoSmall

/**
 * ダウンロード / 変換 / 保存の 3 ステップを横並びのバーで表す。
 *
 * 済んだステップは満杯、これからのステップは空。実行中のステップだけが動く。
 * 変換の進み具合は ffmpeg から割合で取れないので、そのときだけ不定のバーになる。
 *
 * [progress] が null のとき (待機中) はすべて空で表示する。
 */
@Composable
fun DownloadSteps(progress: DownloadProgress?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (step in DownloadStep.entries) {
            StepBar(
                step = step,
                state = progress?.stateOf(step) ?: StepState.PENDING,
                fill = progress?.fillOf(step) ?: 0f,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StepBar(
    step: DownloadStep,
    state: StepState,
    fill: Float?,
    modifier: Modifier = Modifier,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val labelColor = when (state) {
        StepState.ACTIVE -> activeColor
        StepState.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
        StepState.PENDING -> MaterialTheme.colorScheme.outline
    }
    val barColor = if (state == StepState.PENDING) trackColor else activeColor

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = step.label,
            style = MonoSmall,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        StepProgressBar(
            fill = fill,
            color = barColor,
            trackColor = trackColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp),
        )
    }
}

/** [fill] が null のときだけ不定のバーになる */
@Composable
private fun StepProgressBar(
    fill: Float?,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    if (fill == null) {
        LinearProgressIndicator(modifier = modifier, color = color, trackColor = trackColor)
        return
    }
    val animated by animateFloatAsState(targetValue = fill, label = "step-progress")
    LinearProgressIndicator(
        progress = { animated },
        modifier = modifier,
        color = color,
        trackColor = trackColor,
        drawStopIndicator = {},
    )
}
