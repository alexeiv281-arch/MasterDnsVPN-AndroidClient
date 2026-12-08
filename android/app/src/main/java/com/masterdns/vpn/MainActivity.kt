package com.masterdns.vpn

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.masterdns.vpn.data.local.ProfileEntity
import com.masterdns.vpn.data.repository.ProfileRepository
import com.masterdns.vpn.service.MasterDnsVpnService
import com.masterdns.vpn.ui.theme.MasterDnsVPNTheme
import com.masterdns.vpn.util.VpnManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var profileRepository: ProfileRepository

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        enableEdgeToEdge()
        setContent {
            MasterDnsVPNTheme {
                MinimalVpnApp(profileRepository = profileRepository)
            }
        }
    }
}
@Composable
private fun MinimalVpnApp(profileRepository: ProfileRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by profileRepository.getSelectedProfileFlow().collectAsState(initial = null)
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(profile) {
        if (profile == null) {
            scope.launch(Dispatchers.IO) {
                if (profileRepository.getSelectedProfile() == null) {
                    profileRepository.insertProfileAndSelectIfFirst(
                        ProfileEntity(
                            name = "Main DNS",
                            domains = "[\"https://example.com\"]",
                            encryptionMethod = 1,
                            encryptionKey = "",
                            resolvers = "195.208.4.1\n195.208.5.1\n# 77.88.8.8",
                            resolverBalancingStrategy = 3,
                            packetDuplicationCount = 2,
                            setupPacketDuplicationCount = 3,
                            downloadCompression = 1,
                            isSelected = true
                        )
                    )
                }
            }
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Text("⚡", fontSize = 18.sp) },
                    label = { Text("Главная") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Text("⚙️", fontSize = 18.sp) },
                    label = { Text("Параметры") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Text("🌐", fontSize = 18.sp) },
                    label = { Text("Резолверы") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Text("📋", fontSize = 18.sp) },
                    label = { Text("Логи") }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            when (selectedTab) {
                0 -> HomeTab(profile = profile)
                1 -> ConfigTab(
                    profile = profile,
                    onSave = { updated ->
                        scope.launch(Dispatchers.IO) {
                            profileRepository.updateProfile(updated)
                        }
                        Toast.makeText(context, "Параметры сохранены", Toast.LENGTH_SHORT).show()
                    }
                )
                2 -> ResolversTab(
                    profile = profile,
                    onSave = { updated ->
                        scope.launch(Dispatchers.IO) {
                            profileRepository.updateProfile(updated)
                        }
                        Toast.makeText(context, "Резолверы сохранены", Toast.LENGTH_SHORT).show()
                    }
                )
                3 -> LogsTab()
            }
        }
    }
}

