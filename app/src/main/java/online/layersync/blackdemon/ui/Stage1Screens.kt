package online.layersync.blackdemon.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class RoutingMode(
    val title: String,
    val description: String,
    val detail: String
) {
    ALL_TRAFFIC(
        title = "Весь трафик",
        description = "Все приложения идут через VPN",
        detail = "Максимальная приватность. Российские сайты тоже проходят через туннель."
    ),
    ONLY_SELECTED(
        title = "Только выбранные",
        description = "VPN включается для отмеченных приложений",
        detail = "Остальные приложения работают напрямую, без VPN."
    ),
    ALL_EXCEPT_SELECTED(
        title = "Кроме выбранных",
        description = "VPN для всех, кроме отмеченных приложений",
        detail = "Удобно для банковских приложений и сервисов, которые не любят VPN."
    )
}

@Composable
fun RoutingScreen(
    selected: RoutingMode,
    selectedApps: Int,
    russianBypass: Boolean,
    onSelect: (RoutingMode) -> Unit,
    onEditApps: () -> Unit,
    onToggleRussianBypass: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "МАРШРУТИЗАЦИЯ",
                color = BD.red,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Куда идёт трафик",
                color = BD.text,
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Выберите, какие приложения должны использовать VPN.",
                color = BD.muted,
                fontSize = 13.sp
            )
        }

        items(RoutingMode.entries.size) { index ->
            val mode = RoutingMode.entries[index]
            RoutingModeCard(
                mode = mode,
                isSelected = mode == selected,
                onClick = { onSelect(mode) }
            )
        }

        item {
            Surface(
                onClick = onEditApps,
                shape = RoundedCornerShape(20.dp),
                color = BD.card,
                border = BorderStroke(1.dp, BD.line)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .background(BD.red.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Apps, null, tint = BD.red, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Приложения", color = BD.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = if (selectedApps == 0) "Ничего не выбрано" else "Выбрано: $selectedApps",
                            color = BD.muted,
                            fontSize = 12.sp
                        )
                    }
                    Text("Изменить", color = BD.red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = BD.card,
                border = BorderStroke(1.dp, BD.line)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .background(BD.green.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Language, null, tint = BD.green, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Обход российских сайтов", color = BD.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("Открывать напрямую, минуя VPN", color = BD.muted, fontSize = 12.sp)
                    }
                    androidx.compose.material3.Switch(
                        checked = russianBypass,
                        onCheckedChange = onToggleRussianBypass
                    )
                }
            }
        }
    }
}

@Composable
private fun RoutingModeCard(
    mode: RoutingMode,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val accent = if (isSelected) BD.red else BD.muted
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (isSelected) BD.red.copy(alpha = 0.08f) else BD.card,
        border = BorderStroke(1.dp, if (isSelected) BD.red.copy(alpha = 0.55f) else BD.line)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(accent.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = mode.icon(),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(mode.title, color = BD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(mode.description, color = BD.muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Text(mode.detail, color = BD.muted.copy(alpha = 0.72f), fontSize = 11.sp)
            }
            if (isSelected) {
                Icon(Icons.Rounded.CheckCircle, null, tint = BD.red, modifier = Modifier.size(22.dp))
            }
        }
    }
}

private fun RoutingMode.icon(): ImageVector = when (this) {
    RoutingMode.ALL_TRAFFIC -> Icons.Rounded.Public
    RoutingMode.ONLY_SELECTED -> Icons.Rounded.Apps
    RoutingMode.ALL_EXCEPT_SELECTED -> Icons.Rounded.SwapVert
}

@Composable
fun ConnectionSummary(
    duration: String,
    ip: String,
    traffic: String,
    ping: Int?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = BD.card,
        border = BorderStroke(1.dp, BD.line)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SummaryMetric("ВРЕМЯ", duration, Modifier.weight(1f))
            VerticalDivider()
            SummaryMetric("IP-АДРЕС", ip, Modifier.weight(1.4f))
            VerticalDivider()
            SummaryMetric("ТРАФИК", traffic, Modifier.weight(1f))
            if (ping != null) {
                VerticalDivider()
                SummaryMetric("ПИНГ", "$ping мс", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = BD.muted, fontSize = 9.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            color = BD.text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun VerticalDivider() {
    Box(
        Modifier
            .height(28.dp)
            .width(1.dp)
            .background(BD.line)
    )
}

@Composable
fun ConnectionErrorCard(
    title: String,
    reason: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = BD.red.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, BD.red.copy(alpha = 0.35f))
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ErrorOutline, null, tint = BD.red, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, color = BD.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
            Text(reason, color = BD.muted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            Surface(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                color = BD.red
            ) {
                Text(
                    actionLabel,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
