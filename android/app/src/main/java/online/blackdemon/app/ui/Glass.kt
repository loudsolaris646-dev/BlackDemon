package online.blackdemon.app.ui

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material.icons.outlined.Diamond
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Liquid Glass для BlackDemon: полупрозрачные «стеклянные» поверхности с бликом по краю
 * поверх тёмного фона с мягкими красными свечениями.
 */

private val GlassFill = Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x0DFFFFFF)))
private val GlassFillStrong = Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)))
private val GlassEdge = Brush.linearGradient(
    listOf(Color(0x66FFFFFF), Color(0x14FFFFFF), Color(0x0AFFFFFF), Color(0x33FFFFFF)),
    start = Offset.Zero, end = Offset.Infinite,
)

/** Стеклянная поверхность: заливка + светлый блик по краю. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(22.dp), strong: Boolean = false): Modifier =
    this.clip(shape).background(if (strong) GlassFillStrong else GlassFill, shape).border(1.dp, GlassEdge, shape)

/** Фон приложения: глубокий чёрный с красным и оранжевым свечением — на нём «стекло» видно. */
@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(BDColors.Bg).drawBehind {
            drawCircle(
                Brush.radialGradient(listOf(Color(0x55E5193C), Color.Transparent), center = Offset(size.width * 0.15f, size.height * 0.08f), radius = size.width * 0.9f),
                radius = size.width * 0.9f, center = Offset(size.width * 0.15f, size.height * 0.08f),
            )
            drawCircle(
                Brush.radialGradient(listOf(Color(0x33FF5A36), Color.Transparent), center = Offset(size.width * 0.95f, size.height * 0.55f), radius = size.width * 0.8f),
                radius = size.width * 0.8f, center = Offset(size.width * 0.95f, size.height * 0.55f),
            )
            drawCircle(
                Brush.radialGradient(listOf(Color(0x2A7A0E2A), Color.Transparent), center = Offset(size.width * 0.2f, size.height * 0.98f), radius = size.width * 0.9f),
                radius = size.width * 0.9f, center = Offset(size.width * 0.2f, size.height * 0.98f),
            )
        },
    ) { content() }
}

data class NavTab(val screen: Screen, val title: String, val icon: ImageVector)

val NAV_TABS = listOf(
    NavTab(Screen.HOME, "Главная", Icons.Outlined.Shield),
    NavTab(Screen.PLANS, "Тарифы", Icons.Outlined.Diamond),
    NavTab(Screen.ACCOUNT, "Кабинет", Icons.Outlined.AccountCircle),
    NavTab(Screen.SETTINGS, "Настройки", Icons.Outlined.Tune),
)

/** Компактное «плавающее» нижнее меню из стекла. */
@Composable
fun GlassNavBar(current: Screen, onSelect: (Screen) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 10.dp)) {
        Row(
            Modifier.fillMaxWidth().height(60.dp)
                .glass(RoundedCornerShape(30.dp), strong = true)
                .background(Color(0x99101014), RoundedCornerShape(30.dp))
                .padding(5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NAV_TABS.forEach { t ->
                val sel = t.screen == current
                val tint by animateColorAsState(if (sel) Color.White else BDColors.Text2, label = "tint")
                Column(
                    Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(25.dp))
                        .then(if (sel) Modifier.background(Brush.linearGradient(listOf(Color(0xCCE5193C), Color(0x99FF5A36)))) else Modifier)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(t.screen) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(t.icon, t.title, tint = tint, modifier = Modifier.size(21.dp))
                    Text(t.title, color = tint, fontSize = 10.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}