@Composable
private fun HomeTab(profile: ProfileEntity?) {
    val context = LocalContext.current
    val vpnState by VpnManager.state.collectAsState()
    val downBps by VpnManager.downloadSpeedBps.collectAsState()
    val upBps by VpnManager.uploadSpeedBps.collectAsState()
    val downTotal by VpnManager.downloadTotalBytes.collectAsState()
    val upTotal by VpnManager.uploadTotalBytes.collectAsState()
    val durationSec by VpnManager.connectedDurationSeconds.collectAsState()
    val activeResolvers by VpnManager.activeResolvers.collectAsState()

    val startVpnAction = {
        val p = profile
        if (p != null) {
            val intent = Intent(context, MasterDnsVpnService::class.java).apply {
                action = MasterDnsVpnService.ACTION_CONNECT
                putExtra(MasterDnsVpnService.EXTRA_PROFILE_ID, p.id)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startVpnAction()
        }
    }

    val isConnected = vpnState == VpnManager.VpnState.CONNECTED
    val isBusy = vpnState == VpnManager.VpnState.CONNECTING || vpnState == VpnManager.VpnState.DISCONNECTING

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Button(
            onClick = {
                if (isConnected || isBusy) {
                    val stopIntent = Intent(context, MasterDnsVpnService::class.java).apply {
                        action = MasterDnsVpnService.ACTION_DISCONNECT
                    }
                    context.startService(stopIntent)
                } else {
                    val prep = VpnService.prepare(context)
                    if (prep != null) {
                        vpnPrepareLauncher.launch(prep)
                    } else {
                        startVpnAction()
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = when {
                    isConnected -> Color(0xFF2E7D32)
                    isBusy -> Color(0xFFEF6C00)
                    else -> MaterialTheme.colorScheme.primary
                }
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(
                            color = if (isConnected) Color(0xFFA5D6A7) else Color.White,
                            shape = CircleShape
                        )
                )
                Text(
                    text = when {
                        isConnected -> "ПОДКЛЮЧЕНО"
                        isBusy -> "СОЕДИНЕНИЕ..."
                        else -> "ПОДКЛЮЧИТЬ"
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Время сессии: ${formatTime(durationSec)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (activeResolvers.isNotEmpty())
                        "Активные DNS: ${activeResolvers.joinToString(", ")}"
                    else
                        "Активные DNS: ожидание запуска",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SpeedCard(
                title = "ЗАГРУЗКА (DOWN)",
                speed = formatSpeed(downBps),
                total = formatBytes(downTotal),
                modifier = Modifier.weight(1f)
            )
            SpeedCard(
                title = "ОТПРАВКА (UP)",
                speed = formatSpeed(upBps),
                total = formatBytes(upTotal),
                modifier = Modifier.weight(1f)
            )
        }
    }
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Ядро MasterDnsVPN: ${context.getString(R.string.core_build_info)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary
        )
}
@Composable
private fun SpeedCard(title: String, speed: String, total: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(16.dp)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(text = title, fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = speed, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(text = "Всего: $total", fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun HelpRow(
    helpTitle: String,
    helpText: String,
    onShowHelp: (String, String) -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
        FilledTonalIconButton(
            onClick = { onShowHelp(helpTitle, helpText) },
            modifier = Modifier.size(40.dp)
        ) {
            Text("?", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
private fun ConfigTab(profile: ProfileEntity?, onSave: (ProfileEntity) -> Unit) {
    if (profile == null) return
    var domain by remember(profile.id) {
        mutableStateOf(
            profile.domains
                .removePrefix("[\"")
                .removeSuffix("\"]")
                .removePrefix("https://")
                .removePrefix("http://")
        )
    }
    var encKey by remember(profile.id) { mutableStateOf(profile.encryptionKey) }
    var keyVisible by remember { mutableStateOf(false) }
    var encMethod by remember(profile.id) { mutableStateOf(profile.encryptionMethod.toString()) }
    var strategy by remember(profile.id) { mutableStateOf(profile.resolverBalancingStrategy.toString()) }
    var dupCount by remember(profile.id) { mutableStateOf(profile.packetDuplicationCount.toString()) }
    var upComp by remember(profile.id) { mutableStateOf(profile.uploadCompression.toString()) }
    var downComp by remember(profile.id) { mutableStateOf(profile.downloadCompression.toString()) }
    var advancedJson by remember(profile.id) { mutableStateOf(profile.advancedJson) }
    var helpDialog by remember { mutableStateOf<Pair<String, String>?>(null) }

    helpDialog?.let { (title, text) ->
        AlertDialog(
            onDismissRequest = { helpDialog = null },
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = { Text(text, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { helpDialog = null }) { Text("Понятно") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Настройки туннеля", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

        HelpRow(
            helpTitle = "NS-домен",
            helpText = "Ваш делегированный субдомен без https:// и слешей.\nНапример: https://example.com",
            onShowHelp = { t, m -> helpDialog = t to m }
        ) {
            OutlinedTextField(
                value = domain,
                onValueChange = { domain = it.removePrefix("https://").removePrefix("http://") },
                label = { Text("NS-домен") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }

        HelpRow(
            helpTitle = "Ключ шифрования",
            helpText = "Секретный ключ из файла encrypt_key.txt на вашем сервере. Должен совпадать символ в символ.",
            onShowHelp = { t, m -> helpDialog = t to m }
        ) {
            OutlinedTextField(
                value = encKey,
                onValueChange = { encKey = it },
                label = { Text("Ключ шифрования") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { keyVisible = !keyVisible }) {
                        Text(if (keyVisible) "🙈" else "👁️")
                    }
                }
            )
        }

        HelpRow(
            helpTitle = "Метод шифрования",
            helpText = "0 — Без шифрования\n1 — XOR (быстрый)\n2 — ChaCha20 (рекомендуется)\n3 — AES-128-GCM\n4 — AES-192-GCM\n5 — AES-256-GCM\nДолжен совпадать с сервером.",
            onShowHelp = { t, m -> helpDialog = t to m }
        ) {
            OutlinedTextField(
                value = encMethod,
                onValueChange = { encMethod = it },
                label = { Text("Метод шифрования") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }

        HelpRow(
            helpTitle = "Стратегия DNS",
            helpText = "0 — Случайный\n1 — По очереди (Round-Robin)\n2 — Минимальный пинг\n3 — Потери + пинг (LossThenLatency — лучше всего для 4G+)",
            onShowHelp = { t, m -> helpDialog = t to m }
        ) {
            OutlinedTextField(
                value = strategy,
                onValueChange = { strategy = it },
                label = { Text("Стратегия DNS") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }

        HelpRow(
            helpTitle = "Дубли пакетов",
            helpText = "Сколько раз отправлять каждый пакет (1–5).\n1 — максимальная скорость на чистой сети.\n2 — оптимально для мобильного 4G+.",
            onShowHelp = { t, m -> helpDialog = t to m }
        ) {
            OutlinedTextField(
                value = dupCount,
                onValueChange = { dupCount = it },
                label = { Text("Дубли пакетов") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }

        HelpRow(
            helpTitle = "Сжатие трафика",
            helpText = "0 — Выключено (Off)\n1 — Zstd (лучше всего для Download)\n2 — LZ4 (сверхбыстрое)\n3 — Zlib\nРекомендуется: UP = 0, DOWN = 1.",
            onShowHelp = { t, m -> helpDialog = t to m }
        ) {
            OutlinedTextField(
                value = upComp,
                onValueChange = { upComp = it },
                label = { Text("Сжатие UP") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            OutlinedTextField(
                value = downComp,
                onValueChange = { downComp = it },
                label = { Text("Сжатие DOWN") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }

        HelpRow(
            helpTitle = "Расширенный JSON",
            helpText = "Дополнительные параметры ядра в формате JSON (например, MAX_UPLOAD_MTU или FAST_START). Оставьте {}, чтобы работали автонастройки.",
            onShowHelp = { t, m -> helpDialog = t to m }
        ) {
            OutlinedTextField(
                value = advancedJson,
                onValueChange = { advancedJson = it },
                label = { Text("Доп. параметры (JSON)") },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 90.dp),
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            )
        }

        Button(
            onClick = {
                val cleanDomain = domain.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
                val jsonDomain = if (cleanDomain.startsWith("[")) cleanDomain else "[\"$cleanDomain\"]"
                onSave(
                    profile.copy(
                        domains = jsonDomain,
                        encryptionKey = encKey.trim(),
                        encryptionMethod = encMethod.trim().toIntOrNull() ?: profile.encryptionMethod,
                        resolverBalancingStrategy = strategy.trim().toIntOrNull() ?: profile.resolverBalancingStrategy,
                        packetDuplicationCount = dupCount.trim().toIntOrNull() ?: profile.packetDuplicationCount,
                        uploadCompression = upComp.trim().toIntOrNull() ?: profile.uploadCompression,
                        downloadCompression = downComp.trim().toIntOrNull() ?: profile.downloadCompression,
                        advancedJson = advancedJson.trim().ifEmpty { "{}" }
                    )
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Сохранить настройки")
        }
    }
}
@Composable
private fun ResolversTab(profile: ProfileEntity?, onSave: (ProfileEntity) -> Unit) {
    if (profile == null) return
    var resolversText by remember(profile.id) { mutableStateOf(profile.resolvers) }
    var showHelp by remember { mutableStateOf(false) }

    val activeCount = remember(resolversText) {
        resolversText.lines().count { line ->
            val trimmed = line.trim()
            trimmed.isNotEmpty() && !trimmed.startsWith("#")
        }
    }

    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text("DNS-резолверы", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "По одному IP-адресу на строку (при необходимости с портом, например 195.208.5.1:53).\n" +
                    "Строки, начинающиеся с #, игнорируются и служат как заметки или резерв.",
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showHelp = false }) { Text("Понятно") }
            }
        )
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Активных DNS: $activeCount",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            FilledTonalIconButton(
                onClick = { showHelp = true },
                modifier = Modifier.size(40.dp)
            ) {
                Text("?", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }

        OutlinedTextField(
            value = resolversText,
            onValueChange = { resolversText = it },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
        )

        Button(
            onClick = { onSave(profile.copy(resolvers = resolversText)) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Сохранить резолверы")
        }
    }
}

@Composable
private fun LogsTab() {
    val context = LocalContext.current
    val logs by VpnManager.logEntries.collectAsState()
    var clearedUpToSeq by remember { mutableLongStateOf(0L) }

    val visibleLogs = remember(logs, clearedUpToSeq) {
        logs.filter { it.seq > clearedUpToSeq }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val textToCopy = visibleLogs.joinToString("\n") { it.line }
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("MasterDnsVPN Logs", textToCopy))
                    Toast.makeText(context, "Лог скопирован (${visibleLogs.size} строк)", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Копировать")
            }
            OutlinedButton(
                onClick = {
                    clearedUpToSeq = logs.lastOrNull()?.seq ?: clearedUpToSeq
                    Toast.makeText(context, "Экран логов очищен", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Очистить")
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF121417)
        ) {
            LazyColumn(
                modifier = Modifier.padding(10.dp),
                reverseLayout = true
            ) {
                items(visibleLogs.reversed(), key = { it.seq }) { entry ->
                    Text(
                        text = entry.line,
                        color = Color(0xFFD0D7DE),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

private fun formatSpeed(bytesPerSec: Long): String {
    val bitsPerSec = bytesPerSec * 8.0
    return when {
        bitsPerSec >= 1_000_000 -> String.format("%.2f Мбит/с", bitsPerSec / 1_000_000.0)
        bitsPerSec >= 1_000 -> String.format("%.0f Кбит/с", bitsPerSec / 1_000.0)
        else -> "$bytesPerSec Б/с"
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1_048_576 -> String.format("%.1f МБ", bytes / 1_048_576.0)
        bytes >= 1024 -> String.format("%.0f КБ", bytes / 1024.0)
        else -> "$bytes Б"
    }
}

private fun formatTime(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return String.format("%02d:%02d:%02d", h, m, s)
}
