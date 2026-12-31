package dev.temproot

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.BufferedReader
import java.io.InputStreamReader

private val Bg = Color(0xFF0D0E11)
private val Panel = Color(0xFF181A1F)
private val Stroke = Color(0xFF292C33)
private val Muted = Color(0xFF9A9DA7)
private val Accent = Color(0xFF45D88A)
private val Danger = Color(0xFFFF6B6B)
private val Warning = Color(0xFFFFC45C)

data class DeviceReport(
    val manufacturer: String, val model: String, val device: String,
    val android: String, val sdk: String, val patch: String,
    val kernel: String, val abi: String, val root: String
)

data class LogEntry(val level: String, val message: String, val detail: String = "", val timestamp: String = nowLabel())

data class KernelProfile(
    val id: String,
    val source: String,
    val profileFile: String,
    val kernelVersion: String,
    val androidVersion: String,
    val pageSize: String,
    val release: String,
    val classification: String,
    val rootCompatibility: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Bg, surface = Panel, primary = Accent,
                onPrimary = Color(0xFF07130C), onBackground = Color.White,
                onSurface = Color.White, onSurfaceVariant = Muted, outline = Stroke
            )) {
                var report by remember { mutableStateOf(scanDevice()) }
                var logs by remember { mutableStateOf(initialDiagnosticLog(report)) }
                val profiles = remember { loadKernelProfiles(this@MainActivity) }
                TempRootApp(
                    report = report,
                    logs = logs,
                    profiles = profiles,
                    onRefresh = {
                        logs = logs + LogEntry("INFO", "Device scan started", timestamp = nowLabel())
                        val refreshed = scanDevice()
                        report = refreshed
                        logs = logs + diagnosticLogFor(refreshed)
                    }
                )
            }
        }
    }
}

private fun readRootStatus(): String {
    // Read-only heuristic. Never invokes su or attempts privilege escalation.
    val paths = listOf("/system/xbin/su", "/system/bin/su", "/sbin/su")
    val present = paths.any { java.io.File(it).exists() }
    val tags = Build.TAGS.orEmpty().contains("test-keys", ignoreCase = true)
    return when {
        present -> "Possible su binary found (not verified)"
        tags -> "test-keys build (not proof of root)"
        else -> "No common su binary detected (root may still exist)"
    }
}

