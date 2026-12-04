package online.blackdemon.app.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import online.blackdemon.app.AppViewModel
import online.blackdemon.app.UiState
import online.blackdemon.app.core.RU_APPS
import online.blackdemon.app.core.RouteMode

/** Маршрутизация: что идёт через VPN, а что напрямую. */
@Composable
fun RoutingScreen(s: UiState, vm: AppViewModel, open: (Screen) -> Unit, back: () -> Unit) {
    val r = s.routing
    var direct by remember { mutableStateOf(r.directDomains.joinToString("\n")) }
    var proxy by remember { mutableStateOf(r.proxyDomains.joinToString("\n")) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Маршрутизация", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text("Режим", color = BDColors.Text2, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
            RouteMode.entries.filter { it != RouteMode.ALL }.forEach { m ->
                val sel = r.mode == m
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (sel) BDColors.CardHi else BDColors.Card)
                        .border(1.2.dp, if (sel) BDColors.Red else Color.Transparent, RoundedCornerShape(16.dp))
                        .clickable { vm.setRouteMode(m) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(sel, { vm.setRouteMode(m) }, colors = RadioButtonDefaults.colors(selectedColor = BDColors.Red))
                    Column(Modifier.weight(1f)) {
                        Text(m.title + if (m == RouteMode.RU_DIRECT) " · рекомендуем" else "", fontWeight = FontWeight.SemiBold)
                        Text(m.hint, color = BDColors.Text2, fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            BDCard(Modifier.fillMaxWidth(), onClick = { open(Screen.APPS) }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Apps, null, tint = BDColors.Red)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Приложения без VPN", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (r.bypassApps.isEmpty()) "Банки, Госуслуги и др. — работают напрямую"
                            else "Выбрано: ${r.bypassApps.size}",
                            color = BDColors.Text2, fontSize = 13.sp,
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = BDColors.Text2)
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)) {
                Icon(Icons.Outlined.Public, null, tint = BDColors.Text2, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Свои сайты — по одному в строке", color = BDColors.Text2, fontSize = 13.sp)
            }
            DomainField("Всегда напрямую", "например: mysite.ru", direct) { direct = it }
            Spacer(Modifier.height(8.dp))
            DomainField("Всегда через VPN", "например: example.com", proxy) { proxy = it }
            Spacer(Modifier.height(8.dp))
            val changed = direct != r.directDomains.joinToString("\n") || proxy != r.proxyDomains.joinToString("\n")
            if (changed) GradientButton("Сохранить", Modifier.fillMaxWidth()) {
                vm.setDirectDomains(direct); vm.setProxyDomains(proxy)
            }
            // после сохранения показываем, как поняли (без мусора, в punycode)
            LaunchedEffect(r.directDomains, r.proxyDomains) {
                direct = r.directDomains.joinToString("\n"); proxy = r.proxyDomains.joinToString("\n")
            }
            Text(
                "Поддомены учитываются автоматически: «vk.com» включает и «m.vk.com». Изменения применяются сразу.",
                color = BDColors.Text2, fontSize = 12.sp, modifier = Modifier.padding(4.dp, 10.dp, 4.dp, 24.dp),
            )
        }
    }
}

@Composable
private fun DomainField(label: String, hint: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        label = { Text(label) }, placeholder = { Text(hint, color = BDColors.Text2) },
        minLines = 2, maxLines = 6, shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BDColors.Red, focusedLabelColor = BDColors.Red, cursorColor = BDColors.Red),
    )
}

private data class AppItem(val pkg: String, val label: String, val icon: ImageBitmap?, val ru: Boolean)

/** Выбор приложений, которые работают мимо VPN. */
@Composable
fun AppsScreen(s: UiState, vm: AppViewModel, back: () -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val apps by produceState<List<AppItem>?>(null) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val withUi = pm.queryIntentActivities(launch, 0).map { it.activityInfo.packageName }.toSet()
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { it.packageName != ctx.packageName && (it.packageName in withUi || it.packageName in RU_APPS) }
                .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 || it.packageName in withUi }
                .map { ai ->
                    AppItem(
                        ai.packageName, ai.loadLabel(pm).toString(),
                        runCatching { ai.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull(),
                        ai.packageName in RU_APPS,
                    )
                }
                .sortedWith(compareByDescending<AppItem> { it.ru }.thenBy { it.label.lowercase() })
        }
    }
    val sel = s.routing.bypassApps

    Column(Modifier.fillMaxSize()) {
        TopBar("Мимо демона", back) {
            if (sel.isNotEmpty()) TextButton(onClick = { vm.setBypassApps(emptySet()) }) { Text("Сбросить", color = BDColors.Text2) }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                "Отмеченные приложения работают напрямую, мимо VPN. Удобно для банков, Госуслуг и сервисов, " +
                    "которые не открываются с зарубежного IP.",
                color = BDColors.Text2, fontSize = 13.sp,
            )
            Spacer(Modifier.height(10.dp))
            val ruInstalled = apps.orEmpty().filter { it.ru }.map { it.pkg }.toSet()
            if (ruInstalled.isNotEmpty() && !sel.containsAll(ruInstalled)) {
                GradientButton("Отметить российские (${ruInstalled.size})", Modifier.fillMaxWidth()) {
                    vm.setBypassApps(sel + ruInstalled)
                }
                Spacer(Modifier.height(10.dp))
            }
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) }, placeholder = { Text("Поиск") },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BDColors.Red, cursorColor = BDColors.Red),
            )
            Spacer(Modifier.height(8.dp))
        }
        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = BDColors.Red) }
        } else {
            val q = query.trim().lowercase()
            val shown = list.filter { q.isEmpty() || it.label.lowercase().contains(q) || it.pkg.contains(q) }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(shown, key = { it.pkg }) { a ->
                    val on = a.pkg in sel
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { vm.setBypassApp(a.pkg, !on) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (a.icon != null) Image(a.icon, null, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
                        else Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(BDColors.Card))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            if (a.ru) Text("российское", color = BDColors.Text2, fontSize = 12.sp)
                        }
                        Checkbox(on, { vm.setBypassApp(a.pkg, it) }, colors = CheckboxDefaults.colors(checkedColor = BDColors.Red))
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
