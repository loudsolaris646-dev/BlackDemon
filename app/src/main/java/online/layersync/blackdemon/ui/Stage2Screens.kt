package online.layersync.blackdemon.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

enum class ServerTab(val label: String) {
    AUTO("Авто"),
    FAVORITES("Избранные"),
    ALL("Все")
}

data class ServerItem(
    val id: String,
    val country: String,
    val city: String,
    val flag: String,
    val pingMs: Int?,
    val loadPercent: Int,
    val isFavorite: Boolean = false,
    val isLastSuccessful: Boolean = false
)

@Composable
fun ServerBrowserScreen(
    servers: List<ServerItem>,
    selectedTab: ServerTab,
    query: String,
    selectedServerId: String?,
    onTabChange: (ServerTab) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectServer: (ServerItem) -> Unit,
    onToggleFavorite: (ServerItem) -> Unit,
    onRefreshPing: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visibleServers = servers.filter { server ->
        val matchesQuery = query.isBlank() ||
            server.country.contains(query, ignoreCase = true) ||
            server.city.contains(query, ignoreCase = true)
        val matchesTab = when (selectedTab) {
            ServerTab.AUTO -> server.id == selectedServerId || server.isLastSuccessful
            ServerTab.FAVORITES -> server.isFavorite
            ServerTab.ALL -> true
        }
        matchesQuery && matchesTab
    }.sortedWith(compareBy(nullsLast()) { it.pingMs })

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "СЕРВЕРЫ",
                color = BD.red,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Выберите узел",
                color = BD.text,
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Чем ниже пинг, тем быстрее отклик.",
                color = BD.muted,
                fontSize = 13.sp
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Страна или город") },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, null, tint = BD.muted, modifier = Modifier.size(20.dp))
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = BD.text,
                    unfocusedTextColor = BD.text,
                    focusedContainerColor = BD.card,
                    unfocusedContainerColor = BD.card,
                    focusedBorderColor = BD.red,
                    unfocusedBorderColor = BD.line,
                    cursorColor = BD.red,
                    focusedPlaceholderColor = BD.muted,
                    unfocusedPlaceholderColor = BD.muted
                )
            )
        }

        item {
            TabRow(
                selectedTabIndex = selectedTab.ordinal,
                containerColor = Color.Transparent,
                contentColor = BD.red,
                divider = {}
            ) {
                ServerTab.entries.forEach { tab ->
                    Tab(
                        selected = tab == selectedTab,
                        onClick = { onTabChange(tab) },
                        text = {
                            Text(
                                tab.label,
                                fontSize = 12.sp,
                                fontWeight = if (tab == selectedTab) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    )
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Доступно: ${visibleServers.size}",
                    color = BD.muted,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = onRefreshPing,
                    shape = RoundedCornerShape(10.dp),
                    color = BD.card,
                    border = BorderStroke(1.dp, BD.line)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Refresh, null, tint = BD.red, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Замерить пинг", color = BD.text, fontSize = 11.sp)
                    }
                }
            }
        }

        if (visibleServers.isEmpty()) {
            item {
                EmptyServers(query = query, tab = selectedTab)
            }
        } else {
            items(visibleServers, key = { it.id }) { server ->
                ServerRow(
                    server = server,
                    isSelected = server.id == selectedServerId,
                    onClick = { onSelectServer(server) },
                    onToggleFavorite = { onToggleFavorite(server) }
                )
            }
        }
    }
}

@Composable
private fun ServerRow(
    server: ServerItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) BD.red.copy(alpha = 0.08f) else BD.card,
        border = BorderStroke(1.dp, if (isSelected) BD.red.copy(alpha = 0.5f) else BD.line)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(server.flag, fontSize = 24.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        server.country,
                        color = BD.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (server.isLastSuccessful) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Rounded.CheckCircle, null, tint = BD.green, modifier = Modifier.size(13.dp))
                    }
                }
                Text(
                    server.city,
                    color = BD.muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = server.pingMs?.let { "$it мс" } ?: "—",
                    color = pingColor(server.pingMs),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Загрузка ${server.loadPercent}%",
                    color = BD.muted,
                    fontSize = 9.sp
                )
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = if (server.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (server.isFavorite) "Убрать из избранного" else "Добавить в избранное",
                    tint = if (server.isFavorite) BD.red else BD.muted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyServers(query: String, tab: ServerTab) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = BD.card,
        border = BorderStroke(1.dp, BD.line)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (query.isNotBlank()) "Ничего не найдено" else "Список пока пуст",
                color = BD.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = when {
                    query.isNotBlank() -> "Попробуйте другое название страны или города."
                    tab == ServerTab.FAVORITES -> "Добавьте серверы в избранное звёздочкой."
                    else -> "Обновите список серверов или проверьте подписку."
                },
                color = BD.muted,
                fontSize = 11.sp
            )
        }
    }
}

