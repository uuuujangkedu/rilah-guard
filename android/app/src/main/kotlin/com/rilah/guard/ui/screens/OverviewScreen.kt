package com.rilah.guard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rilah.guard.data.OverviewData
import com.rilah.guard.ui.GuardUiState
import com.rilah.guard.ui.theme.AccentCobalt
import com.rilah.guard.ui.theme.InkCard
import com.rilah.guard.ui.theme.InkHairline
import com.rilah.guard.ui.theme.InkRaised
import com.rilah.guard.ui.theme.MonoStyle
import com.rilah.guard.ui.theme.StatusCrit
import com.rilah.guard.ui.theme.StatusCritBg
import com.rilah.guard.ui.theme.StatusSafe
import com.rilah.guard.ui.theme.StatusSafeBg
import com.rilah.guard.ui.theme.StatusWarn
import com.rilah.guard.ui.theme.StatusWarnBg
import com.rilah.guard.ui.theme.TextMuted
import com.rilah.guard.ui.theme.TextPrimary
import com.rilah.guard.ui.theme.TextSecondary

@Composable
fun OverviewScreen(
    state: GuardUiState,
    onRefresh: () -> Unit,
    onScanAi: () -> Unit,
    onOpenActions: () -> Unit,
    onOpenSettings: () -> Unit,
    onRestartService: (String) -> Unit
) {
    var confirmService by remember { mutableStateOf<String?>(null) }

    if (confirmService != null) {
        val svc = confirmService!!
        AlertDialog(
            onDismissRequest = { confirmService = null },
            containerColor = InkCard,
            title = { Text("Restart $svc?", color = TextPrimary) },
            text = { Text("Service systemd $svc di VPS rilah akan direstart sekarang.", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmService = null
                        onRestartService(svc)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCobalt)
                ) { Text("Restart") }
            },
            dismissButton = {
                TextButton(onClick = { confirmService = null }) { Text("Batal", color = TextSecondary) }
            }
        )
    }

    if (state.apiToken.isBlank()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = InkCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InkHairline)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Security, contentDescription = null, tint = AccentCobalt, modifier = Modifier.size(28.dp))
                    Text("Hubungkan ke VPS Rilah Guard", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        "Masukkan URL server (https://guard.rilah.site) dan API Bearer Token di halaman Settings untuk mulai memantau keamanan VPS dan mengatur model AI.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Button(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCobalt),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Buka Settings")
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Rilah Guard", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    val subtitle = buildString {
                        append(state.overview?.vpsLabel ?: state.serverUrl)
                        if (state.lastSyncedLabel.isNotBlank()) {
                            append(" · ")
                            append(state.lastSyncedLabel)
                        }
                    }
                    Text(
                        subtitle,
                        style = MonoStyle.copy(fontSize = 12.sp, color = TextMuted)
                    )
                }
                IconButton(onClick = onRefresh, enabled = !state.isLoading) {
                    if (state.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentCobalt)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = TextSecondary)
                    }
                }
            }
        }

        val ov = state.overview
        if (ov != null) {
            if (ov.pendingApprovals > 0) {
                item {
                    Surface(
                        color = StatusWarnBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StatusWarn.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarn, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "${ov.pendingApprovals} usulan aksi AI menunggu persetujuan",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }
                            TextButton(onClick = onOpenActions) {
                                Text("Tinjau", color = StatusWarn)
                            }
                        }
                    }
                }
            }

            item {
                SecurityHeroCard(
                    ov = ov,
                    isScanning = state.isScanning,
                    onScanAi = onScanAi
                )
            }

            item {
                MetricsGrid(ov)
            }

            if (ov.domains.isNotEmpty()) {
                item {
                    DomainsCard(ov)
                }
            }

            item {
                ServicesCard(
                    ov = ov,
                    onRestartClick = { confirmService = it }
                )
            }
        } else if (!state.isLoading) {
            item {
                OutlinedButton(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Muat Ulang Data VPS", color = TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun SecurityHeroCard(
    ov: OverviewData,
    isScanning: Boolean,
    onScanAi: () -> Unit
) {
    val (accentColor, badgeBg) = when (ov.healthStatus) {
        "AMAN" -> StatusSafe to StatusSafeBg
        "PERHATIAN" -> StatusWarn to StatusWarnBg
        else -> StatusCrit to StatusCritBg
    }

    Surface(
        color = InkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, InkHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Skor keamanan VPS", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${ov.securityScore}",
                            style = MonoStyle.copy(fontSize = 36.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                        )
                        Text(
                            "/ 100",
                            style = MonoStyle.copy(fontSize = 14.sp, color = TextMuted),
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                }
                Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(accentColor))
                        Text(ov.healthStatus, style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = accentColor))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                InlineMeta("UFW", if (ov.ufwActive) "Aktif" else "Nonaktif", if (ov.ufwActive) StatusSafe else StatusCrit)
                InlineMeta("Fail2Ban", if (ov.fail2banActive) "${ov.currentlyBanned} ban" else "Off", if (ov.fail2banActive) StatusSafe else StatusCrit)
                InlineMeta("Mode AI", formatMode(ov.aiSummary.autonomyMode), AccentCobalt)
            }

            HorizontalDivider(color = InkHairline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Model AI aktif", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text(
                        "${ov.aiSummary.model} (${ov.aiSummary.provider})",
                        style = MonoStyle.copy(fontSize = 12.sp, color = TextSecondary)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onScanAi,
                    enabled = !isScanning,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCobalt),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TextPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Analisis...")
                    } else {
                        Text("Scan AI")
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineMeta(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(value, style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = color))
    }
}

