package online.blackdemon.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.UiState
import online.blackdemon.app.data.Notice

/** Уведомления: удаление свайпом и «Очистить». */
@Composable
fun NotificationsScreen(s: UiState, vm: AppViewModel, back: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Уведомления", back) {
            if (s.notices.isNotEmpty()) TextButton(onClick = { vm.clearNotices() }) {
                Icon(Icons.Outlined.DeleteSweep, null, tint = BDColors.Red); Text(" Очистить", color = BDColors.Red)
            }
        }
        if (s.notices.isEmpty()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Outlined.NotificationsOff, null, Modifier.size(56.dp), tint = BDColors.Text2)
                Spacer(Modifier.height(12.dp)); Text("Уведомлений нет", color = BDColors.Text2)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(s.notices, key = { it.id }) { n -> NoticeItem(n) { vm.removeNotice(n.id) } }
            }
        }
    }
}

@Composable
private fun NoticeItem(n: Notice, onRemove: () -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = {
        if (it == SwipeToDismissBoxValue.EndToStart) { onRemove(); true } else false
    })
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(BDColors.Danger).padding(end = 24.dp), contentAlignment = Alignment.CenterEnd) {
                Icon(Icons.Outlined.Delete, null, tint = Color.White)
            }
        },
    ) {
        val (icon, color) = when (n.level) {
            "success" -> Icons.Outlined.CheckCircle to BDColors.Green
            "warning" -> Icons.Outlined.Schedule to BDColors.Yellow
            "error" -> Icons.Outlined.ErrorOutline to BDColors.Orange
            else -> Icons.Outlined.Campaign to BDColors.Red
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (n.read) BDColors.Card else BDColors.CardHi).padding(16.dp),
        ) {
            Icon(icon, null, tint = color)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row {
                    Text(n.title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(n.atMs)),
                        color = BDColors.Text2, fontSize = 12.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(n.body, color = Color(0xFFCFCFD8))
            }
        }
    }
}
