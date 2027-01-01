package online.layersync.blackdemon.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import online.layersync.blackdemon.R

/** Фирменные цвета BlackDemon. */
object BD {
    val bg = Color(0xFF050405)
    val red = Color(0xFFFF2A2E)
    val deep = Color(0xFF7A1218)
    val text = Color(0xFFF2F2F7)
    val soft = Color(0xFFC9C9D2)
    val muted = Color(0xFF9A9AA6)
    val good = Color(0xFF34D399)
    val bad = Color(0xFFFB7185)
}

val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal), Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold), Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_black, FontWeight.Black),
)

object Type {
    private val base = TextStyle(fontFamily = Manrope, color = BD.text)
    val title = base.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
    val head = base.copy(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp)
    val item = base.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val body = base.copy(fontSize = 15.sp, lineHeight = 22.sp, color = BD.soft)
    val small = base.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, color = BD.muted)
    val tab = base.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun BlackDemonTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(primary = BD.red, background = BD.bg, surface = BD.bg, onSurface = BD.text, onBackground = BD.text)) {
        CompositionLocalProvider(LocalTextStyle provides Type.body, content = content)
    }
}
