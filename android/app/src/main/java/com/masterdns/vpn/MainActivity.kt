package com.masterdns.vpn

import android.Manifest
import android.app.Activity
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
    val logs by VpnManager.logEntries.collectAsState()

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
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(12.dp))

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
            modifier = Modifier.size(164.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = when {
                    isConnected -> Color(0xFF2E7D32)
                    isBusy -> Color(0xFFEF6C00)
                    else -> MaterialTheme.colorScheme.primary
                }
            )
        ) {
            Text(
                text = when {
                    isConnected -> "ОТКЛЮЧИТЬ"
                    isBusy -> "ОЖИДАНИЕ..."
                    else -> "ПОДКЛЮЧИТЬ"
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Статус: ${vpnState.name}  •  ${formatTime(durationSec)}",
            style = MaterialTheme.typography.titleSmall
        )

        if (activeResolvers.isNotEmpty()) {
            Text(
                text = "Активные DNS: ${activeResolvers.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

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

        Spacer(modifier = Modifier.height(12.dp))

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
                items(logs.takeLast(40).reversed(), key = { it.seq }) { entry ->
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
@Composable
private fun SpeedCard(title: String, speed: String, total: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(text = title, fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = speed, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(text = "Всего: $total", fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun ConfigTab(profile: ProfileEntity?, onSave: (ProfileEntity) -> Unit) {
    if (profile == null) return
    var domain by remember(profile.id) {
        mutableStateOf(profile.domains.removePrefix("[\"").removeSuffix("\"]"))
    }
    var encMethod by remember(profile.id) { mutableStateOf(profile.encryptionMethod.toString()) }
    var encKey by remember(profile.id) { mutableStateOf(profile.encryptionKey) }
    var strategy by remember(profile.id) { mutableStateOf(profile.resolverBalancingStrategy.toString()) }
    var dupCount by remember(profile.id) { mutableStateOf(profile.packetDuplicationCount.toString()) }
    var upComp by remember(profile.id) { mutableStateOf(profile.uploadCompression.toString()) }
    var downComp by remember(profile.id) { mutableStateOf(profile.downloadCompression.toString()) }
    var advancedJson by remember(profile.id) { mutableStateOf(profile.advancedJson) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Параметры туннеля", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

        OutlinedTextField(
            value = domain,
            onValueChange = { domain = it },
            label = { Text("NS-домен") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = encMethod,
            onValueChange = { encMethod = it },
            label = { Text("Метод шифрования (0=None, 1=XOR, 2=ChaCha20, 3=AES)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = encKey,
            onValueChange = { encKey = it },
            label = { Text("Ключ шифрования") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = strategy,
                onValueChange = { strategy = it },
                label = { Text("Стратегия (3=LossThenLatency)") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            OutlinedTextField(
                value = dupCount,
                onValueChange = { dupCount = it },
                label = { Text("Дубли пакетов") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = upComp,
                onValueChange = { upComp = it },
                label = { Text("Сжатие UP (0/1/2)") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            OutlinedTextField(
                value = downComp,
                onValueChange = { downComp = it },
                label = { Text("Сжатие DOWN (0/1/2)") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }
        OutlinedTextField(
            value = advancedJson,
            onValueChange = { advancedJson = it },
            label = { Text("Расширенные параметры (JSON)") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp),
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        )

        Button(
            onClick = {
                val cleanDomain = domain.trim()
                val jsonDomain = if (cleanDomain.startsWith("[")) cleanDomain else "[\"$cleanDomain\"]"
                onSave(
                    profile.copy(
                        domains = jsonDomain,
                        encryptionMethod = encMethod.trim().toIntOrNull() ?: profile.encryptionMethod,
                        encryptionKey = encKey.trim(),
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
            Text("Сохранить параметры")
        }
    }
}

@Composable
private fun ResolversTab(profile: ProfileEntity?, onSave: (ProfileEntity) -> Unit) {
    if (profile == null) return
    var resolversText by remember(profile.id) { mutableStateOf(profile.resolvers) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Список DNS-резолверов (строки с # игнорируются)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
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
            Text("Сохранить список резолверов")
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
