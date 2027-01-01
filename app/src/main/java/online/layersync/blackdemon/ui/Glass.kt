package online.layersync.blackdemon.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize

/** Слой, который видно сквозь стекло. */
@Stable
class Backdrop(val layer: GraphicsLayer) { var at by mutableStateOf(Offset.Zero) }

@Composable
fun rememberBackdrop(): Backdrop { val l = rememberGraphicsLayer(); return remember(l) { Backdrop(l) } }

/** Фон под содержимым экрана: его преломляют кнопки внутри экрана. */
val LocalAurora = staticCompositionLocalOf<Backdrop?> { null }
/** Фон вместе с содержимым: его преломляют панель вкладок и листы. */
val LocalScreen = staticCompositionLocalOf<Backdrop?> { null }

fun Modifier.backdropSource(b: Backdrop): Modifier = this
    .onGloballyPositioned { b.at = it.positionInRoot() }
    .drawWithContent { b.layer.record { this@drawWithContent.drawContent() }; drawLayer(b.layer) }

/**
 * Жидкое стекло: размытие фона, преломление и разложение цвета у кромки, блик сверху.
 * Android 13+: полный эффект. Android 12: размытие. Ниже: плотная полупрозрачная заливка.
 */
fun Modifier.liquidGlass(
    source: Backdrop?, radius: Dp, blur: Dp = 10.dp, tint: Color = Color(0xFF17141A).copy(alpha = 0.42f),
    bevel: Dp = 22.dp, bend: Dp = 26.dp,
): Modifier = composed {
    val layer = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    val live = source != null && Build.VERSION.SDK_INT >= 31
    val lens = remember { if (Build.VERSION.SDK_INT >= 33) runCatching { Lens() }.getOrNull() else null }
    this.onGloballyPositioned { at = it.positionInRoot() }.drawBehind {
        val r = radius.toPx().coerceAtMost(size.minDimension / 2)
        if (live) {
            val s = source!!
            layer.record(size = size.toIntSize()) { translate(s.at.x - at.x, s.at.y - at.y) { drawLayer(s.layer) } }
            layer.setRoundRectOutline(Offset.Zero, size, r)
            layer.clip = true
            layer.renderEffect = (if (Build.VERSION.SDK_INT >= 33 && lens != null) lens.effect(size, r, blur.toPx(), bevel.toPx().coerceAtMost(size.minDimension / 2), bend.toPx())
                else RenderEffect.createBlurEffect(blur.toPx() * 1.6f, blur.toPx() * 1.6f, Shader.TileMode.CLAMP)).asComposeRenderEffect()
            drawLayer(layer)
            drawRoundRect(tint, cornerRadius = CornerRadius(r))
        } else drawRoundRect(Color(0xFF17131A).copy(alpha = 0.95f), cornerRadius = CornerRadius(r))
        rim(r)
    }
}

/** Светлая кромка: ярче сверху слева и снизу справа, как у настоящего стекла. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.rim(r: Float) {
    val w = 1.dp.toPx()
    drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.12f), 0.35f to Color.Transparent, 1f to Color.White.copy(alpha = 0.03f)), cornerRadius = CornerRadius(r))
    drawRoundRect(
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.55f), 0.3f to Color.White.copy(alpha = 0.10f),
            0.7f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.34f),
            start = Offset.Zero, end = Offset(size.width, size.height)),
        topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(r - w / 2), style = Stroke(w))
}

/** Карточка в прокручиваемом списке: тот же вид без размытия, чтобы список не тормозил. */
fun Modifier.glassCard(radius: Dp = 26.dp, strong: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    return this.clip(shape)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (strong) 0.15f else 0.095f), Color.White.copy(alpha = if (strong) 0.08f else 0.045f))))
        .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.13f))), shape)
}

@RequiresApi(33)
private class Lens {
    private val shader = RuntimeShader(SRC)
    private var key: List<Float> = emptyList()
    private var cached: RenderEffect? = null

    fun effect(size: Size, r: Float, blur: Float, bevel: Float, bend: Float): RenderEffect {
        val k = listOf(size.width, size.height, r, blur, bevel, bend)
        cached?.takeIf { k == key }?.let { return it }
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("radius", r)
        shader.setFloatUniform("bevel", bevel)
        shader.setFloatUniform("bend", bend)
        val b = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), b).also { cached = it; key = k }
    }

    private companion object {
        const val SRC = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float bevel;
uniform float bend;
float sd(float2 p) {
    float2 q = abs(p - size * 0.5) - (size * 0.5 - radius);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
}
half4 main(float2 p) {
    float d = -sd(p);
    float t = clamp(1.0 - d / bevel, 0.0, 1.0);
    float2 g = float2(sd(p + float2(1.0, 0.0)) - sd(p - float2(1.0, 0.0)), sd(p + float2(0.0, 1.0)) - sd(p - float2(0.0, 1.0)));
    float2 n = g / max(length(g), 0.0001);
    float k = (1.0 - sqrt(max(1.0 - t * t, 0.0))) * bend;
    half4 cr = content.eval(p - n * k * 0.86);
    half4 cg = content.eval(p - n * k);
    half4 cb = content.eval(p - n * k * 1.14);
    half3 c = half3(cr.r, cg.g, cb.b);
    half luma = dot(c, half3(0.3, 0.59, 0.11));
    c = mix(half3(luma), c, 1.35) * 1.08;
    float light = pow(max(dot(n, normalize(float2(-0.6, -0.8))), 0.0), 2.0) + 0.6 * pow(max(dot(n, normalize(float2(0.6, 0.8))), 0.0), 3.0);
    c += half3(half(light * t * t * t * 0.34));
    return half4(clamp(c, half3(0.0), half3(1.0)), 1.0);
}
"""
    }
}
