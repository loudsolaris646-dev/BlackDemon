package online.blackdemon.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.blackdemon.app.UiState
import online.blackdemon.app.core.groupFlag
import online.blackdemon.app.core.groupTitle

private val TSoft = Color(0xFFA9A4AA)

private fun Modifier.glassCard() = this
    .clip(RoundedCornerShape(20.dp))
    .background(Brush.verticalGradient(listOf(Color(0xB0160B0E), Color(0xC00A0607), Color(0xCC12070A))))
    .background(Brush.verticalGradient(0f to Color(0x1FFFFFFF), 0.35f to Color.Transparent, 0.7f to Color.Transparent, 1f to Color(0x33E11D2E)))
    .border(1.dp, Brush.verticalGradient(listOf(Color(0x4DFFFFFF), Color(0x22E11D2E), Color(0x99E11D2E))), RoundedCornerShape(20.dp))

/** «Трафик»: живой график скорости, трафик сессии и остаток по подписке. */
@Composable
fun TrafficScreen(s: UiState, open: (Screen) -> Unit, back: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Трафик", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
            // ── график
            Column(Modifier.fillMaxWidth().glassCard().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Legend(BDColors.Red, "Загрузка", fmtSpeed(s.speedDown), Modifier.weight(1f))
                    Legend(Color(0xFFFFB070), "Отдача", fmtSpeed(s.speedUp), Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                    val max = ((s.downHistory + s.upHistory).maxOrNull() ?: 0L).coerceAtLeast(100_000L).toFloat()
                    for (i in 1..3) drawLine(Color(0x14FFFFFF), Offset(0f, size.height * i / 4f), Offset(size.width, size.height * i / 4f), 1f)
                    series(s.upHistory, max, Color(0xFFFFB070), fill = false)
                    series(s.downHistory, max, BDColors.Red, fill = true)
                }
                Text(if (s.connected) "Последняя минута" else "Подключитесь, чтобы увидеть скорость", color = TSoft, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(10.dp))

            // ── сессия
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Скачано", fmtBytes(s.sessionDown), Modifier.weight(1f))
                Tile("Отправлено", fmtBytes(s.sessionUp), Modifier.weight(1f))
                Tile("Пик", fmtSpeed(s.downHistory.maxOrNull() ?: 0L), Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Сервер", if (s.selected.isEmpty()) "Авто" else "${groupFlag(s.selected)} ${groupTitle(s.selected)}", Modifier.weight(1f))
                Tile("Сеть", s.netProfile.label, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))

            // ── подписка
            val a = s.account
            Column(Modifier.fillMaxWidth().glassCard().padding(14.dp)) {
                Text("Трафик подписки", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                if (a == null) Text("Нет данных — войдите по ключу", color = TSoft, fontSize = 12.sp)
                else {
                    val unlimited = a.limitBytes <= 0
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(fmtBytes(a.usedBytes), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(if (unlimited) "  из ∞" else "  из ${fmtBytes(a.limitBytes)}", color = TSoft, fontSize = 13.sp, modifier = Modifier.padding(bottom = 3.dp))
                    }
                    val frac = if (unlimited) 0.08f else (a.usedBytes.toFloat() / a.limitBytes).coerceIn(0f, 1f)
                    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x1FFFFFFF))) {
                        Box(Modifier.fillMaxWidth(frac).height(8.dp).clip(RoundedCornerShape(4.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF7A0A1A), BDColors.Red, Color(0xFFFF6A7E)))))
                    }
                    Text(
                        buildString {
                            append(if (unlimited) "Безлимитный трафик" else "Осталось ${fmtBytes((a.limitBytes - a.usedBytes).coerceAtLeast(0))}")
                            a.daysLeft?.let { append(" · подписка ещё $it дн.") }
                        },
                        color = TSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFFB0102A), BDColors.Red, Color(0xFFB0102A))))
                        .clickable { open(Screen.PLANS) },
                    contentAlignment = Alignment.Center,
                ) { Text("Продлить или сменить тариф", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

private fun DrawScope.series(hist: List<Long>, max: Float, col: Color, fill: Boolean) {
    if (hist.size < 2) return
    val n = 60; val step = size.width / (n - 1); val start = n - hist.size
    val line = Path(); val area = Path()
    hist.forEachIndexed { i, v ->
        val x = (start + i) * step; val y = size.height * (1f - v / max) - 1f
        if (i == 0) { line.moveTo(x, y); area.moveTo(x, size.height); area.lineTo(x, y) } else { line.lineTo(x, y); area.lineTo(x, y) }
    }
    if (fill) {
        area.lineTo(size.width, size.height); area.close()
        drawPath(area, Brush.verticalGradient(listOf(col.copy(alpha = 0.35f), Color.Transparent)))
    }
    drawPath(line, col.copy(alpha = 0.3f), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
    drawPath(line, col, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
}

@Composable
private fun Legend(c: Color, label: String, value: String, m: Modifier) {
    Row(m, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(7.dp))
        Column {
            Text(value, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(label, color = TSoft, fontSize = 11.sp)
        }
    }
}

@Composable
private fun Tile(label: String, value: String, m: Modifier) {
    Column(m.glassCard().padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = TSoft, fontSize = 11.sp)
    }
}

