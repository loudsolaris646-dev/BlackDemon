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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Кнопка подключения v0.7: «раскалённое ядро» в стеклянном кольце.
 * Выкл — тёмное ядро и холодное стекло; подключение — пульс и бегущая огненная дуга; вкл — ядро горит, вокруг жар.
 */
@Composable
fun PowerButton(status: String, onClick: () -> Unit) {
    val on = status == "connected"
    val busy = status == "connecting"
    val t = rememberInfiniteTransition(label = "pulse")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "p")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "s")
    val ember = BDColors.Red
    val heat = when { on -> 0.85f + 0.15f * pulse; busy -> 0.35f + 0.45f * pulse; else -> 0.10f }
    Box(Modifier.size(250.dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(250.dp)) {
            val c = center
            val outer = size.minDimension / 2
            val glassR = outer * 0.79f
            val coreR = outer * 0.54f
            // жар вокруг
            drawCircle(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(ember.copy(alpha = 0.34f * heat), ember.copy(alpha = 0.08f * heat), Color.Transparent),
                    center = c, radius = outer,
                ), radius = outer, center = c,
            )
            drawCircle(ember.copy(alpha = 0.06f + 0.22f * heat), radius = outer - 1.dp.toPx(), center = c,
                style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            // стеклянное кольцо
            drawCircle(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(Color(0x24FFFFFF), Color(0x0DFFFFFF), Color(0x08FFFFFF)),
                    startY = c.y - glassR, endY = c.y + glassR,
                ), radius = glassR, center = c,
            )
            drawCircle(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(Color(0x66FFFFFF), Color(0x14FFFFFF), Color(0x33FFFFFF)),
                    start = androidx.compose.ui.geometry.Offset(c.x - glassR, c.y - glassR),
                    end = androidx.compose.ui.geometry.Offset(c.x + glassR, c.y + glassR),
                ), radius = glassR, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()),
            )
            if (busy) drawArc(
                androidx.compose.ui.graphics.Brush.sweepGradient(listOf(Color.Transparent, ember, BDColors.Orange, Color.Transparent), center = c),
                startAngle = spin, sweepAngle = 140f, useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(c.x - glassR, c.y - glassR),
                size = androidx.compose.ui.geometry.Size(glassR * 2, glassR * 2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
            // ядро
            drawCircle(
                if (on || busy) androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(Color(0xFFFF8A5C), ember, BDColors.GoldDeep),
                    center = androidx.compose.ui.geometry.Offset(c.x - coreR * 0.3f, c.y - coreR * 0.35f), radius = coreR * 1.5f,
                ) else androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(Color(0xFF3A3434), Color(0xFF1A1616)), center = c, radius = coreR,
                ),
                radius = coreR, center = c, alpha = if (busy) 0.55f + 0.45f * pulse else 1f,
            )
            // блик сверху ядра
            drawCircle(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(Color(0x59FFFFFF), Color.Transparent), startY = c.y - coreR, endY = c.y,
                ), radius = coreR, center = c,
            )
        }
        Box(
            Modifier.size(140.dp).clip(CircleShape).clickable(onClickLabel = if (on) "Отключить" else "Подключить", onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.PowerSettingsNew, if (on) "Отключить" else "Подключить", Modifier.size(54.dp),
                tint = if (on || busy) Color.White else Color(0xFFB9B1AB),
            )
        }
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
                androidx.compose.ui.res.painterResource(online.blackdemon.app.R.drawable.ic_logo), null,
                Modifier.size(if (small) 92.dp else 132.dp),
            )
        }
        Text(BrandName, fontSize = if (small) 22.sp else 28.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, color = Color.White, maxLines = 1)
        Spacer(Modifier.height(10.dp))
        Text("Ты под щитом. Рой не знает границ.", fontSize = if (small) 13.sp else 15.sp, fontWeight = FontWeight.Medium, color = BDColors.EmberSoft)
    }
}

/**
 * Единое имя бренда: BLACKDEMON HORNET одной строкой.
 * «DEMON» и «HORNET» — янтарь шершня, «BLACK» — белый; между словами — тонкий отступ, без отдельных плашек.
 */
val BrandName: androidx.compose.ui.text.AnnotatedString
    get() = androidx.compose.ui.text.buildAnnotatedString {
        append("BLACK")
        pushStyle(androidx.compose.ui.text.SpanStyle(color = BDColors.Red)); append("DEMON"); pop()
        pushStyle(androidx.compose.ui.text.SpanStyle(color = BDColors.Gold, fontWeight = FontWeight.Light)); append(" HORNET"); pop()
    }

/** Плашка HORNET: осиные полосы, скошенные края. */
@Composable
fun HornetPlate(small: Boolean = true) {
    val h = if (small) 16.dp else 26.dp
    Box(
        Modifier.height(h).clip(androidx.compose.foundation.shape.GenericShape { s, _ ->
            val c = s.height * 0.45f
            moveTo(c, 0f); lineTo(s.width, 0f); lineTo(s.width - c, s.height); lineTo(0f, s.height); close()
        }).drawBehind {
            drawRect(BDColors.Red)
            val w = 6.dp.toPx(); var x = -size.height
            while (x < size.width) {
                drawPath(androidx.compose.ui.graphics.Path().apply {
                    moveTo(x, size.height); lineTo(x + w, size.height); lineTo(x + w + size.height, 0f); lineTo(x + size.height, 0f); close()
                }, BDColors.Neon)
                x += w * 2
            }
        }.padding(horizontal = if (small) 10.dp else 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("HORNET", color = BDColors.OnGold, fontSize = if (small) 9.sp else 15.sp, fontWeight = FontWeight.Black,
            letterSpacing = if (small) 4.sp else 9.sp, maxLines = 1)
    }
}

/** Номер «круга» римскими цифрами: 1 → I, 4 → IV. */
fun roman(n: Int): String {
    var x = n; val sb = StringBuilder()
    listOf(10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I").forEach { (v, r) -> while (x >= v) { sb.append(r); x -= v } }
    return sb.toString()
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
