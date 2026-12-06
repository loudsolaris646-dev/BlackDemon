package online.blackdemon.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.core.groupFlag
import online.blackdemon.app.data.Diagnostics

/**
 * Диагностика подключения: по каждой стране — работает или нет и почему
 * (DNS, блокировка по IP, DPI, белые списки). Отчёт и логи — в поддержку одной кнопкой.
 */
@Composable
fun DiagScreen(vm: AppViewModel, back: () -> Unit) {
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf<Diagnostics.Report?>(null) }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<String?>(null) }

    fun start() {
        running = true; done = 0; total = 0; report = null; sent = null
        vm.runDiagnostics({ d, t -> done = d; total = t }) { r -> report = r; running = false }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Диагностика", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 20.dp)) {
            Text(
                "Проверяем каждую страну и протокол: находится ли адрес, пускает ли сеть к серверу и проходит ли защищённое соединение. " +
                    "Так видно, что мешает: блокировка по IP, DPI или белые списки оператора.",
                color = BDColors.Text2, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
            if (running) {
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(14.dp)) {
                    Text("Проверяем… ${if (total > 0) "$done из $total" else ""}", color = Color.White, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { if (total > 0) done.toFloat() / total else 0f },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = BDColors.Red, trackColor = BDColors.Chip,
                    )
                }
            } else if (report == null) {
                BigBtn("Начать проверку", filled = true) { start() }
            }

            report?.let { r ->
                // итог
                val allOk = r.countries.all { it.works }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background((if (allOk) Color(0xFF2ECC71) else BDColors.Red).copy(alpha = 0.10f))
                        .border(1.dp, (if (allOk) Color(0xFF2ECC71) else BDColors.Red).copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                        .padding(14.dp),
                ) {
                    Text(r.summary, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(r.env.lineSequence().drop(1).firstOrNull().orEmpty(), color = BDColors.Text2, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.height(8.dp))
                r.countries.forEach { c ->
                    Column(
                        Modifier.fillMaxWidth().padding(bottom = 6.dp).glass(RoundedCornerShape(18.dp))
                            .clickable { open = if (open == c.group) null else c.group }.padding(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(groupFlag(c.group), fontSize = 18.sp)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(c.reason, color = if (c.works) Color(0xFF2ECC71) else BDColors.Neon, fontSize = 12.sp)
                            }
                            Box(Modifier.size(9.dp).clip(CircleShape).background(if (c.works) Color(0xFF2ECC71) else BDColors.Red))
                        }
                        if (open == c.group) c.checks.forEach { k ->
                            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Top) {
                                Box(Modifier.padding(top = 5.dp).size(6.dp).clip(CircleShape).background(if (k.works) Color(0xFF2ECC71) else BDColors.Text2))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(Diagnostics.proto(k.node), color = Color.White, fontSize = 12.sp)
                                    Text(k.verdict, color = BDColors.Text2, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigBtn("Ещё раз", Modifier.weight(1f)) { start() }
                    BigBtn(if (sending) "Отправляем…" else "В поддержку", Modifier.weight(1f), filled = true) {
                        if (!sending) { sending = true; vm.sendLogs(r.summary) { _, m -> sending = false; sent = m } }
                    }
                }
            }
            sent?.let { Text(it, color = BDColors.Text2, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp)) }

            Spacer(Modifier.height(14.dp))
            Text("Логи без диагностики", color = BDColors.Text2, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            BigBtn(if (sending) "Отправляем…" else "Отправить логи в поддержку") {
                if (!sending) { sending = true; vm.sendLogs("логи по кнопке") { _, m -> sending = false; sent = m } }
            }
        }
    }
}

@Composable
private fun BigBtn(t: String, m: Modifier = Modifier.fillMaxWidth(), filled: Boolean = false, onClick: () -> Unit) {
    Box(
        m.height(44.dp).clip(RoundedCornerShape(14.dp))
            .then(if (filled) Modifier.liquidPill(RoundedCornerShape(14.dp)) else Modifier.background(BDColors.Chip).border(1.dp, BDColors.Line, RoundedCornerShape(14.dp)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(t, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
}
