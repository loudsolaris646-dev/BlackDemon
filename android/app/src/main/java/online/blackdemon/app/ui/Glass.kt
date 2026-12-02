package online.blackdemon.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Стиль BlackDemon «Gold Hive»: чёрный фон с золотыми сотами, картой мира и неоновым свечением,
 * тёмные карточки с горящей кромкой, светящееся кольцо подключения.
 */

private val CardFill = Brush.verticalGradient(listOf(Color(0xE6141418), Color(0xE60B0B0E)))
private val CardFillStrong = Brush.verticalGradient(listOf(Color(0xF21C1418), Color(0xF20E0B0D)))
private val NeonEdge = Brush.linearGradient(
    listOf(Color(0x99FFC21A), Color(0x26FF9F0A), Color(0x14FFFFFF), Color(0x66FFC21A)),
    start = Offset.Zero, end = Offset.Infinite,
)
private val NeonEdgeStrong = Brush.linearGradient(
    listOf(Color(0xFFFFD43B), Color(0x99FF9F0A), Color(0x33FFC21A), Color(0xCCFFD43B)),
    start = Offset.Zero, end = Offset.Infinite,
)

/** Карточка: тёмная заливка + неоновая кромка. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(22.dp), strong: Boolean = false): Modifier =
    this.clip(shape).background(if (strong) CardFillStrong else CardFill, shape)
        .border(if (strong) 1.4.dp else 1.dp, if (strong) NeonEdgeStrong else NeonEdge, shape)

/** Карта мира точками (64×22, равнопромежуточная проекция) — для фона. */
private val WORLD = listOf(
        "................................................................",
        "..........#####...........######..##########################....",
        "....##################...#####...##############################.",
        "...#####################..##...#################################",
        ".....##################.......#################################.",
        ".......################......###############################....",
        ".........##############.....###########################.####....",
        "..........###########.......#####..###################.....##...",
        "...........#######.........########..##############.#......#....",
        "............####..........##########...#########..###...........",
        ".............##...........############...######....##...........",
        "..............###..........###########....###......#.##.........",
        "...............######.......#########.......#.......###.........",
        "................#######......######.................#..##.......",
        "................########......#####..................####.......",
        ".................######.......####..##.............#######......",
        "..................####........###...#..............########.....",
        "..................###..........#...................#######......",
        "..................##...........................................#",
        ".................##.............................................",
        "..................#.............................................",
        "................................................................",
)

/** Светящиеся «города»: (столбец, строка) на карте. */
private val CITIES = listOf(
    33 to 4, 35 to 4, 31 to 5, 37 to 3, 40 to 5, 34 to 6, 44 to 4, 50 to 6, 54 to 7, 57 to 8, 47 to 9,
    12 to 5, 16 to 6, 10 to 4, 18 to 8, 20 to 13, 22 to 15, 33 to 11, 36 to 14, 58 to 15, 60 to 16, 45 to 11,
)

/**
 * Фон в стиле образца: чёрный, золотые соты, карта мира с огоньками городов, тёплое свечение.
 * Всё рисуется один раз и кэшируется (drawWithCache) — не тратит процессор при обновлениях экрана.
 */