enum class SubscriptionStatus {
    ACTIVE,
    EXPIRING,
    EXPIRED
}

data class SubscriptionInfo(
    val planName: String,
    val status: SubscriptionStatus,
    val daysLeft: Int,
    val trafficUsedGb: Float,
    val trafficLimitGb: Float,
    val devicesUsed: Int,
    val devicesLimit: Int,
    val expiresAt: String
)

@Composable
fun SubscriptionCard(
    subscription: SubscriptionInfo,
    onCopyLink: () -> Unit,
    onShowQr: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = subscription.status.color()
    val trafficFraction = if (subscription.trafficLimitGb > 0f) {
        (subscription.trafficUsedGb / subscription.trafficLimitGb).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = BD.card,
        border = BorderStroke(1.dp, if (subscription.status == SubscriptionStatus.EXPIRED) statusColor.copy(alpha = 0.4f) else BD.line)
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        subscription.planName,
                        color = BD.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Действует до ${subscription.expiresAt}",
                        color = BD.muted,
                        fontSize = 11.sp
                    )
                }
                StatusPill(subscription.status, statusColor)
            }

            Spacer(Modifier.height(18.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DataUsage, null, tint = BD.muted, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Трафик", color = BD.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text(
                    text = "${formatGb(subscription.trafficUsedGb)} / ${formatGb(subscription.trafficLimitGb)} ГБ",
                    color = BD.text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { trafficFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = if (trafficFraction > 0.9f) BD.red else BD.red.copy(alpha = 0.8f),
                trackColor = BD.line,
                drawStopIndicator = {}
            )

            Spacer(Modifier.height(16.dp))

            Row {
                InfoTile(
                    icon = { Icon(Icons.Rounded.Devices, null, tint = BD.muted, modifier = Modifier.size(15.dp)) },
                    title = "Устройства",
                    value = "${subscription.devicesUsed} из ${subscription.devicesLimit}",
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                InfoTile(
                    icon = { Icon(Icons.Rounded.CalendarMonth, null, tint = BD.muted, modifier = Modifier.size(15.dp)) },
                    title = "Осталось",
                    value = if (subscription.daysLeft > 0) "${subscription.daysLeft} дн." else "0 дн.",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryAction(
                    label = "Ссылка",
                    icon = Icons.Rounded.ContentCopy,
                    onClick = onCopyLink,
                    modifier = Modifier.weight(1f)
                )
                SecondaryAction(
                    label = "QR-код",
                    icon = Icons.Rounded.QrCode2,
                    onClick = onShowQr,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = onManage,
                    shape = RoundedCornerShape(12.dp),
                    color = BD.red,
                    modifier = Modifier.weight(1.1f)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Управлять",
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

@Composable
private fun StatusPill(status: SubscriptionStatus, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = when (status) {
                    SubscriptionStatus.ACTIVE -> Icons.Rounded.CheckCircle
                    SubscriptionStatus.EXPIRING -> Icons.Rounded.WarningAmber
                    SubscriptionStatus.EXPIRED -> Icons.Rounded.ErrorOutline
                },
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = when (status) {
                    SubscriptionStatus.ACTIVE -> "Активна"
                    SubscriptionStatus.EXPIRING -> "Истекает"
                    SubscriptionStatus.EXPIRED -> "Просрочена"
                },
                color = color,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun InfoTile(
    icon: @Composable () -> Unit,
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = BD.bg.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, BD.line)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(Modifier.width(5.dp))
                Text(title, color = BD.muted, fontSize = 10.sp)
            }
            Spacer(Modifier.height(5.dp))
            Text(value, color = BD.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SecondaryAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = BD.bg.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, BD.line)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 11.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = BD.muted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, color = BD.text, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private fun SubscriptionStatus.color(): Color = when (this) {
    SubscriptionStatus.ACTIVE -> BD.green
    SubscriptionStatus.EXPIRING -> BD.amber
    SubscriptionStatus.EXPIRED -> BD.red
}

private fun pingColor(pingMs: Int?): Color = when {
    pingMs == null -> BD.muted
    pingMs <= 60 -> BD.green
    pingMs <= 120 -> BD.amber
    else -> BD.red
}

private fun formatGb(value: Float): String =
    String.format(Locale.US, "%.1f", value).removeSuffix(".0")
