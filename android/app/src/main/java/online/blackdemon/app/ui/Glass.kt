package online.blackdemon.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/* Поверхности BlackDemon по брендбуку: тёмные стеклянные карточки, тонкая алая кромка, без второго акцента. */

/** Стеклянная карточка: почти-чёрная заливка и тонкая алая кромка. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(26.dp), strong: Boolean = false): Modifier =
    this.clip(shape)
        .background(androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(Color(0xFF120A0C), if (strong) Color(0xFF181013) else Color(0xFF0C0809), Color(0xFF130809))), shape)
        .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(Color(0x40E11D2E), Color(0x14E11D2E), Color(0x40E11D2E))), shape)

/** Капсула главных кнопок и активной вкладки. */
fun Modifier.liquidPill(shape: Shape = RoundedCornerShape(50)): Modifier =
    this.clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xFF4A0C18), Color(0xFF240810), Color(0xFF14070A))), shape)
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color.Transparent), endY = size.height * 0.5f))
        }
        .border(1.5.dp, Brush.verticalGradient(listOf(Color(0xFFFF6A2B), Color(0xFFE11D2E), Color(0xFFB3141F))), shape)

/** Алая дымка для всплывающих окон — как фон главного экрана, но тише. */
@Composable
fun SheetSmoke() = androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
    val w = size.width; val h = size.height
    drawRect(BDColors.Bg)
    drawCircle(Brush.radialGradient(listOf(Color(0x404A0A16), Color.Transparent), androidx.compose.ui.geometry.Offset(0f, h * 0.3f), w * 0.8f),
        w * 0.8f, androidx.compose.ui.geometry.Offset(0f, h * 0.3f))
    drawCircle(Brush.radialGradient(listOf(Color(0x334A0A16), Color.Transparent), androidx.compose.ui.geometry.Offset(w, h * 0.75f), w * 0.7f),
        w * 0.7f, androidx.compose.ui.geometry.Offset(w, h * 0.75f))
}

@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(BDColors.Bg)) { content() }
}