private fun loadKernelProfiles(context: android.content.Context): List<KernelProfile> {
    return try {
        val json = context.assets.open("kernel_profiles_catalog.json")
            .bufferedReader().use { it.readText() }
        val trimmed = json.trimStart()
        val profiles = if (trimmed.startsWith("[")) {
            org.json.JSONArray(json)
        } else {
            org.json.JSONObject(json).getJSONArray("profiles")
        }
        buildList {
            for (index in 0 until profiles.length()) {
                val item = profiles.getJSONObject(index)
                add(KernelProfile(
                    id = item.optString("id"),
                    source = item.optString("source"),
                    profileFile = item.optString("profileFile"),
                    kernelVersion = item.optString("kernelVersion"),
                    androidVersion = item.optString("androidVersion"),
                    pageSize = item.optString("pageSize"),
                    release = item.optString("release"),
                    classification = item.optString("classification", "metadata-only"),
                    rootCompatibility = item.optString("rootCompatibility", "unverified")
                ))
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun matchKernelProfiles(report: DeviceReport, profiles: List<KernelProfile>): List<KernelProfile> =
    profiles.filter { profile ->
        report.kernel == profile.release || report.kernel.startsWith(profile.release + "-")
    }


private fun nowLabel(): String =
    java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())

private fun diagnosticLogFor(report: DeviceReport): List<LogEntry> = listOf(
    LogEntry("INFO", "Device information collected", "${report.manufacturer} ${report.model} · Android ${report.android} (API ${report.sdk})"),
    LogEntry("INFO", "Kernel information collected", report.kernel),
    LogEntry("INFO", "Supported ABIs collected", report.abi),
    LogEntry("WARN", "Root status is heuristic", report.root),
    LogEntry("INFO", "Read-only diagnostics completed", "No system modifications were performed")
)

private fun initialDiagnosticLog(report: DeviceReport): List<LogEntry> = listOf(
    LogEntry("INFO", "Diagnostic session started", timestamp = nowLabel())
) + diagnosticLogFor(report)

private fun scanDevice(): DeviceReport {
    val kernel = try {
        BufferedReader(InputStreamReader(Runtime.getRuntime().exec("uname -r").inputStream))
            .use { it.readLine().orEmpty() }
    } catch (_: Exception) { "Unavailable" }
    return DeviceReport(
        Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty(), Build.DEVICE.orEmpty(),
        Build.VERSION.RELEASE.orEmpty(), Build.VERSION.SDK_INT.toString(),
        Build.VERSION.SECURITY_PATCH ?: "Unavailable", kernel.ifBlank { "Unavailable" },
        Build.SUPPORTED_ABIS.joinToString(), readRootStatus()
    )
}

@Composable
private fun TempRootApp(report: DeviceReport, logs: List<LogEntry>, profiles: List<KernelProfile>, onRefresh: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    Scaffold(
        containerColor = Bg,
        topBar = {
            Row(Modifier.fillMaxWidth().background(Bg).padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("TempRoot", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Surface(color = Panel, shape = RoundedCornerShape(50),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
                    Text("0.9", Modifier.padding(horizontal = 13.dp, vertical = 6.dp), color = Muted)
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Bg, contentColor = Muted) {
                val labels = listOf("Главная", "Профили", "TK", "Fix", "Ещё")
                val symbols = listOf("⌂", "▦", "▤", "⚒", "⋯")
                labels.forEachIndexed { index, label ->
                    NavigationBarItem(selected = tab == index, onClick = { tab = index },
                        icon = { Text(symbols[index], style = MaterialTheme.typography.titleLarge) },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.White,
                            selectedTextColor = Color.White, indicatorColor = Panel,
                            unselectedIconColor = Muted, unselectedTextColor = Muted))
                }
            }
        }
    ) { padding ->
        when (tab) {
            0 -> HomeScreen(report, profiles, onRefresh, Modifier.padding(padding))
            1 -> ProfilesScreen(profiles, Modifier.padding(padding))
            2 -> TkScreen(logs, Modifier.padding(padding))
            3 -> FixScreen(Modifier.padding(padding))
            else -> MoreScreen(Modifier.padding(padding))
        }
    }
}

@Composable
private fun HomeScreen(report: DeviceReport, profiles: List<KernelProfile>, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    val summary = "Device: ${report.manufacturer} ${report.model}\nAndroid: ${report.android} (API ${report.sdk})\nPatch: ${report.patch}\nKernel: ${report.kernel}\nABI: ${report.abi}\nRoot check: ${report.root}"
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${report.manufacturer} ${report.model}".trim().ifBlank { "Android device" },
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(7.dp))
                Pill("Android ${report.android} · ${report.manufacturer}")
            }
            TextButton(onClick = { clipboard.setText(AnnotatedString(summary)) }) {
                Text("Копировать", color = Muted)
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(26.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Диагностика устройства", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Сведения собраны в режиме только чтения.", color = Muted)
                Text("Root: ${report.root}", color = Warning, fontWeight = FontWeight.SemiBold)
                Button(onClick = onRefresh, modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF2F2F4), contentColor = Color(0xFF111216))) {
                    Text("Проверить устройство")
                }
            }
        }
        Text("Сведения о системе", style = MaterialTheme.typography.titleMedium, color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("Ядро", report.kernel, Modifier.weight(1f))
            MetricCard("Архитектура", report.abi, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("Android", "Android ${report.android}", Modifier.weight(1f))
            MetricCard("Патч безопасности", report.patch, Modifier.weight(1f))
        }
        KernelProfileCard(report = report, profiles = profiles)
        Surface(color = Panel, shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Создать TempRoot", fontWeight = FontWeight.Bold)
                Text("Проверка совместимости и подготовка отчёта. Эта сборка не выполняет получение root и не изменяет разделы устройства.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(summary)) },
                    modifier = Modifier.fillMaxWidth()) { Text("Подготовить отчёт об устройстве") }
            }
        }
    }
}

