package com.rilah.guard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rilah.guard.data.ScanRecord
import com.rilah.guard.ui.GuardUiState
import com.rilah.guard.ui.theme.AccentCobalt
import com.rilah.guard.ui.theme.AccentCobaltMuted
import com.rilah.guard.ui.theme.InkCard
import com.rilah.guard.ui.theme.InkHairline
import com.rilah.guard.ui.theme.InkRaised
import com.rilah.guard.ui.theme.MonoStyle
import com.rilah.guard.ui.theme.StatusCrit
import com.rilah.guard.ui.theme.StatusSafe
import com.rilah.guard.ui.theme.StatusWarn
import com.rilah.guard.ui.theme.TextMuted
import com.rilah.guard.ui.theme.TextPrimary
import com.rilah.guard.ui.theme.TextSecondary

@Composable
fun AiAnalystScreen(
    state: GuardUiState,
    onTriggerScan: () -> Unit,
    onSendChat: (String) -> Unit,
    onClearChat: () -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) }
    var promptInput by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("AI Security Guardian", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                Text(
                    "${state.aiConfig.model} · ${state.aiConfig.provider}",
                    style = MonoStyle.copy(fontSize = 11.sp, color = TextMuted)
                )
            }
            if (subTab == 1 && state.chatMessages.isNotEmpty()) {
                IconButton(onClick = onClearChat) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Bersihkan chat", tint = TextMuted)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf("Audit AI", "Tanya AI").forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2)
                ) {
                    Text(label)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (subTab == 0) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Button(
                        onClick = onTriggerScan,
                        enabled = !state.isScanning,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCobalt),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TextPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Menjalankan audit keamanan AI...")
                        } else {
                            Text("Jalankan Audit Keamanan AI Sekarang")
                        }
                    }
                }

                if (state.scans.isEmpty()) {
                    item {
                        Surface(
                            color = InkCard,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, InkHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Belum ada hasil audit AI. Pastikan API & Model AI sudah diatur di tab Settings lalu tekan tombol Scan di atas.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(state.scans, key = { it.id }) { scan ->
                        ScanRecordCard(scan)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.chatMessages.isEmpty()) {
                    item {
                        Surface(
                            color = InkCard,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, InkHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Tanyakan apa saja tentang kondisi keamanan VPS rilah (mis. \"Apakah ada IP mencurigakan hari ini?\" atau \"Cek penggunaan RAM dan port terbuka\"). AI otomatis menerima konteks live server.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(state.chatMessages, key = { it.id }) { msg ->
                        val isUser = msg.role == "user"
                        Surface(
                            color = if (isUser) AccentCobaltMuted else InkCard,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (isUser) AccentCobalt.copy(alpha = 0.4f) else InkHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    if (isUser) "Anda" else "AI Guardian (${msg.model})",
                                    style = MonoStyle.copy(fontSize = 11.sp, color = if (isUser) AccentCobalt else TextMuted)
                                )
                                Text(msg.content, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = promptInput,
                    onValueChange = { promptInput = it },
                    placeholder = { Text("Tanya analisis log / ancaman VPS...") },
                    modifier = Modifier.weight(1f),
                    maxLines = 3
                )
                IconButton(
                    onClick = {
                        if (promptInput.isNotBlank()) {
                            onSendChat(promptInput)
                            promptInput = ""
                        }
                    },
                    enabled = !state.isSendingChat && promptInput.isNotBlank()
                ) {
                    if (state.isSendingChat) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentCobalt)
                    } else {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Kirim", tint = AccentCobalt)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanRecordCard(scan: ScanRecord) {
    val statusColor = when (scan.status) {
        "AMAN" -> StatusSafe
        "PERHATIAN" -> StatusWarn
        else -> StatusCrit
    }
    Surface(
        color = InkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, InkHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${scan.status} · Risiko ${scan.riskScore}/100", style = MonoStyle.copy(fontSize = 13.sp, color = statusColor))
                Text("${scan.model} · ${scan.latencyMs}ms", style = MonoStyle.copy(fontSize = 11.sp, color = TextMuted))
            }
            Text(scan.summary, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)

            if (scan.findings.isNotEmpty()) {
                HorizontalDivider(color = InkHairline)
                scan.findings.forEach { f ->
                    val sevColor = when (f.severity.lowercase()) {
                        "critical", "high" -> StatusCrit
                        "medium" -> StatusWarn
                        else -> TextSecondary
                    }
                    Surface(color = InkRaised, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("[${f.severity.uppercase()}] ${f.title}", style = MonoStyle.copy(fontSize = 12.sp, color = sevColor))
                            if (f.evidence.isNotBlank()) {
                                Text(f.evidence, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            if (f.recommendation.isNotBlank()) {
                                Text("Saran: ${f.recommendation}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            }
                        }
                    }
                }
            }
            Text(scan.createdAt, style = MonoStyle.copy(fontSize = 10.sp, color = TextMuted))
        }
    }
}
