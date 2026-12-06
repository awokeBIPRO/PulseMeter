package dev.pulsemeter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PulseTheme { PulseApp() } }
    }
}

private val Ink = Color(0xFF10221D)
private val Sage = Color(0xFF477A65)
private val Lime = Color(0xFFBDE76A)
private val Muted = Color(0xFF7C8D85)
private val CanvasLight = Color(0xFFF4F7F1)

@Composable
fun PulseTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) darkColorScheme(
        primary = Color(0xFFBDE76A), onPrimary = Color(0xFF1E321F),
        secondary = Color(0xFF9DCBB1), background = Color(0xFF101713),
        surface = Color(0xFF181F1B), surfaceVariant = Color(0xFF242D27),
        onBackground = Color(0xFFE5EEE7), onSurface = Color(0xFFE5EEE7),
        onSurfaceVariant = Color(0xFFAFBDB4)
    ) else lightColorScheme(
        primary = Sage, onPrimary = Color.White, secondary = Color(0xFF769B48),
        background = CanvasLight, surface = Color.White, surfaceVariant = Color(0xFFE9EFE8),
        onBackground = Ink, onSurface = Ink, onSurfaceVariant = Muted
    )
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}

@HiltViewModel
class DashboardViewModel @Inject constructor() : ViewModel() {
    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state.asStateFlow()
    init {
        viewModelScope.launch {
            var tick = 0
            while (isActive) {
                delay(1_000)
                tick++
                // UI preview values only. The foreground service supplies device TrafficStats in the app build.
                _state.value = _state.value.copy(
                    download = listOf("1.42", "842", "2.10", "0.00", "316")[tick % 5],
                    upload = listOf("86", "214", "129", "0.00", "71")[tick % 5],
                    paused = false
                )
            }
        }
    }
    fun togglePause() { _state.value = _state.value.copy(paused = !_state.value.paused) }
    fun selectTab(tab: AppTab) { _state.value = _state.value.copy(tab = tab) }
    fun toggleRule(id: String) {
        _state.value = _state.value.copy(apps = _state.value.apps.map {
            if (it.id == id) it.copy(blocked = !it.blocked) else it
        })
    }
}

data class AppUsage(val id: String, val name: String, val initial: String, val usage: String, val color: Long, val blocked: Boolean = false)
data class DashboardState(
    val download: String = "1.42", val upload: String = "86", val paused: Boolean = false,
    val tab: AppTab = AppTab.Overview,
    val apps: List<AppUsage> = listOf(
        AppUsage("video", "YouTube", "Y", "2.84 GB", 0xFFE64E3D),
        AppUsage("social", "Instagram", "I", "846 MB", 0xFFB84F91),
        AppUsage("music", "Spotify", "S", "312 MB", 0xFF43A16B),
        AppUsage("maps", "Maps", "M", "128 MB", 0xFF5C87C5),
    )
)
enum class AppTab { Overview, Apps, Firewall }

@Composable
fun PulseApp(vm: DashboardViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    val state by vm.state.collectAsState()
    var showSettings by remember { mutableStateOf(false) }
    BackHandler(enabled = showSettings) { showSettings = false }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                listOf(AppTab.Overview to Icons.Default.Speed, AppTab.Apps to Icons.Default.Apps, AppTab.Firewall to Icons.Default.Shield).forEach { (tab, icon) ->
                    NavigationBarItem(
                        selected = state.tab == tab,
                        onClick = { vm.selectTab(tab) },
                        icon = { Icon(icon, contentDescription = tab.name) },
                        label = { Text(tab.name) },
                        alwaysShowLabel = false
                    )
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item { Header(onSettings = { showSettings = true }) }
            if (showSettings) {
                item { PermissionCard() }
                item { TextButton(onClick = { showSettings = false }) { Text("Close settings") } }
            } else when (state.tab) {
                AppTab.Overview -> {
                    item { SpeedCard(state, vm::togglePause) }
                    item { NetworkSummary() }
                    item { UsageSection(state.apps) }
                    item { FirewallTeaser(vm::selectTab) }
                }
                AppTab.Apps -> {
                    item { SectionTitle("App usage", "Usage access required for device totals") }
                    item { PeriodPicker() }
                    item { UsageSection(state.apps) }
                }
                AppTab.Firewall -> {
                    item { SectionTitle("Local firewall", "Blocks selected apps on this device") }
                    item { FirewallNotice() }
                    items(state.apps, key = { it.id }) { app -> FirewallRow(app) { vm.toggleRule(app.id) } }
                }
            }
        }
    }
}

@Composable
private fun Header(onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.primary), Alignment.Center) {
                Icon(Icons.Default.Bolt, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
            }
            Column {
                Text("Pulse", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("NETWORK MONITOR", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified)
            }
        }
        IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
    }
}