@Composable
private fun KernelProfileCard(report: DeviceReport, profiles: List<KernelProfile>) {
    val matched = matchKernelProfiles(report, profiles)
    val rootMyAndroidCount = profiles.count { it.source == "Root My Android" }
    val sesameCount = profiles.count { it.source == "Sesame" }
    val uniqueCount = profiles.map { it.release }.distinct().size
    val matchedSources = matched.map { it.source }.distinct()
    Surface(color = Panel, shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Каталог профилей ядер", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (matched.isNotEmpty()) {
                Text("Найдены совпадения версии ядра", color = Accent, fontWeight = FontWeight.SemiBold)
                Text("${matched.first().kernelVersion} · ${matched.size} записей", color = Color.White)
                Text("Источники: ${matchedSources.joinToString(" · ")}", color = Muted, style = MaterialTheme.typography.bodySmall)
                matched.forEach { profile ->
                    Text("• ${profile.source}: ${profile.profileFile}", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Text("Точного совпадения сборки ядра нет", color = Warning, fontWeight = FontWeight.SemiBold)
                Text("Текущая версия: ${report.kernel}", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Text("Всего записей: ${profiles.size}", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text("Root My Android: $rootMyAndroidCount · Sesame: $sesameCount", color = Muted)
            Text("Уникальных release ядер: $uniqueCount", color = Muted)
            Text("Каталог содержит метаданные. Совместимость с root не подтверждена.",
                color = Warning, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProfilesScreen(profiles: List<KernelProfile>, modifier: Modifier = Modifier) {
    var query by remember { mutableStateOf("") }
    var sourceFilter by remember { mutableStateOf("Все") }
    var pageFilter by remember { mutableStateOf("Все") }
    var androidFilter by remember { mutableStateOf("Все") }
    val sources = listOf("Все", "Root My Android", "Sesame")
    val pages = listOf("Все", "4k", "16k", "unspecified")
    val androidVersions = listOf("Все", "10", "11", "12", "13", "14", "15", "16", "17", "unknown")
    val filtered = remember(profiles, query, sourceFilter, pageFilter, androidFilter) {
        profiles.filter { profile ->
            val q = query.trim().lowercase()
            val matchesQuery = q.isBlank() || listOf(
                profile.id, profile.source, profile.profileFile, profile.kernelVersion,
                profile.androidVersion, profile.pageSize, profile.release
            ).any { it.lowercase().contains(q) }
            matchesQuery &&
                (sourceFilter == "Все" || profile.source == sourceFilter) &&
                (pageFilter == "Все" || profile.pageSize.equals(pageFilter, ignoreCase = true)) &&
                (androidFilter == "Все" || profile.androidVersion == androidFilter)
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Профили ядер", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("${filtered.size} из ${profiles.size} записей · метаданные, не готовые root-эксплойты",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Поиск по ядру, Android, имени профиля") },
            placeholder = { Text("Например: 5.10.252 или Android 14") },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Accent, unfocusedBorderColor = Stroke,
                focusedLabelColor = Accent, cursorColor = Accent
            )
        )
        Spacer(Modifier.height(8.dp))
        Text("Источник", color = Muted, style = MaterialTheme.typography.labelMedium)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            sources.forEach { option ->
                FilterChip(selected = sourceFilter == option, onClick = { sourceFilter = option },
                    label = { Text(option) })
            }
        }
        Text("Android", color = Muted, style = MaterialTheme.typography.labelMedium)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            androidVersions.forEach { option ->
                FilterChip(selected = androidFilter == option, onClick = { androidFilter = option },
                    label = { Text(option) })
            }
        }
        Text("Размер страницы", color = Muted, style = MaterialTheme.typography.labelMedium)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            pages.forEach { option ->
                FilterChip(selected = pageFilter == option, onClick = { pageFilter = option },
                    label = { Text(option) })
            }
            TextButton(onClick = {
                query = ""; sourceFilter = "Все"; pageFilter = "Все"; androidFilter = "Все"
            }) { Text("Сбросить") }
        }
        Spacer(Modifier.height(6.dp))
        if (profiles.isEmpty()) {
            Text("Каталог не загрузился. Проверьте kernel_profiles_catalog.json в assets.", color = Warning)
        } else if (filtered.isEmpty()) {
            Text("Ничего не найдено. Измените запрос или сбросьте фильтры.", color = Muted)
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(bottom = 16.dp)) {
                items(filtered, key = { it.id }) { profile ->
                    ProfileItem(profile)
                }
            }
        }
    }
}

