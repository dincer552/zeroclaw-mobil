package com.dincer552.zeroclawmobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.dincer552.zeroclawmobile.core.model.ConnectionState
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer
import com.dincer552.zeroclawmobile.feature.chat.ChatScreen
import com.dincer552.zeroclawmobile.feature.server.ServerScreen
import com.dincer552.zeroclawmobile.feature.server.ServerViewModel
import com.dincer552.zeroclawmobile.feature.tasks.TasksScreen

private val Ink = Color(0xFF090B10)
private val Panel = Color(0xFF151923)
private val PanelSoft = Color(0xFF1D2330)
private val Red = Color(0xFFFF304F)
private val Muted = Color(0xFF9AA3B2)
private val White = Color(0xFFF4F6FA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SshAppContainer.initialize(applicationContext)
        setContent { ZeroClawApp() }
    }
}

@Composable
private fun ZeroClawApp() {
    var tab by remember { mutableIntStateOf(0) }
    val serverViewModel: ServerViewModel = androidx.lifecycle.viewmodel.compose.viewModel()

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Red,
            onPrimary = White,
            background = Ink,
            onBackground = White,
            surface = Panel,
            onSurface = White,
            surfaceVariant = PanelSoft,
            onSurfaceVariant = Muted,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Ink) {
            Scaffold(
                containerColor = Ink,
                bottomBar = {
                    NavigationBar(containerColor = Panel) {
                        val labels = listOf("Ana sayfa", "Sunucu", "Chat", "Görevler")
                        val glyphs = listOf("⌂", "⌘", "›", "≡")
                        labels.forEachIndexed { index, label ->
                            NavigationBarItem(
                                selected = tab == index,
                                onClick = { tab = index },
                                icon = {
                                    Text(
                                        glyphs[index],
                                        color = if (tab == index) Red else Muted,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                },
                                label = { Text(label, fontSize = 10.sp, maxLines = 1) },
                            )
                        }
                    }
                },
            ) { padding ->
                when (tab) {
                    0 -> HomeScreen(Modifier.padding(padding), onSetup = { tab = 1 }, serverViewModel = serverViewModel)
                    1 -> ServerScreen(
                        modifier = Modifier.padding(padding),
                        viewModel = serverViewModel,
                    )
                    2 -> ChatScreen(viewModel = androidx.lifecycle.viewmodel.compose.viewModel())
                    else -> TasksScreen(viewModel = androidx.lifecycle.viewmodel.compose.viewModel())
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(modifier: Modifier = Modifier, onSetup: () -> Unit, serverViewModel: ServerViewModel) {
    val state by serverViewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { serverViewModel.load() }
    val profile = state.profiles.firstOrNull { it.isDefault } ?: state.profiles.firstOrNull()
    val runtime = profile?.let { state.runtime[it.id] }
    val statusLabel = when (val cs = runtime?.connectionState) {
        is ConnectionState.Connected -> "BAĞLI"
        is ConnectionState.Connecting -> "BAĞLANIYOR"
        is ConnectionState.AwaitingHostKeyConfirmation -> "HOST KEY ONAYI BEKLENİYOR"
        is ConnectionState.Failed -> "HATA"
        else -> if (profile == null) "SUNUCU YOK" else "BAĞLI DEĞİL"
    }
    val statusDetail = when (val cs = runtime?.connectionState) {
        is ConnectionState.Failed -> cs.reason
        else -> profile?.let { "${it.username}@${it.host}:${it.port}" } ?: "Henüz sunucu eklenmedi"
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(
                painter = painterResource(R.drawable.ic_zeroclaw_mark),
                contentDescription = "ZeroClaw mark",
                modifier = Modifier.size(58.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    "ZEROCLAW",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 1.2.sp,
                    color = White,
                )
                Text(
                    "M O B I L E",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.6.sp,
                    color = Red,
                )
            }
            Spacer(Modifier.weight(1f))
            Text("PREVIEW", color = Red, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Panel),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("KENDİ AGENT'IN. KENDİ SUNUCUN.", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text("ZeroClaw'ı cebinden yönet.", color = White, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
                Text(
                    "Kendi VM veya VPS sunucuna bağlan, ZeroClaw kurulumunu yönet ve agent görevlerini mobil cihazından takip et.",
                    color = Muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = onSetup,
                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = White),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Sunucu bağlantısını ayarla", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Text("DURUM", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = PanelSoft),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(16.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Sunucu bağlantısı", color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(profile?.name ?: "Henüz sunucu eklenmedi", color = White, fontSize = 11.sp)
                    Text(statusDetail, color = Muted, fontSize = 11.sp)
                    runtime?.zeroClawVersion?.let { Text("ZeroClaw sürümü: $it", color = Muted, fontSize = 11.sp) }
                }
                Text(statusLabel, color = if (statusLabel == "BAĞLI") Color(0xFF3DDC84) else Red, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        Text("UYGULAMA BÖLÜMLERİ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        FeatureRow("01", "Kurulum", "SSH ile sunucu ön kontrolü ve ZeroClaw kurulumu")
        FeatureRow("02", "Yapılandırma", "Provider, model ve API anahtarı ayarları")
        FeatureRow("03", "Agent", "Sohbet, görev geçmişi ve canlı aktivite")
        Text(
            "Sürüm 0.1.3 · Sunucu, SSH ve Gateway işlemleri Sunucu sekmesinden yönetilir.",
            color = Muted,
            fontSize = 10.sp,
            lineHeight = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun FeatureRow(number: String, title: String, description: String) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(number, color = Red, fontSize = 12.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(description, color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
            }
        }
    }
}
