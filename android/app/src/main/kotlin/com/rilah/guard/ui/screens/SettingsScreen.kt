package com.rilah.guard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rilah.guard.data.AiConfigData
import com.rilah.guard.ui.GuardUiState
import com.rilah.guard.ui.theme.AccentCobalt
import com.rilah.guard.ui.theme.InkCard
import com.rilah.guard.ui.theme.InkHairline
import com.rilah.guard.ui.theme.MonoStyle
import com.rilah.guard.ui.theme.StatusCrit
import com.rilah.guard.ui.theme.StatusCritBg
import com.rilah.guard.ui.theme.StatusSafe
import com.rilah.guard.ui.theme.StatusSafeBg
import com.rilah.guard.ui.theme.TextMuted
import com.rilah.guard.ui.theme.TextPrimary
import com.rilah.guard.ui.theme.TextSecondary

private data class AiPreset(
    val label: String,
    val provider: String,
    val baseUrl: String,
    val defaultModel: String
)

private val AI_PRESETS = listOf(
    AiPreset("Token Harbor (9Router)", "openai_compatible", "http://127.0.0.1:20128/v1", "tokenharbor/deepseek-v4.1-flash:free"),
    AiPreset("Token Harbor Direct", "openai_compatible", "https://api.tokenharbor.ai/v1", "deepseek-v4.1-flash:free"),
    AiPreset("Command Code (VPS)", "commandcode_cli", "local-cli", "command-code-default"),
    AiPreset("Google Gemini", "gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash")
)