@Composable
private fun MetricsGrid(ov: OverviewData) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                modifier = Modifier.weight(1f),
                label = "Load CPU (${ov.cpuCores} core)",
                value = String.format("%.2f", ov.load1m),
                sub = "5m: ${String.format("%.2f", ov.load5m)}"
            )
            StatTile(
                modifier = Modifier.weight(1f),
                label = "RAM terpakai",
                value = "${ov.ramPercent.toInt()}%",
                sub = "${ov.ramUsedMb.toInt()} / ${ov.ramTotalMb.toInt()} MB"
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                modifier = Modifier.weight(1f),
                label = "Disk root /",
                value = "${ov.diskPercent.toInt()}%",
                sub = "${ov.diskUsedGb} / ${ov.diskTotalGb} GB"
            )
            StatTile(
                modifier = Modifier.weight(1f),
                label = "SSH gagal (24 jam)",
                value = "${ov.sshFailed24h}",
                sub = "Update apt: ${ov.pendingUpdates}"
            )
        }
    }
}

@Composable
private fun StatTile(modifier: Modifier, label: String, value: String, sub: String) {
    Surface(
        modifier = modifier,
        color = InkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, InkHairline)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text(value, style = MonoStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium, color = TextPrimary))
            Text(sub, style = MonoStyle.copy(fontSize = 11.sp, color = TextSecondary))
        }
    }
}

@Composable
private fun DomainsCard(ov: OverviewData) {
    val uriHandler = LocalUriHandler.current
    val okCount = ov.domains.count { it.ok }

    Surface(
        color = InkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, InkHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Domain & Website VPS", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(
                    "$okCount/${ov.domains.size} aktif",
                    style = MonoStyle.copy(fontSize = 12.sp, color = if (okCount == ov.domains.size) StatusSafe else StatusWarn)
                )
            }

            ov.domains.forEachIndexed { idx, d ->
                if (idx > 0) HorizontalDivider(color = InkHairline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            runCatching { uriHandler.openUri("https://${d.domain}") }
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (d.ok) StatusSafe else StatusCrit)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                d.domain,
                                style = MonoStyle.copy(fontSize = 13.sp, color = TextPrimary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                d.target,
                                style = MonoStyle.copy(fontSize = 11.sp, color = TextMuted),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (d.statusCode > 0) "${d.statusCode}" else "ERR",
                            style = MonoStyle.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (d.ok) StatusSafe else StatusCrit
                            )
                        )
                        Icon(
                            Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = "Buka ${d.domain}",
                            tint = TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServicesCard(ov: OverviewData, onRestartClick: (String) -> Unit) {
    Surface(
        color = InkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, InkHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Layanan aktif VPS", style = MaterialTheme.typography.titleSmall, color = TextPrimary)

            ov.systemServices.forEach { svc ->
                val ok = svc.status == "active"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (ok) StatusSafe else StatusCrit)
                        )
                        Text(svc.name, style = MonoStyle.copy(fontSize = 13.sp, color = TextPrimary))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            svc.status,
                            style = MonoStyle.copy(fontSize = 12.sp, color = if (ok) TextSecondary else StatusCrit)
                        )
                        if (svc.name in ov.allowedServices) {
                            IconButton(
                                onClick = { onRestartClick(svc.name) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Outlined.RestartAlt, contentDescription = "Restart ${svc.name}", tint = TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            if (ov.pm2Processes.isNotEmpty()) {
                HorizontalDivider(color = InkHairline)
                Text("PM2 & Docker", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                ov.pm2Processes.forEach { p ->
                    val ok = p.status == "online"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (ok) StatusSafe else StatusCrit))
                            Text(p.name, style = MonoStyle.copy(fontSize = 12.sp, color = TextPrimary))
                        }
                        Text("${p.status} · ${p.memoryMb.toInt()} MB", style = MonoStyle.copy(fontSize = 11.sp, color = TextSecondary))
                    }
                }
                ov.dockerContainers.forEach { d ->
                    val ok = d.status.startsWith("Up", ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (ok) StatusSafe else StatusCrit))
                            Text("docker:${d.name}", style = MonoStyle.copy(fontSize = 12.sp, color = TextPrimary))
                        }
                        Text(d.status, style = MonoStyle.copy(fontSize = 11.sp, color = TextSecondary))
                    }
                }
            }
        }
    }
}

fun formatMode(mode: String): String = when (mode) {
    "monitor_only" -> "Monitor"
    "semi_auto" -> "Semi-Auto"
    "full_approval" -> "Approval"
    else -> mode
}
