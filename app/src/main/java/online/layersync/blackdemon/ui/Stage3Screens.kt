package online.layersync.blackdemon.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.layersync.blackdemon.data.UpdateInfo
import java.util.Locale

sealed interface UpdateUiState {
    data object Hidden : UpdateUiState
    data class Available(val info: UpdateInfo) : UpdateUiState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateUiState
    data class Ready(val info: UpdateInfo) : UpdateUiState
    data class Failed(val info: UpdateInfo?, val message: String) : UpdateUiState
}

@Composable
fun UpdateCard(
    state: UpdateUiState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state is UpdateUiState.Hidden) return

    val info = when (state) {
        is UpdateUiState.Available -> state.info
        is UpdateUiState.Downloading -> state.info
        is UpdateUiState.Ready -> state.info
        is UpdateUiState.Failed -> state.info
        UpdateUiState.Hidden -> null
    }
    val accent = when (state) {
        is UpdateUiState.Failed -> BD.red
        is UpdateUiState.Ready -> BD.green
        else -> BD.red
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = accent.copy(alpha = 0.07f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (state) {
                            is UpdateUiState.Failed -> Icons.Rounded.ErrorOutline
                            is UpdateUiState.Ready -> Icons.Rounded.CheckCircle
                            else -> Icons.Rounded.SystemUpdate
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = when (state) {
                            is UpdateUiState.Failed -> "Не удалось обновить"
                            is UpdateUiState.Ready -> "Готово к установке"
                            else -> "Доступно обновление"
                        },
                        color = BD.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (info != null) {
                        Text(
                            text = "Версия ${info.versionName} · ${formatSize(info.sizeBytes)}",
                            color = BD.muted,
                            fontSize = 11.sp
                        )
                    }
                }
                if (state is UpdateUiState.Available) {
                    Surface(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Transparent
                    ) {
                        Text(
                            "Позже",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            color = BD.muted,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            if (info != null && info.changelog.isNotBlank() && state !is UpdateUiState.Ready) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = info.changelog,
                    color = BD.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    maxLines = 4
                )
            }

            if (state is UpdateUiState.Downloading) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { state.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp),
                    color = BD.red,
                    trackColor = BD.line,
                    drawStopIndicator = {}
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Загрузка ${(state.progress * 100).toInt()}%",
                    color = BD.muted,
                    fontSize = 10.sp
                )
            }

            if (state is UpdateUiState.Failed) {
                Spacer(Modifier.height(8.dp))
                Text(state.message, color = BD.muted, fontSize = 11.sp)
            }

            if (state is UpdateUiState.Available || state is UpdateUiState.Failed) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    onClick = onDownload,
                    shape = RoundedCornerShape(12.dp),
                    color = BD.red
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Download, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (state is UpdateUiState.Failed) "Повторить" else "Скачать ${formatSize(info?.sizeBytes ?: 0L)}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (state is UpdateUiState.Ready) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    onClick = onInstall,
                    shape = RoundedCornerShape(12.dp),
                    color = BD.green
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Установить",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.0f КБ", bytes / 1024f)
    else -> String.format(Locale.US, "%.1f МБ", bytes / (1024f * 1024f))
}
