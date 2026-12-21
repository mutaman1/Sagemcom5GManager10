package com.example.sagemcom5g

import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val darkColors = darkColorScheme(
                primary = Color(0xFF10B981),
                background = Color(0xFF0F172A),
                surface = Color(0xFF1E293B)
            )
            MaterialTheme(colorScheme = darkColors) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SagemcomApp()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SagemcomApp() {
    val context = LocalContext.current
    val prefs = remember { RouterPrefs(context) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var signalStats by remember { mutableStateOf(SignalStats()) }
    var statusText by remember { mutableStateOf("في انتظار الاتصال بالراوتر...") }
    var debugTree by remember { mutableStateOf("") }
    var showDebugDialog by remember { mutableStateOf(false) }

    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
    }

    val bridge = remember {
        RouterWebBridge(
            webView = webView,
            onSignalUpdated = { stats -> signalStats = stats },
            onStatusMessage = { msg ->
                statusText = msg
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            },
            onDebugLog = { log ->
                debugTree = log
                showDebugDialog = true
            }
        )
    }

    LaunchedEffect(Unit) {
        bridge.init(prefs.routerIp)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Sagemcom F@st 5866T", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(statusText, fontSize = 12.sp, color = Color(0xFF94A3B8))
                    }
                },
                actions = {
                    IconButton(onClick = { bridge.refreshSignal() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "تحديث الإشارة", tint = Color(0xFF10B981))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF1E293B))
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF1E293B)) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Info, contentDescription = null) },
                    label = { Text("الإشارة والدمج") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Build, contentDescription = null) },
                    label = { Text("صفحة الراوتر") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("الإعدادات") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (selectedTab) {
                0 -> DashboardTab(
                    stats = signalStats,
                    onAutoLogin = { bridge.login(prefs.username, prefs.password) },
                    onRefresh = { bridge.refreshSignal() },
                    onApplyBands = { lte, nr -> bridge.lockBands(lte, nr) },
                    onResetBands = { bridge.lockBands(emptyList(), emptyList()) },
                    onInspectPaths = { bridge.dumpCellularTree() }
                )
                1 -> WebRouterTab(webView)
                2 -> SettingsTab(prefs) { newIp -> bridge.init(newIp) }
            }
        }

        if (showDebugDialog) {
            AlertDialog(
                onDismissRequest = { showDebugDialog = false },
                title = { Text("مسارات المودم (Cellular XPath)") },
                text = {
                    Column(modifier = Modifier.height(300.dp).verticalScroll(rememberScrollState())) {
                        Text(debugTree, fontSize = 11.sp)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showDebugDialog = false }) { Text("إغلاق") }
                }
            )
        }
    }
}

@Composable
fun DashboardTab(
    stats: SignalStats,
    onAutoLogin: () -> Unit,
    onRefresh: () -> Unit,
    onApplyBands: (List<String>, List<String>) -> Unit,
    onResetBands: () -> Unit,
    onInspectPaths: () -> Unit
) {
    val lteList = listOf("B1", "B3", "B7", "B8", "B20", "B28", "B38", "B40", "B41")
    val nrList = listOf("N1", "N3", "N28", "N41", "N77", "N78")

    val selectedLte = remember { mutableStateListOf<String>() }
    val selectedNr = remember { mutableStateListOf<String>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onAutoLogin,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
            ) {
                Text("تسجيل دخول تلقائي", color = Color.White, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = onRefresh, modifier = Modifier.weight(1f)) {
                Text("قراءة الإشارة")
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("حالة الشبكة: ${stats.networkMode}", color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                    Text("التردد: ${stats.activeBands}", color = Color.White, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = Color(0xFF334155))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SignalBox("RSRP", stats.rsrp)
                    SignalBox("SINR", stats.sinr)
                    SignalBox("RSRQ", stats.rsrq)
                }
            }
        }

        Text("دمج ترددات 4G LTE:", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
        BandGrid(bands = lteList, selected = selectedLte)

        Text("دمج ترددات 5G NR:", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
        BandGrid(bands = nrList, selected = selectedNr)

        Button(
            onClick = { onApplyBands(selectedLte.toList(), selectedNr.toList()) },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
        ) {
            Text("تطبيق ودمج الترددات المختارة", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }

        OutlinedButton(
            onClick = onResetBands,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("إعادة الترددات إلى الوضع التلقائي")
        }

        TextButton(onClick = onInspectPaths, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("فحص مسارات XPath الخاصة بنسخة الراوتر", color = Color(0xFF94A3B8), fontSize = 12.sp)
        }
    }
}

@Composable
fun SignalBox(label: String, value: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .background(Color(0xFF0F172A), RoundedCornerShape(10.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(label, fontSize = 12.sp, color = Color(0xFF94A3B8))
        Spacer(modifier = Modifier.height(4.dp))
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
fun BandGrid(bands: List<String>, selected: MutableList<String>) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier
            .fillMaxWidth()
            .height(((bands.size + 2) / 3 * 48).dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(bands) { band ->
            FilterChip(
                selected = band in selected,
                onClick = {
                    if (band in selected) {
                        selected.remove(band)
                    } else {
                        selected.add(band)
                    }
                },
                label = { Text(band, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFF10B981),
                    selectedLabelColor = Color.Black
                )
            )
        }
    }
}

@Composable
fun WebRouterTab(webView: WebView) {
    AndroidView(
        factory = { webView },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
fun SettingsTab(prefs: RouterPrefs, onIpChanged: (String) -> Unit) {
    var routerIp by remember { mutableStateOf(prefs.routerIp) }
    var username by remember { mutableStateOf(prefs.username) }
    var password by remember { mutableStateOf(prefs.password) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("إعدادات الاتصال", fontSize = 18.sp, fontWeight = FontWeight.Bold)

        OutlinedTextField(
            value = routerIp,
            onValueChange = { routerIp = it },
            label = { Text("عنوان الراوتر") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("اسم المستخدم") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("كلمة المرور") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )

        Button(
            onClick = {
                val normalizedIp = if (routerIp.startsWith("http://") || routerIp.startsWith("https://")) {
                    routerIp.trim().trimEnd('/')
                } else {
                    "http://${routerIp.trim().trimEnd('/')}"
                }
                prefs.routerIp = normalizedIp
                prefs.username = username
                prefs.password = password
                routerIp = normalizedIp
                onIpChanged(normalizedIp)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("حفظ وإعادة الاتصال")
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "يدعم التطبيق قراءة قيم الإشارة وفتح واجهة الراوتر من داخل التطبيق. يمكن تثبيت الترددات فقط إذا وفرت نسخة واجهة الراوتر مسارات تعديل معروفة وصلاحيات حساب المسؤول.",
                modifier = Modifier.padding(16.dp),
                color = Color(0xFFCBD5E1)
            )
        }
    }
}