@Composable
private fun SpeedCard(state: DashboardState, onPause: () -> Unit) {
    val animated by animateFloatAsState(if (state.paused) .05f else .78f, tween(800, easing = FastOutSlowInEasing), label = "speed")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color(0xFF172822)).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (state.paused) Color.Gray else Lime))
                Text(if (state.paused) "METER PAUSED" else "LIVE SPEED", style = MaterialTheme.typography.labelMedium, color = Color(0xFFD1DED4), letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified)
            }
            Row(Modifier.clip(CircleShape).background(Color(0xFF263B31)).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Default.Wifi, null, tint = Lime, modifier = Modifier.size(14.dp))
                Text("Wi-Fi", style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(state.download, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold, color = Color.White, lineHeight = MaterialTheme.typography.displayMedium.lineHeight)
            Text("MB/s", style = MaterialTheme.typography.titleMedium, color = Color(0xFFB8C7BD), modifier = Modifier.padding(bottom = 8.dp))
        }
        Canvas(Modifier.fillMaxWidth().height(62.dp)) {
            val points = listOf(.72f,.66f,.73f,.48f,.57f,.36f,.51f,.44f,.67f,.55f,.39f,.50f,.21f,.31f,.18f,.31f,.13f,.24f,.08f)
            val step = size.width / (points.size - 1)
            val pathPoints = points.mapIndexed { i, y -> Offset(i * step, size.height * (1f - y * animated * .9f)) }
            for (i in 0 until pathPoints.lastIndex) drawLine(Lime.copy(alpha = .24f + i.toFloat()/points.size*.65f), pathPoints[i], pathPoints[i+1], strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            pathPoints.forEachIndexed { i, p -> if (i > points.size - 4) drawCircle(Lime.copy(alpha = .25f + (i - (points.size - 4)) * .2f), radius = 4.dp.toPx(), center = p) }
        }
        HorizontalDivider(color = Color.White.copy(alpha = .12f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SpeedStat("↓", state.download, "Download", Lime)
            SpeedStat("↑", state.upload, "Upload", Color(0xFF95C8B2))
            FilledTonalButton(onClick = onPause, colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF30463A), contentColor = Color.White), contentPadding = PaddingValues(horizontal = 13.dp)) {
                Icon(if (state.paused) Icons.Default.PlayArrow else Icons.Default.Pause, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(5.dp)); Text(if (state.paused) "Resume" else "Pause")
            }
        }
    }
}

@Composable
private fun SpeedStat(mark: String, value: String, label: String, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(mark, color = color, fontWeight = FontWeight.Bold)
            Text("$value KB/s", color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        Text(label, color = Color(0xFFB8C7BD), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun NetworkSummary() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Today", "Resets at midnight")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            UsageTile(Modifier.weight(1f), "Mobile data", "684 MB", "of 5 GB", Icons.Default.SignalCellularAlt, Color(0xFF6D9976), .14f)
            UsageTile(Modifier.weight(1f), "Wi-Fi", "2.1 GB", "this network", Icons.Default.Wifi, Color(0xFF6386BA), .66f)
        }
    }
}

@Composable
private fun UsageTile(modifier: Modifier, label: String, value: String, hint: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, progress: Float) {
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape), color = tint, trackColor = MaterialTheme.colorScheme.surfaceVariant)
    }
}

@Composable
private fun SectionTitle(title: String, detail: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun UsageSection(apps: List<AppUsage>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Top apps", "Today · mobile + Wi-Fi")
            TextButton(onClick = {}) { Text("See all") }
        }
        Column(Modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp)) {
            apps.take(3).forEachIndexed { i, app ->
                AppUsageRow(app)
                if (i < minOf(2, apps.lastIndex)) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}

@Composable
private fun AppUsageRow(app: AppUsage) {
    Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(Color(app.color).copy(alpha = .13f)), Alignment.Center) {
            Text(app.initial, color = Color(app.color), fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(app.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text("Foreground · Wi-Fi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(app.usage, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FirewallTeaser(selectTab: (AppTab) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { selectTab(AppTab.Firewall) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text("Local firewall", fontWeight = FontWeight.SemiBold)
            Text("Control app network access", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.ChevronRight, null)
    }
}

@Composable
private fun FirewallNotice() {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(15.dp), horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
        Text("Blocking uses Android's local VPN and stays on this device. Only one VPN can be active at a time.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FirewallRow(app: AppUsage, onToggle: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(Color(app.color).copy(alpha = .13f)), Alignment.Center) {
                Text(app.initial, color = Color(app.color), fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Text(app.name, fontWeight = FontWeight.SemiBold)
                Text(if (app.blocked) "Blocked by local VPN" else "Allowed · ${app.usage} today", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = app.blocked, onCheckedChange = { onToggle() })
        }
        if (app.blocked) Row(Modifier.padding(start = 52.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = true, onClick = {}, label = { Text("Wi-Fi") }, leadingIcon = { Icon(Icons.Default.WifiOff, null, modifier = Modifier.size(16.dp)) })
            FilterChip(selected = true, onClick = {}, label = { Text("Mobile") }, leadingIcon = { Icon(Icons.Default.SignalCellularAlt, null, modifier = Modifier.size(16.dp)) })
        }
    }
}

@Composable
private fun PeriodPicker() {
    var selection by remember { mutableIntStateOf(0) }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("Today", "Week", "Month").forEachIndexed { index, label ->
            SegmentedButton(selected = selection == index, onClick = { selection = index }, shape = SegmentedButtonDefaults.itemShape(index, 3)) { Text(label) }
        }
    }
}

@Composable
private fun PermissionCard() {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Usage access", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Allow Pulse to read Android's network usage history for per-app totals. Access stays on your device.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = {}) { Text("Open usage access settings") }
        Text("Battery optimization is optional. The meter pauses while the screen is off to save power.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
