package com.rilah.guard

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rilah.guard.data.SecurePrefs
import com.rilah.guard.ui.GuardViewModel
import com.rilah.guard.ui.screens.ActionsScreen
import com.rilah.guard.ui.screens.AiAnalystScreen
import com.rilah.guard.ui.screens.OverviewScreen
import com.rilah.guard.ui.screens.SettingsScreen
import com.rilah.guard.ui.theme.AccentCobalt
import com.rilah.guard.ui.theme.InkBackground
import com.rilah.guard.ui.theme.InkCard
import com.rilah.guard.ui.theme.InkDeepest
import com.rilah.guard.ui.theme.InkHairline
import com.rilah.guard.ui.theme.RilahGuardTheme
import com.rilah.guard.ui.theme.StatusCrit
import com.rilah.guard.ui.theme.StatusCritBg
import com.rilah.guard.ui.theme.StatusSafe
import com.rilah.guard.ui.theme.StatusSafeBg
import com.rilah.guard.ui.theme.TextMuted
import com.rilah.guard.ui.theme.TextPrimary
import com.rilah.guard.ui.theme.TextSecondary

class MainActivity : FragmentActivity() {

    private var unlockedState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = SecurePrefs(this)
        val needLock = prefs.biometricEnabled && canUseBiometric()
        unlockedState = !needLock
        if (needLock) {
            promptBiometric()
        }

        setContent {
            RilahGuardTheme {
                if (!unlockedState) {
                    LockScreen(onUnlockClick = { promptBiometric() })
                } else {
                    RilahGuardApp()
                }
            }
        }
    }

    private fun canUseBiometric(): Boolean {
        val bm = BiometricManager.from(this)
        val allowed = BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        return bm.canAuthenticate(allowed) == BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun promptBiometric() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlockedState = true
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Buka Rilah Guard")
            .setSubtitle("Verifikasi identitas untuk mengakses kontrol keamanan VPS")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }
}

@Composable
private fun LockScreen(onUnlockClick: () -> Unit) {
    Surface(color = InkBackground, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Surface(
                color = InkCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InkHairline)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = AccentCobalt, modifier = Modifier.size(32.dp))
                    Text("Rilah Guard Terkunci", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text("Gunakan sidik jari atau PIN perangkat untuk melanjutkan.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onUnlockClick,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCobalt)
                    ) {
                        Text("Buka Kunci")
                    }
                }
            }
        }
    }
}

@Composable
fun RilahGuardApp(vm: GuardViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    var selectedTab by remember { mutableIntStateOf(if (state.apiToken.isBlank()) 3 else 0) }
    val pendingCount = state.overview?.pendingApprovals ?: state.actions.count { it.status == "pending" }

    Scaffold(
        containerColor = InkBackground,
        bottomBar = {
            NavigationBar(containerColor = InkDeepest, tonalElevation = 0.dp) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = AccentCobalt,
                    selectedTextColor = TextPrimary,
                    indicatorColor = InkCard,
                    unselectedIconColor = TextMuted,
                    unselectedTextColor = TextMuted
                )
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Outlined.Dashboard, contentDescription = "Overview") },
                    label = { Text("Overview") },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (pendingCount > 0) {
                                    Badge { Text("$pendingCount") }
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.GppGood, contentDescription = "Actions")
                        }
                    },
                    label = { Text("Actions") },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = "AI") },
                    label = { Text("AI") },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Outlined.Tune, contentDescription = "Settings") },
                    label = { Text("Settings") },
                    colors = navColors
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val err = state.errorMessage
            val okMsg = state.statusBanner
            if (state.hasNewerUpdate && state.updateInfo != null) {
                Surface(
                    color = StatusSafeBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StatusSafe.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Update Rilah Guard v${state.updateInfo!!.versionName} tersedia",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { vm.downloadAndInstallUpdate() },
                            enabled = !state.isDownloadingUpdate
                        ) {
                            Text(if (state.isDownloadingUpdate) "${(state.downloadProgress * 100).toInt()}%" else "Update", color = StatusSafe)
                        }
                    }
                }
            }
            if (err != null || okMsg != null) {
                Surface(
                    color = if (err != null) StatusCritBg else StatusSafeBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (err != null) StatusCrit.copy(alpha = 0.4f) else StatusSafe.copy(alpha = 0.4f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            err ?: okMsg.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { vm.clearBanner() }) {
                            Text("Tutup", color = TextSecondary)
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (selectedTab) {
                    0 -> OverviewScreen(
                        state = state,
                        onRefresh = { vm.refreshAll() },
                        onScanAi = { vm.triggerAiScan() },
                        onOpenActions = { selectedTab = 1 },
                        onOpenSettings = { selectedTab = 3 },
                        onRestartService = { svc -> vm.runManualAction("restart_service", svc, "Restart manual dari Overview") }
                    )
                    1 -> ActionsScreen(
                        state = state,
                        onApprove = { vm.approveAction(it) },
                        onReject = { vm.rejectAction(it) },
                        onManualBan = { ip -> vm.runManualAction("ban_ip", ip, "Manual ban IP dari aplikasi Android") },
                        onManualUnban = { ip -> vm.runManualAction("unban_ip", ip, "Manual unban IP dari aplikasi Android") }
                    )
                    2 -> AiAnalystScreen(
                        state = state,
                        onTriggerScan = { vm.triggerAiScan() },
                        onSendChat = { vm.sendChatMessage(it) },
                        onClearChat = { vm.clearChat() }
                    )
                    3 -> SettingsScreen(
                        state = state,
                        onSaveConnection = { url, tok, bio -> vm.saveConnection(url, tok, bio) },
                        onSaveAiConfig = { cfg, key, clr -> vm.saveAiConfig(cfg, key, clr) },
                        onFetchModels = { vm.fetchAvailableModels() },
                        onTestAi = { vm.testAiConnection() },
                        onCheckUpdate = { vm.checkForAppUpdate(silent = false) },
                        onInstallUpdate = { vm.downloadAndInstallUpdate() }
                    )
                }
            }
        }
    }
}