@Composable
private fun ProfileItem(profile: KernelProfile) {
    var expanded by remember(profile.id) { mutableStateOf(false) }
    Surface(color = Panel, shape = RoundedCornerShape(17.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Stroke),
        onClick = { expanded = !expanded }) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(profile.kernelVersion.ifBlank { "Версия ядра неизвестна" },
                    modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                Text(if (expanded) "Скрыть" else "Подробнее", color = Accent,
                    style = MaterialTheme.typography.labelSmall)
            }
            Text("Android ${profile.androidVersion.ifBlank { "—" }} · ${profile.pageSize.ifBlank { "размер страниц неизвестен" }}",
                color = Muted, style = MaterialTheme.typography.bodySmall)
            Text(profile.source, color = Accent, style = MaterialTheme.typography.labelSmall)
            if (expanded) {
                Divider(color = Stroke)
                ProfileDetail("Файл профиля", profile.profileFile)
                ProfileDetail("Release", profile.release)
                ProfileDetail("Классификация", profile.classification)
                ProfileDetail("Root-совместимость", profile.rootCompatibility)
                ProfileDetail("ID", profile.id)
                Text("Запись содержит метаданные. Она не подтверждает совместимость и сама по себе не выполняет получение root.",
                    color = Warning, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun ProfileDetail(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun TkScreen(logs: List<LogEntry>, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    val raw = logs.joinToString("\\n") {
        "[${it.timestamp}] [${it.level}] ${it.message} ${it.detail}".trim()
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("TK · Журнал событий", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Фактические события диагностической сессии · ${logs.size}", color = Muted)
        logs.forEach { entry ->
            Surface(color = Panel, shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("[${entry.level}]  ${entry.message}",
                        color = when (entry.level) { "ERROR" -> Danger; "WARN" -> Warning; else -> Accent },
                        fontWeight = FontWeight.Bold)
                    Text(entry.timestamp, color = Muted, style = MaterialTheme.typography.labelSmall)
                    if (entry.detail.isNotBlank()) {
                        Text(entry.detail, color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(raw)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Скопировать TK-журнал")
        }
        Text("Журнал фиксирует только реально выполненную диагностику. Он не означает, что root был получен.",
            color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun FixScreen(modifier: Modifier = Modifier) {
    val fixes = listOf(
        Triple("LOG_BUFFER_SIZE_OFF", "Буфер системных логов отключён", "Настройки разработчика → Log buffer size → выбрать доступный размер."),
        Triple("LOG_BAR_NOT_DETECTED", "Компонент Log Bar не обнаружен", "Проверить наличие компонента и совместимость прошивки. Не считать отсутствие компонента доказанной ошибкой устройства."),
        Triple("PATCH_FAILED", "Операция обработки завершилась ошибкой", "Сохранить оригинальный лог, проверить версию приложения и совместимость. Не повторять неизвестную операцию вслепую."),
        Triple("TRIGGER_FAILED", "Не удалось выполнить триггер", "Сохранить полный журнал и проверить, поддерживается ли соответствующий компонент.")
    )
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Fix Center", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Каталог диагностических кодов. Записи — справочные шаблоны, пока не связаны с реальным установщиком.",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        fixes.forEach { (code, title, solution) ->
            Surface(color = Panel, shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(code, color = Warning, fontWeight = FontWeight.Bold)
                    Text(title, fontWeight = FontWeight.SemiBold)
                    Text("Решение: $solution", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun MoreScreen(modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Ещё", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Surface(color = Panel, shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("TempRoot 0.9", fontWeight = FontWeight.Bold)
                Text("KernelSU ecosystem first · диагностика · TK · Fix Center", color = Muted)
                Text("Поддержка KernelSU, KernelSU Next и SukiSU Ultra планируется через официальные совместимые интерфейсы.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Developer Pain Statistics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("−10", color = Danger, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black)
                Text("Сломанных стен", color = Muted)
                Divider(color = Stroke)
                StatLine("Нецензурных выражений", "∞")
                StatLine("Нервных клеток", "0% осталось")
                StatLine("Переписанных компонентов", "???")
                StatLine("Выпитого чая", "Недостаточно")
                Text("ERROR 404: DEVELOPER'S NERVES NOT FOUND",
                    color = Warning, style = MaterialTheme.typography.labelSmall)
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString("TempRoot Developer Stats\nBroken walls: -10\nSwear words: infinity\nDeveloper nerves: 404 not found"))
                }, modifier = Modifier.fillMaxWidth()) { Text("Скопировать статистику") }
            }
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted)
        Text(value, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Pill(text: String) {
    Surface(color = Color(0xFF20232B), shape = RoundedCornerShape(50),
        border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = Muted,
            style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = Panel, shape = RoundedCornerShape(22.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Stroke)) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("◈  $label", color = Muted, style = MaterialTheme.typography.bodyMedium)
            Text(value.ifBlank { "Недоступно" }, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
