package online.layersync.blackdemon.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import online.layersync.blackdemon.R

/** Нажатие: элемент слегка сжимается и пружинит. */
fun Modifier.press(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val k by animateFloatAsState(if (down) 0.965f else 1f, spring(0.55f, Spring.StiffnessMediumLow), label = "press")
    graphicsLayer { scaleX = k; scaleY = k }.clickable(src, null, enabled, role = role, onClick = onClick)
}

@Composable
fun Ic(@DrawableRes id: Int, size: Dp = 22.dp, tint: Color = BD.text, label: String? = null) =
    Icon(painterResource(id), label, Modifier.size(size), tint)

@Composable
fun IconTile(@DrawableRes id: Int, tint: Color = BD.text) =
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(Color.White.copy(alpha = 0.09f)), Alignment.Center) { Ic(id, 20.dp, tint) }

@Composable
fun CodeTile(code: String) =
    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)), Alignment.Center) { Text(code, style = Type.small, color = BD.text) }

@Composable
fun RedButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.fillMaxWidth().heightIn(min = 54.dp).press(enabled, onClick = onClick).graphicsLayer { alpha = if (enabled) 1f else 0.45f }
        .clip(RoundedCornerShape(27.dp)).background(Brush.verticalGradient(listOf(Color(0xFFF0282C), Color(0xFFC9161C)))).padding(horizontal = 18.dp, vertical = 12.dp), Alignment.Center) {
        Text(text, style = Type.item, color = Color.White, textAlign = TextAlign.Center)
    }
}

@Composable
fun GlassButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, @DrawableRes icon: Int = 0, onClick: () -> Unit) {
    Row(modifier.heightIn(min = 52.dp).press(enabled, onClick = onClick).graphicsLayer { alpha = if (enabled) 1f else 0.45f }.glassCard(26.dp, strong = true)
        .padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.Center, Alignment.CenterVertically) {
        if (icon != 0) { Ic(icon, 19.dp); Spacer(Modifier.width(9.dp)) }
        Text(text, style = Type.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Line(@DrawableRes icon: Int, title: String, sub: String = "", value: String = "", chevron: Boolean = true, lead: (@Composable () -> Unit)? = null, trail: (@Composable () -> Unit)? = null, onClick: (() -> Unit)?) {
    Row((if (onClick != null) Modifier.press(onClick = onClick) else Modifier).fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        if (lead != null) lead() else IconTile(icon)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(title, style = Type.item)
            if (sub.isNotBlank()) Text(sub, style = Type.small)
        }
        if (value.isNotBlank()) Text(value, style = Type.body, maxLines = 1)
        if (trail != null) trail() else if (chevron && onClick != null) { Spacer(Modifier.width(6.dp)); Ic(R.drawable.ic_chevron_right, 18.dp, BD.muted) }
    }
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().padding(start = 67.dp).height(1.dp).background(Color.White.copy(alpha = 0.07f)))

@Composable
fun Card(modifier: Modifier = Modifier, pad: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().glassCard().padding(pad), content = content)

@Composable
fun Title(text: String, modifier: Modifier = Modifier, trail: @Composable RowScope.() -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = Type.title); trail()
    }

@Composable
fun Label(text: String) = Text(text, Modifier.padding(start = 6.dp, top = 8.dp).semantics { heading() }, style = Type.small)

@Composable
fun Switch(on: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (on) 22.dp else 2.dp, spring(0.65f, Spring.StiffnessMedium), label = "sw")
    val c by animateColorAsState(if (on) BD.good.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f), label = "swc")
    Box(Modifier.semantics { contentDescription = label; toggleableState = if (on) ToggleableState.On else ToggleableState.Off }
        .press(role = Role.Switch) { onChange(!on) }.padding(vertical = 8.dp).size(52.dp, 32.dp).clip(CircleShape).background(c)) {
        Box(Modifier.offset(x = x, y = 2.dp).size(28.dp).clip(CircleShape).background(Color.White))
    }
}

/** Переключатель с каплей, которая перетекает между вариантами. */
@Composable
fun Segments(items: List<String>, index: Int, badge: Int = -1, onPick: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(46.dp).glassCard(23.dp).padding(4.dp)) {
        val w = maxWidth / items.size
        val x by animateDpAsState(w * index, spring(0.72f, Spring.StiffnessMediumLow), label = "seg")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().glassCard(19.dp, strong = true))
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, t ->
                Row(Modifier.weight(1f).fillMaxHeight().semantics { selected = i == index }.press(role = Role.Tab) { onPick(i) }, Arrangement.Center, Alignment.CenterVertically) {
                    Text(t, style = Type.small, color = if (i == index) BD.text else BD.muted, maxLines = 1)
                    if (i == badge) { Spacer(Modifier.width(6.dp)); Box(Modifier.size(7.dp).clip(CircleShape).background(BD.red).semantics { stateDescription = "Есть новое" }) }
                }
            }
        }
    }
}

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, keyboard: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default, lines: Int = 1, onChange: (String) -> Unit) {
    BasicTextField(value, onChange, modifier.semantics { contentDescription = hint }, textStyle = Type.item, cursorBrush = SolidColor(BD.red), singleLine = lines == 1, maxLines = lines,
        keyboardOptions = keyboard, keyboardActions = actions) { inner ->
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).glassCard(26.dp).padding(horizontal = 18.dp, vertical = 14.dp), Alignment.CenterStart) {
            if (value.isEmpty()) Text(hint, style = Type.body, color = BD.muted, maxLines = 1)
            inner()
        }
    }
}

@Composable
fun Empty(@DrawableRes icon: Int, title: String, text: String) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconTile(icon, BD.muted); Spacer(Modifier.height(14.dp))
        Text(title, style = Type.head, textAlign = TextAlign.Center); Spacer(Modifier.height(4.dp))
        Text(text, style = Type.body, textAlign = TextAlign.Center, color = BD.muted)
    }

/** Лист снизу: настоящее стекло поверх экрана. */
@Composable
fun GlassSheet(open: Boolean, title: String, onClose: () -> Unit, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(open, onClose)
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.46f)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Закрыть", onClick = onClose))
    }
    AnimatedVisibility(open, Modifier.fillMaxSize(), enter = slideInVertically(spring(0.86f, 380f)) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        Box(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(top = 24.dp), Alignment.BottomCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 8.dp).navigationBarsPadding().padding(bottom = 8.dp)
                .liquidGlass(LocalScreen.current, 36.dp, blur = 26.dp, tint = Color(0xFF131116).copy(alpha = 0.76f), bevel = 26.dp)
                .clickable(remember { MutableInteractionSource() }, null) {}.padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 18.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(38.dp, 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f)))
                Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.head)
                    Box(Modifier.size(48.dp).press(onClick = onClose).semantics { contentDescription = "Закрыть" }, Alignment.Center) { Ic(R.drawable.ic_close, 20.dp, BD.soft) }
                }
                Column((if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier), Arrangement.spacedBy(10.dp), content = content)
            }
        }
    }
}