@Composable
fun SettingsScreen(
    state: GuardUiState,
    onSaveConnection: (url: String, token: String, biometric: Boolean) -> Unit,
    onSaveAiConfig: (cfg: AiConfigData, newApiKey: String, clearKey: Boolean) -> Unit,
    onFetchModels: () -> Unit,
    onTestAi: () -> Unit,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    var serverUrl by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var apiToken by remember(state.apiToken) { mutableStateOf(state.apiToken) }
    var biometric by remember(state.biometricEnabled) { mutableStateOf(state.biometricEnabled) }
    var showToken by remember { mutableStateOf(false) }

    var provider by remember { mutableStateOf(state.aiConfig.provider) }
    var baseUrl by remember { mutableStateOf(state.aiConfig.baseUrl) }
    var model by remember { mutableStateOf(state.aiConfig.model) }
    var newApiKey by remember { mutableStateOf("") }
    var showAiKey by remember { mutableStateOf(false) }
    var temperature by remember { mutableFloatStateOf(state.aiConfig.temperature) }
    var scanInterval by remember { mutableStateOf(state.aiConfig.autoScanIntervalMinutes.toString()) }
    var autonomyMode by remember { mutableStateOf(state.aiConfig.autonomyMode) }
    var telegramAlerts by remember { mutableStateOf(state.aiConfig.telegramAlerts) }
    var systemPrompt by remember { mutableStateOf(state.aiConfig.systemPrompt) }

    LaunchedEffect(state.aiConfig.updatedAt, state.aiConfig.model, state.aiConfig.provider) {
        provider = state.aiConfig.provider
        baseUrl = state.aiConfig.baseUrl
        model = state.aiConfig.model
        temperature = state.aiConfig.temperature
        scanInterval = state.aiConfig.autoScanIntervalMinutes.toString()
        autonomyMode = state.aiConfig.autonomyMode
        telegramAlerts = state.aiConfig.telegramAlerts
        if (state.aiConfig.systemPrompt.isNotBlank()) {
            systemPrompt = state.aiConfig.systemPrompt
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("Pengaturan & Model AI", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
        }

        // 1. VPS Connection Card
        item {
            Surface(
                color = InkCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InkHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Koneksi VPS & Keamanan Aplikasi", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("Server URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiToken,
                        onValueChange = { apiToken = it },
                        label = { Text("API Bearer Token (mulai rg_...)") },
                        singleLine = true,
                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    if (showToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "Toggle token",
                                    tint = TextMuted
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Kunci Biometrik / PIN", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            Text("Minta sidik jari atau kunci layar saat membuka Rilah Guard", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                        Switch(checked = biometric, onCheckedChange = { biometric = it })
                    }
                    Button(
                        onClick = { onSaveConnection(serverUrl, apiToken, biometric) },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCobalt),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Simpan Koneksi & Muat Data")
                    }
                }
            }
        }

        // 2. AI Model & API Modifier Card (Token Harbor, Command Code, Google)
        item {
            Surface(
                color = InkCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InkHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Modifikasi API & Model AI Penjaga VPS", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        "Preset khusus Token Harbor, Command Code (VPS), dan Google Gemini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AI_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = provider == preset.provider && baseUrl == preset.baseUrl,
                                onClick = {
                                    provider = preset.provider
                                    baseUrl = preset.baseUrl
                                    model = preset.defaultModel
                                },
                                label = { Text(preset.label, fontSize = 12.sp) }
                            )
                        }
                    }

                    Text("Mode Provider", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "openai_compatible" to "Token Harbor / OpenAI API",
                            "commandcode_cli" to "Command Code CLI (VPS)",
                            "gemini" to "Google Gemini REST"
                        ).forEach { (id, label) ->
                            FilterChip(
                                selected = provider == id,
                                onClick = { provider = id },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }

                    if (provider != "commandcode_cli") {
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("Base URL API") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            "Command Code CLI langsung memakai sesi akun Command Code yang sudah aktif di VPS rilah tanpa perlu API key.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusSafe
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it },
                            label = { Text("Nama Model AI") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = onFetchModels,
                            enabled = !state.isFetchingModels && state.apiToken.isNotBlank(),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            if (state.isFetchingModels) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentCobalt)
                            } else {
                                Text("List", color = TextPrimary)
                            }
                        }
                    }

                    if (state.availableModels.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.availableModels.forEach { mId ->
                                FilterChip(
                                    selected = model == mId,
                                    onClick = { model = mId },
                                    label = { Text(mId, style = MonoStyle.copy(fontSize = 11.sp)) }
                                )
                            }
                        }
                    }

                    if (provider != "commandcode_cli") {
                        OutlinedTextField(
                            value = newApiKey,
                            onValueChange = { newApiKey = it },
                            label = {
                                val hint = if (state.aiConfig.hasApiKey) "API Key baru (tersimpan: ${state.aiConfig.apiKeyMasked})" else "API Key (9Router / Token Harbor / Google)"
                                Text(hint)
                            },
                            singleLine = true,
                            visualTransformation = if (showAiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showAiKey = !showAiKey }) {
                                    Icon(
                                        if (showAiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = "Toggle API key",
                                        tint = TextMuted
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Temperature", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                            Text(String.format("%.2f", temperature), style = MonoStyle.copy(fontSize = 12.sp, color = TextPrimary))
                        }
                        Slider(
                            value = temperature,
                            onValueChange = { temperature = it },
                            valueRange = 0f..1f
                        )
                    }

                    OutlinedTextField(
                        value = scanInterval,
                        onValueChange = { scanInterval = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Interval auto-scan (menit, 0 = manual)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider(color = InkHairline)
                    Text("Mode Otonomi AI Guardian", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "semi_auto" to "Semi-Auto (Auto-Ban + Approval)",
                            "full_approval" to "Full Approval",
                            "monitor_only" to "Monitor Only"
                        ).forEach { (id, label) ->
                            FilterChip(
                                selected = autonomyMode == id,
                                onClick = { autonomyMode = id },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Kirim alert Telegram jika status PERHATIAN/KRITIS", style = MaterialTheme.typography.bodySmall, color = TextSecondary, modifier = Modifier.weight(1f))
                        Switch(checked = telegramAlerts, onCheckedChange = { telegramAlerts = it })
                    }

                    OutlinedTextField(
                        value = systemPrompt,
                        onValueChange = { systemPrompt = it },
                        label = { Text("System Prompt AI Guardian") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onTestAi,
                            enabled = !state.isTestingAi && state.apiToken.isNotBlank(),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (state.isTestingAi) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentCobalt)
                            } else {
                                Text("Tes Model AI", color = TextPrimary)
                            }
                        }
                        Button(
                            onClick = {
                                val intervalInt = scanInterval.toIntOrNull()?.coerceIn(0, 1440) ?: 60
                                onSaveAiConfig(
                                    state.aiConfig.copy(
                                        provider = provider,
                                        baseUrl = baseUrl,
                                        model = model,
                                        temperature = temperature,
                                        autonomyMode = autonomyMode,
                                        autoScanIntervalMinutes = intervalInt,
                                        telegramAlerts = telegramAlerts,
                                        systemPrompt = systemPrompt
                                    ),
                                    newApiKey,
                                    false
                                )
                                newApiKey = ""
                            },
                            enabled = !state.isSavingConfig && state.apiToken.isNotBlank(),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCobalt),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (state.isSavingConfig) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TextPrimary)
                            } else {
                                Text("Simpan ke VPS")
                            }
                        }
                    }

                    val testRes = state.aiTestResult
                    if (testRes != null) {
                        Surface(
                            color = if (testRes.ok) StatusSafeBg else StatusCritBg,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (testRes.ok) StatusSafe.copy(alpha = 0.4f) else StatusCrit.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    if (testRes.ok) "Koneksi AI berhasil (${testRes.latencyMs}ms)" else "Koneksi AI gagal",
                                    style = MonoStyle.copy(fontSize = 12.sp, color = if (testRes.ok) StatusSafe else StatusCrit)
                                )
                                Text(
                                    if (testRes.ok) testRes.reply else testRes.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. In-App Self-Update Card
        item {
            Surface(
                color = InkCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InkHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Pembaruan Aplikasi (OTA)", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "v${state.currentVersionName} (${state.currentVersionCode})",
                            style = MonoStyle.copy(fontSize = 12.sp, color = TextMuted)
                        )
                    }

                    val upd = state.updateInfo
                    if (state.hasNewerUpdate && upd != null) {
                        Text(
                            "Versi terbaru v${upd.versionName} tersedia (${String.format("%.1f", upd.apkSizeBytes / (1024.0 * 1024.0))} MB)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StatusSafe
                        )
                        if (upd.changelog.isNotBlank()) {
                            Text(upd.changelog, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                    } else {
                        Text(
                            "Aplikasi memeriksa pembaruan langsung dari VPS guard.rilah.site dengan verifikasi SHA-256.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }

                    if (state.isDownloadingUpdate) {
                        LinearProgressIndicator(
                            progress = { state.downloadProgress },
                            modifier = Modifier.fillMaxWidth(),
                            color = AccentCobalt
                        )
                        Text(
                            "Mengunduh & memverifikasi SHA-256: ${(state.downloadProgress * 100).toInt()}%",
                            style = MonoStyle.copy(fontSize = 11.sp, color = TextMuted)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCheckUpdate,
                            enabled = !state.isCheckingUpdate && !state.isDownloadingUpdate && state.apiToken.isNotBlank(),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (state.isCheckingUpdate) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentCobalt)
                            } else {
                                Text("Cek Update", color = TextPrimary)
                            }
                        }
                        if (state.hasNewerUpdate) {
                            Button(
                                onClick = onInstallUpdate,
                                enabled = !state.isDownloadingUpdate,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentCobalt),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Update Sekarang")
                            }
                        }
                    }
                }
            }
        }
    }
}
