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

/** Большая кнопка подключения с пульсацией. */
@Composable
fun PowerButton(status: String, onClick: () -> Unit) {
    val on = status == "connected"
    val busy = status == "connecting"
    val t = rememberInfiniteTransition(label = "pulse")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "p")
    Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
        if (on || busy) {
            Box(
                Modifier.size(200.dp).scale(1f + 0.12f * pulse).clip(CircleShape)
                    .background(BDColors.Red.copy(alpha = 0.10f * (1f - pulse * 0.5f)))
            )
        }
        if (busy) CircularProgressIndicator(Modifier.size(196.dp), color = BDColors.Orange, strokeWidth = 3.dp)
        Box(
            Modifier.size(170.dp).clip(CircleShape)
                .then(if (on) Modifier.background(BDColors.Glow) else Modifier.background(BDColors.CardHi))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PowerSettingsNew, null, Modifier.size(72.dp), tint = if (on) Color.White else BDColors.Text2)
        }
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
        modifier.clip(RoundedCornerShape(20.dp)).background(BDColors.Card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) { content() }
}

@Composable
fun Hint(icon: ImageVector, text: String, color: Color = BDColors.Text2) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(BDColors.Card).padding(14.dp),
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
    ) { Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

fun fmtBytes(b: Long): String = when {
    b < 1024L * 1024 -> "${b / 1024} КБ"
    b < 1024L * 1024 * 1024 -> "${b / 1_048_576} МБ"
    else -> "%.1f ГБ".format(b / 1_073_741_824.0)
}
