package online.layersync.blackdemon.ui

import android.provider.Settings
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val MinTouchTarget = 48.dp

fun Modifier.minTouchTarget(): Modifier = this
    .defaultMinSize(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
    .sizeIn(minWidth = MinTouchTarget, minHeight = MinTouchTarget)

@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }
}

@Composable
fun AccessibleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = BD.muted,
    enabled: Boolean = true
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.minTouchTarget(),
        enabled = enabled
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.sizeIn(minWidth = 20.dp, minHeight = 20.dp)
        )
    }
}

@Composable
fun BrandActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = BD.red
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = MinTouchTarget),
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = if (enabled) color else color.copy(alpha = 0.35f),
        role = Role.Button
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .defaultMinSize(minHeight = MinTouchTarget)
                .heightIn(min = MinTouchTarget),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Text(
                text = label,
                modifier = Modifier.sizeIn(minHeight = MinTouchTarget),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
