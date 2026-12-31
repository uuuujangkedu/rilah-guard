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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rilah.guard.data.ActionRecord
import com.rilah.guard.ui.GuardUiState
import com.rilah.guard.ui.theme.AccentCobalt
import com.rilah.guard.ui.theme.InkCard
import com.rilah.guard.ui.theme.InkHairline
import com.rilah.guard.ui.theme.MonoStyle
import com.rilah.guard.ui.theme.StatusCrit
import com.rilah.guard.ui.theme.StatusSafe
import com.rilah.guard.ui.theme.StatusWarn
import com.rilah.guard.ui.theme.TextMuted
import com.rilah.guard.ui.theme.TextPrimary
import com.rilah.guard.ui.theme.TextSecondary

@Composable
fun ActionsScreen(
    state: GuardUiState,
    onApprove: (Int) -> Unit,
    onReject: (Int) -> Unit,
    onManualBan: (String) -> Unit,
    onManualUnban: (String) -> Unit
) {
    var ipInput by remember { mutableStateOf("") }
    val pending = state.actions.filter { it.status == "pending" }
    val history = state.actions.filter { it.status != "pending" }
    val bannedIps = state.events?.bannedIps ?: state.overview?.bannedIps.orEmpty()
    val attackers = state.events?.topAttackers ?: state.overview?.topAttackers.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Persetujuan & Firewall", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
        }

        // Pending Approvals
        item {
            Text(
                "Menunggu persetujuan (${pending.size})",
                style = MaterialTheme.typography.titleSmall,
                color = if (pending.isNotEmpty()) StatusWarn else TextSecondary
            )
        }

        if (pending.isEmpty()) {
            item {
                Surface(
                    color = InkCard,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, InkHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Tidak ada usulan aksi AI yang tertunda saat ini.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(pending, key = { it.id }) { act ->
                PendingActionCard(act, onApprove = { onApprove(act.id) }, onReject = { onReject(act.id) })
            }
        }

        // Manual IP Ban & Fail2Ban List
        item {
            Surface(
                color = InkCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InkHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Kontrol Firewall (Fail2Ban & UFW)", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = ipInput,
                            onValueChange = { ipInput = it },
                            label = { Text("IP publik target") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (ipInput.isNotBlank()) {
                                    onManualBan(ipInput.trim())
                                    ipInput = ""
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = StatusCrit)
                        ) {
                            Text("Ban")
                        }
                    }

                    if (bannedIps.isNotEmpty()) {
                        HorizontalDivider(color = InkHairline)
                        Text("IP terblokir (${bannedIps.size})", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        bannedIps.forEach { ip ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(ip, style = MonoStyle.copy(fontSize = 13.sp, color = TextPrimary))
                                TextButton(onClick = { onManualUnban(ip) }) {
                                    Text("Unban", color = AccentCobalt)
                                }
                            }
                        }
                    }

                    if (attackers.isNotEmpty()) {
                        HorizontalDivider(color = InkHairline)
                        Text("Percobaan SSH gagal 24 jam terakhir", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        attackers.take(6).forEach { att ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(att.ip, style = MonoStyle.copy(fontSize = 13.sp, color = TextPrimary))
                                    Text("${att.attempts} percobaan gagal", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                }
                                if (att.ip !in bannedIps) {
                                    OutlinedButton(
                                        onClick = { onManualBan(att.ip) },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text("Ban IP", color = StatusCrit, fontSize = 12.sp)
                                    }
                                } else {
                                    Text("Terblokir", style = MonoStyle.copy(fontSize = 11.sp, color = StatusSafe))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Audit Trail History
        item {
            Text("Riwayat aksi (${history.size})", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
        }
        items(history.take(20), key = { it.id }) { act ->
            HistoryActionCard(act)
        }
    }
}

@Composable
private fun PendingActionCard(act: ActionRecord, onApprove: () -> Unit, onReject: () -> Unit) {
    val riskColor = when (act.riskLevel) {
        "high" -> StatusCrit
        "medium" -> StatusWarn
        else -> AccentCobalt
    }
    Surface(
        color = InkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StatusWarn.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${act.actionType} → ${act.target}", style = MonoStyle.copy(fontSize = 13.sp, color = TextPrimary))
                Text("risiko ${act.riskLevel}", style = MonoStyle.copy(fontSize = 11.sp, color = riskColor))
            }
            Text(act.reason, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = onReject, shape = RoundedCornerShape(8.dp)) {
                    Text("Tolak", color = TextSecondary)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onApprove,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCobalt)
                ) {
                    Text("Setujui & Jalankan")
                }
            }
        }
    }
}

@Composable
private fun HistoryActionCard(act: ActionRecord) {
    val statusColor = when (act.status) {
        "executed" -> StatusSafe
        "rejected" -> TextMuted
        else -> StatusCrit
    }
    Surface(
        color = InkCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, InkHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${act.actionType} (${act.target})", style = MonoStyle.copy(fontSize = 12.sp, color = TextPrimary))
                Text("${act.source} · ${act.status}", style = MonoStyle.copy(fontSize = 11.sp, color = statusColor))
            }
            Text(act.reason, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            if (act.resultOutput.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(act.resultOutput.take(180), style = MonoStyle.copy(fontSize = 11.sp, color = TextMuted))
            }
        }
    }
}