@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xFF050504)).drawWithCache {
            val gold = Color(0xFFFFC21A)
            // соты
            val r = 34.dp.toPx(); val w = sqrt(3f) * r; val h = 1.5f * r
            val hexes = ArrayList<Pair<Path, Float>>()
            var row = 0; var y = -r
            while (y < size.height + r) {
                var x = if (row % 2 == 0) 0f else w / 2
                while (x < size.width + w) {
                    val p = Path()
                    for (i in 0..5) {
                        val a = Math.toRadians((60 * i - 30).toDouble())
                        val px = x + r * cos(a).toFloat(); val py = y + r * sin(a).toFloat()
                        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                    }
                    p.close()
                    val dx = (x - size.width / 2) / size.width; val dy = (y - size.height * 0.45f) / size.height
                    hexes += p to (1f - sqrt(dx * dx + dy * dy) * 1.5f).coerceIn(0.12f, 1f)
                    x += w
                }
                y += h; row++
            }
            val stroke = Stroke(1.dp.toPx())
            // карта: по ширине экрана, в верхней трети
            val cols = WORLD.first().length
            val cell = size.width * 1.15f / cols
            val ox = -size.width * 0.075f
            val oy = size.height * 0.12f
            val dot = cell * 0.22f
            onDrawBehind {
                fun glow(cx: Float, cy: Float, rad: Float, c: Color) = drawCircle(
                    Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(cx, cy), radius = rad),
                    radius = rad, center = Offset(cx, cy),
                )
                glow(size.width * 0.5f, size.height * 0.42f, size.width * 0.9f, Color(0x33FFB000))
                glow(size.width * 0.1f, size.height * 0.15f, size.width * 0.6f, Color(0x22FFC21A))
                glow(size.width * 0.95f, size.height * 0.9f, size.width * 0.7f, Color(0x1FFF9F0A))
                WORLD.forEachIndexed { ry, line ->
                    line.forEachIndexed { cx, ch ->
                        if (ch == '#') drawCircle(gold.copy(alpha = 0.16f), dot, Offset(ox + cx * cell + cell / 2, oy + ry * cell + cell / 2))
                    }
                }
                CITIES.forEach { (cx, ry) ->
                    val c = Offset(ox + cx * cell + cell / 2, oy + ry * cell + cell / 2)
                    drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = 0.55f), Color.Transparent), center = c, radius = cell * 1.6f), cell * 1.6f, c)
                    drawCircle(Color(0xFFFFF2B0), dot * 1.1f, c)
                }
                hexes.forEach { (p, k) -> drawPath(p, gold.copy(alpha = 0.085f * k), style = stroke) }
            }
        },
    ) { content() }
}

/** Шестиугольник (как значки на образце). */
val HexShape = androidx.compose.foundation.shape.GenericShape { size, _ ->
    val r = minOf(size.width, size.height) / 2
    val cx = size.width / 2; val cy = size.height / 2
    for (i in 0..5) {
        val a = Math.toRadians((60 * i - 90).toDouble())
        val x = cx + r * cos(a).toFloat(); val y = cy + r * sin(a).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

data class NavTab(val screen: Screen, val title: String, val icon: ImageVector)

val NAV_TABS = listOf(
    NavTab(Screen.HOME, "Главная", Icons.Rounded.Home),
    NavTab(Screen.PLANS, "Премиум", Icons.Rounded.WorkspacePremium),
    NavTab(Screen.ACCOUNT, "Кабинет", Icons.Outlined.AccountCircle),
    NavTab(Screen.SETTINGS, "Настройки", Icons.Outlined.Settings),
)

/** Нижнее меню: тёмная панель с неоновой кромкой, активная вкладка светится. */
@Composable
fun GlassNavBar(current: Screen, onSelect: (Screen) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().height(62.dp).glass(RoundedCornerShape(24.dp)).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NAV_TABS.forEach { t ->
                val sel = t.screen == current
                val tint by animateColorAsState(if (sel) BDColors.Neon else BDColors.Text2, label = "tint")
                Column(
                    Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(18.dp))
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(t.screen) }
                        .drawBehind {
                            if (sel) drawCircle(
                                Brush.radialGradient(listOf(Color(0x55FFC21A), Color.Transparent), center = Offset(size.width / 2, size.height * 0.35f), radius = size.width * 0.55f),
                                radius = size.width * 0.55f, center = Offset(size.width / 2, size.height * 0.35f),
                            )
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(t.icon, t.title, tint = tint, modifier = Modifier.size(23.dp))
                    Text(t.title, color = tint, fontSize = 10.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

/** Мини-график скорости. */
@Composable
fun Sparkline(values: List<Long>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat()
        val step = size.width / (values.size - 1)
        val line = Path()
        values.forEachIndexed { i, v ->
            val x = i * step; val y = size.height - (v / max) * size.height * 0.9f
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        val fill = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, color, style = Stroke(2.dp.toPx()))
    }
}
