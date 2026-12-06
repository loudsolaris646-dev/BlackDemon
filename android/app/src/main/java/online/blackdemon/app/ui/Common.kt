package online.blackdemon.app.ui

import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun TopBar(title: String, back: (() -> Unit)?, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) androidx.compose.foundation.layout.Box(
            Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF0C0809))
                    .border(1.dp, Color(0x33E11D2E), androidx.compose.foundation.shape.CircleShape)
                .clickable(onClickLabel = "Назад", onClick = back),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", Modifier.size(18.dp), tint = Color.White) }
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        Text(title, fontSize = if (back == null) 22.sp else 19.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
        actions()
    }
}

fun fmtDate(iso: String?): String = runCatching {
    val d = java.time.OffsetDateTime.parse(iso).atZoneSameInstant(java.time.ZoneId.systemDefault())
    "%02d.%02d.%d".format(d.dayOfMonth, d.monthValue, d.year)
}.getOrDefault("")
