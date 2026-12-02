package online.blackdemon.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Кнопка подключения: неоновое кольцо. Выкл — тусклое, подключение — бегущая дуга, вкл — горит и пульсирует. */
@Composable
fun PowerButton(status: String, onClick: () -> Unit) {
    val on = status == "connected"
    val busy = status == "connecting"
    val t = rememberInfiniteTransition(label = "pulse")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse), label = "p")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "s")
    val neon = BDColors.Neon
    val orange = BDColors.Orange
    Box(
        Modifier.size(250.dp).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(250.dp)) {
            val c = center
            val ring = size.minDimension * 0.36f
            val glowA = when { on -> 0.50f + 0.25f * pulse; busy -> 0.35f; else -> 0.10f }
            // ореол
            drawCircle(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(neon.copy(alpha = glowA), neon.copy(alpha = glowA * 0.25f), Color.Transparent),
                    center = c, radius = size.minDimension / 2,
                ), radius = size.minDimension / 2, center = c,
            )
            // внутренний диск — «жидкое стекло»: светлая заливка и блик сверху
            drawCircle(Color(0xCC0B0B0E), radius = ring - 6.dp.toPx(), center = c)
            drawCircle(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(Color(0x33FFFFFF), Color(0x0FFFFFFF), Color(0x08FFFFFF)),
                    startY = c.y - ring, endY = c.y + ring,
                ), radius = ring - 6.dp.toPx(), center = c,
            )
            drawCircle(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(neon.copy(alpha = if (on) 0.30f else 0.08f), Color.Transparent), center = c, radius = ring,
                ), radius = ring - 6.dp.toPx(), center = c,
            )
            val sweep = androidx.compose.ui.graphics.Brush.sweepGradient(listOf(neon, orange, neon), center = c)
            // мягкое свечение кольца (несколько проходов)
            for (k in 3 downTo 1) drawCircle(
                neon.copy(alpha = (if (on) 0.16f else 0.0f) / k), radius = ring,
                center = c, style = androidx.compose.ui.graphics.drawscope.Stroke((10 + k * 8).dp.toPx()),
            )
            if (busy) {
                drawCircle(neon.copy(alpha = 0.25f), radius = ring, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(8.dp.toPx()))
                drawArc(
                    sweep, startAngle = spin, sweepAngle = 110f, useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(c.x - ring, c.y - ring),
                    size = androidx.compose.ui.geometry.Size(ring * 2, ring * 2),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            } else {
                drawCircle(
                    if (on) sweep else androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(Color(0x99FFFFFF), Color(0x26FFFFFF), Color(0x66FFFFFF)),
                        start = androidx.compose.ui.geometry.Offset(c.x - ring, c.y - ring),
                        end = androidx.compose.ui.geometry.Offset(c.x + ring, c.y + ring),
                    ),
                    radius = ring, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(8.dp.toPx()),
                )
            }
        }
        Icon(
            Icons.Rounded.PowerSettingsNew, if (on) "Отключить" else "Подключить", Modifier.size(64.dp),
            tint = if (on) BDColors.Gold else Color(0xFFF2F2F6),
        )
    }
}

/** Логотип: маска + надпись BLACKDEMON VPN «металлом» и неоном. */
@Composable
fun Wordmark(small: Boolean = false) {
    androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(if (small) 70.dp else 104.dp).background(
                    androidx.compose.ui.graphics.Brush.radialGradient(listOf(BDColors.Neon.copy(alpha = 0.55f), Color.Transparent)),
                    CircleShape,
                )
            )
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(online.blackdemon.app.R.drawable.ic_launcher_fg), null,
                Modifier.size(if (small) 92.dp else 132.dp),
            )
        }
        Text("BlackDemon", fontSize = if (small) 26.sp else 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, color = Color.White)
        Text("VPN", fontSize = if (small) 13.sp else 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp, color = BDColors.Gold)
    }
}

/** Пинг в реальном времени: пульсирующая точка, плавная смена значения, полоски качества. */
@Composable
fun PingLive(ping: Int?, measured: Boolean = true, bars: Boolean = false) {
    if (!measured) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); return }
    if (ping == null) { Text("недоступна", color = BDColors.Text2, fontSize = 12.sp); return }
    val color = pingColor(ping)
    val t = rememberInfiniteTransition(label = "live")
    val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "a")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).alpha(a).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        AnimatedContent(ping, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "ping") {
            Text("$it мс", color = color, fontWeight = FontWeight.SemiBold)
        }
        if (bars) {
            val level = if (ping < 150) 3 else if (ping < 350) 2 else 1
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (b in 1..3) {
                    Box(Modifier.width(4.dp).height((6 + b * 4).dp).clip(RoundedCornerShape(2.dp))
                        .background(if (b <= level) color else BDColors.CardHi))
                }
            }
        }
    }
}

@Composable
fun BDCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Box(
        modifier.glass(RoundedCornerShape(22.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) { content() }
}

@Composable
fun Hint(icon: ImageVector, text: String, color: Color = BDColors.Text2) {
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color)
        Spacer(Modifier.width(12.dp))
        Text(text, color = color)
    }
}

@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).background(BDColors.Glow).clickable(onClick = onClick).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = BDColors.OnGold, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp) }
}

fun fmtBytes(b: Long): String = when {
    b < 1024L * 1024 -> "${b / 1024} КБ"
    b < 1024L * 1024 * 1024 -> "${b / 1_048_576} МБ"
    else -> "%.1f ГБ".format(b / 1_073_741_824.0)
}
