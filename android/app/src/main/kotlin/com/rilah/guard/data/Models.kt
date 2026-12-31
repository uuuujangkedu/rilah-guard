package com.rilah.guard.data

data class ServiceStatus(
    val name: String,
    val status: String,
    val kind: String,
    val restartable: Boolean
)

data class Pm2Process(
    val name: String,
    val status: String,
    val restarts: Int,
    val memoryMb: Double
)

data class DockerContainer(
    val name: String,
    val status: String,
    val image: String
)

data class DomainItem(
    val domain: String,
    val target: String,
    val statusCode: Int,
    val ok: Boolean
)

data class AttackerIp(
    val ip: String,
    val attempts: Int
)

data class AiSummary(
    val provider: String,
    val model: String,
    val autonomyMode: String,
    val hasApiKey: Boolean
)

data class OverviewData(
    val hostname: String,
    val vpsLabel: String,
    val healthStatus: String,
    val securityScore: Int,
    val cpuCores: Int,
    val load1m: Double,
    val load5m: Double,
    val uptimeSeconds: Long,
    val ramUsedMb: Double,
    val ramTotalMb: Double,
    val ramPercent: Double,
    val swapUsedMb: Double,
    val swapTotalMb: Double,
    val diskUsedGb: Double,
    val diskTotalGb: Double,
    val diskPercent: Double,
    val ufwActive: Boolean,
    val fail2banActive: Boolean,
    val currentlyBanned: Int,
    val bannedIps: List<String>,
    val sshFailed24h: Int,
    val topAttackers: List<AttackerIp>,
    val pendingUpdates: Int,
    val pendingApprovals: Int,
    val systemServices: List<ServiceStatus>,
    val userServices: List<ServiceStatus>,
    val pm2Processes: List<Pm2Process>,
    val dockerContainers: List<DockerContainer>,
    val domains: List<DomainItem>,
    val aiSummary: AiSummary,
    val latestScan: ScanRecord?,
    val allowedServices: List<String>
)

data class FindingItem(
    val severity: String,
    val title: String,
    val evidence: String,
    val recommendation: String
)

data class ScanRecord(
    val id: Int,
    val createdAt: String,
    val triggerType: String,
    val provider: String,
    val model: String,
    val status: String,
    val riskScore: Int,
    val summary: String,
    val findings: List<FindingItem>,
    val recommendations: List<String>,
    val latencyMs: Int
)

data class ActionRecord(
    val id: Int,
    val createdAt: String,
    val updatedAt: String,
    val source: String,
    val actionType: String,
    val target: String,
    val reason: String,
    val riskLevel: String,
    val status: String,
    val resultOutput: String
)

data class AiConfigData(
    val provider: String = "openai_compatible",
    val baseUrl: String = "http://127.0.0.1:20128/v1",
    val model: String = "gemini-2.5-flash",
    val hasApiKey: Boolean = false,
    val apiKeyMasked: String = "",
    val temperature: Float = 0.2f,
    val maxTokens: Int = 1200,
    val systemPrompt: String = "",
    val autonomyMode: String = "semi_auto",
    val autoScanIntervalMinutes: Int = 60,
    val telegramAlerts: Boolean = true,
    val updatedAt: String = ""
)

data class AiTestResult(
    val ok: Boolean,
    val provider: String,
    val model: String,
    val latencyMs: Int,
    val reply: String,
    val error: String
)

data class ChatMessageItem(
    val id: Int,
    val createdAt: String,
    val role: String,
    val content: String,
    val model: String
)

data class SecurityEventsData(
    val ufwActive: Boolean,
    val ufwRules: List<String>,
    val bannedIps: List<String>,
    val sshFailed24h: Int,
    val topAttackers: List<AttackerIp>,
    val recentFailed: List<String>,
    val monitorStatusLine: String
)
