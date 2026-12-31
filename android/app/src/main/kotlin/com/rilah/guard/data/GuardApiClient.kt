package com.rilah.guard.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class GuardApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private suspend fun requestJson(
        baseUrl: String,
        token: String,
        path: String,
        method: String = "GET",
        bodyObj: JSONObject? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) throw IOException("Server URL belum diisi.")
        val builder = Request.Builder()
            .url("$cleanBase$path")
            .header("Accept", "application/json")
        if (token.isNotBlank()) {
            builder.header("Authorization", "Bearer ${token.trim()}")
        }
        val body = bodyObj?.toString()?.toRequestBody(jsonType)
        when (method) {
            "POST" -> builder.post(body ?: "{}".toRequestBody(jsonType))
            "PUT" -> builder.put(body ?: "{}".toRequestBody(jsonType))
            "DELETE" -> builder.delete()
            else -> builder.get()
        }
        client.newCall(builder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val detail = try {
                    JSONObject(raw).optString("detail", raw)
                } catch (_: Exception) {
                    raw
                }
                throw IOException("HTTP ${resp.code}: ${detail.ifBlank { resp.message }}")
            }
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }
    }

    suspend fun fetchOverview(baseUrl: String, token: String): OverviewData {
        val j = requestJson(baseUrl, token, "/api/v1/overview")
        val cpu = j.optJSONObject("cpu") ?: JSONObject()
        val mem = j.optJSONObject("memory") ?: JSONObject()
        val disk = j.optJSONObject("disk") ?: JSONObject()
        val ufw = j.optJSONObject("ufw") ?: JSONObject()
        val f2b = j.optJSONObject("fail2ban") ?: JSONObject()
        val ssh = j.optJSONObject("ssh_summary") ?: JSONObject()
        val services = j.optJSONObject("services") ?: JSONObject()
        val ai = j.optJSONObject("ai_summary") ?: JSONObject()

        return OverviewData(
            hostname = j.optString("hostname", ""),
            vpsLabel = j.optString("vps_label", "VPS"),
            healthStatus = j.optString("health_status", "AMAN"),
            securityScore = j.optInt("security_score", 0),
            cpuCores = cpu.optInt("cpu_cores", 1),
            load1m = cpu.optDouble("load_1m", 0.0),
            load5m = cpu.optDouble("load_5m", 0.0),
            uptimeSeconds = cpu.optLong("uptime_seconds", 0L),
            ramUsedMb = mem.optDouble("ram_used_mb", 0.0),
            ramTotalMb = mem.optDouble("ram_total_mb", 0.0),
            ramPercent = mem.optDouble("ram_percent", 0.0),
            swapUsedMb = mem.optDouble("swap_used_mb", 0.0),
            swapTotalMb = mem.optDouble("swap_total_mb", 0.0),
            diskUsedGb = disk.optDouble("disk_used_gb", 0.0),
            diskTotalGb = disk.optDouble("disk_total_gb", 0.0),
            diskPercent = disk.optDouble("disk_percent", 0.0),
            ufwActive = ufw.optBoolean("active", false),
            fail2banActive = f2b.optBoolean("active", false),
            currentlyBanned = f2b.optInt("currently_banned", 0),
            bannedIps = f2b.optJSONArray("banned_ips").toStringList(),
            sshFailed24h = ssh.optInt("failed_count_24h", 0),
            topAttackers = ssh.optJSONArray("top_attackers").toAttackerList(),
            pendingUpdates = j.optInt("pending_updates", 0),
            pendingApprovals = j.optInt("pending_approvals", 0),
            systemServices = services.optJSONArray("system").toServiceList(),
            userServices = services.optJSONArray("user").toServiceList(),
            pm2Processes = services.optJSONArray("pm2").toPm2List(),
            dockerContainers = services.optJSONArray("docker").toDockerList(),
            domains = j.optJSONArray("domains").toDomainList(),
            aiSummary = AiSummary(
                provider = ai.optString("provider", "openai_compatible"),
                model = ai.optString("model", "-"),
                autonomyMode = ai.optString("autonomy_mode", "semi_auto"),
                hasApiKey = ai.optBoolean("has_api_key", false)
            ),
            latestScan = j.optJSONObject("latest_scan")?.let { parseScan(it) },
            allowedServices = j.optJSONArray("allowed_services").toStringList()
        )
    }

    suspend fun fetchEvents(baseUrl: String, token: String): SecurityEventsData {
        val j = requestJson(baseUrl, token, "/api/v1/security/events")
        val ufw = j.optJSONObject("ufw") ?: JSONObject()
        val f2b = j.optJSONObject("fail2ban") ?: JSONObject()
        val ssh = j.optJSONObject("ssh") ?: JSONObject()
        val mon = j.optJSONObject("monitor_report") ?: JSONObject()
        return SecurityEventsData(
            ufwActive = ufw.optBoolean("active", false),
            ufwRules = ufw.optJSONArray("rules").toStringList(),
            bannedIps = f2b.optJSONArray("banned_ips").toStringList(),
            sshFailed24h = ssh.optInt("failed_count_24h", 0),
            topAttackers = ssh.optJSONArray("top_attackers").toAttackerList(),
            recentFailed = ssh.optJSONArray("recent_failed").toStringList(),
            monitorStatusLine = mon.optString("status_line", "")
        )
    }

    suspend fun fetchActions(baseUrl: String, token: String): List<ActionRecord> {
        val j = requestJson(baseUrl, token, "/api/v1/actions?limit=50")
        val arr = j.optJSONArray("actions") ?: JSONArray()
        return List(arr.length()) { idx -> parseAction(arr.getJSONObject(idx)) }
    }

    suspend fun approveAction(baseUrl: String, token: String, id: Int): Pair<Boolean, ActionRecord> {
        val j = requestJson(baseUrl, token, "/api/v1/actions/$id/approve", method = "POST")
        return j.optBoolean("ok", false) to parseAction(j.getJSONObject("action"))
    }

    suspend fun rejectAction(baseUrl: String, token: String, id: Int): ActionRecord {
        val j = requestJson(baseUrl, token, "/api/v1/actions/$id/reject", method = "POST")
        return parseAction(j.getJSONObject("action"))
    }

    suspend fun runManualAction(
        baseUrl: String,
        token: String,
        actionType: String,
        target: String,
        reason: String
    ): Pair<Boolean, ActionRecord> {
        val payload = JSONObject()
            .put("action_type", actionType)
            .put("target", target)
            .put("reason", reason)
        val j = requestJson(baseUrl, token, "/api/v1/actions/manual", method = "POST", bodyObj = payload)
        return j.optBoolean("ok", false) to parseAction(j.getJSONObject("action"))
    }

    suspend fun fetchAiConfig(baseUrl: String, token: String): AiConfigData {
        val j = requestJson(baseUrl, token, "/api/v1/ai-config")
        return parseAiConfig(j)
    }

    suspend fun updateAiConfig(
        baseUrl: String,
        token: String,
        cfg: AiConfigData,
        newApiKey: String,
        clearApiKey: Boolean
    ): AiConfigData {
        val payload = JSONObject()
            .put("provider", cfg.provider)
            .put("base_url", cfg.baseUrl.trim())
            .put("model", cfg.model.trim())
            .put("temperature", cfg.temperature.toDouble())
            .put("max_tokens", cfg.maxTokens)
            .put("system_prompt", cfg.systemPrompt)
            .put("autonomy_mode", cfg.autonomyMode)
            .put("auto_scan_interval_minutes", cfg.autoScanIntervalMinutes)
            .put("telegram_alerts", cfg.telegramAlerts)
            .put("clear_api_key", clearApiKey)
        if (newApiKey.isNotBlank()) {
            payload.put("api_key", newApiKey.trim())
        }
        val j = requestJson(baseUrl, token, "/api/v1/ai-config", method = "PUT", bodyObj = payload)
        return parseAiConfig(j)
    }

    suspend fun testAiConfig(baseUrl: String, token: String): AiTestResult {
        val j = requestJson(baseUrl, token, "/api/v1/ai-config/test", method = "POST")
        return AiTestResult(
            ok = j.optBoolean("ok", false),
            provider = j.optString("provider", ""),
            model = j.optString("model", ""),
            latencyMs = j.optInt("latency_ms", 0),
            reply = j.optString("reply", ""),
            error = j.optString("error", "")
        )
    }

    suspend fun fetchAvailableModels(baseUrl: String, token: String): Pair<List<String>, String> {
        val j = requestJson(baseUrl, token, "/api/v1/ai-config/models")
        val models = j.optJSONArray("models").toStringList()
        val err = j.optString("error", "")
        return models to err
    }

    suspend fun fetchAppUpdate(baseUrl: String, token: String): AppUpdateInfo {
        val j = requestJson(baseUrl, token, "/api/v1/app/update")
        return AppUpdateInfo(
            available = j.optBoolean("available", false),
            versionCode = j.optInt("version_code", 0),
            versionName = j.optString("version_name", ""),
            changelog = j.optString("changelog", ""),
            sha256 = j.optString("sha256", ""),
            apkSizeBytes = j.optLong("apk_size_bytes", 0L),
            downloadPath = j.optString("download_path", "/api/v1/app/update/apk")
        )
    }

    suspend fun fetchScans(baseUrl: String, token: String): List<ScanRecord> {
        val j = requestJson(baseUrl, token, "/api/v1/ai/scans?limit=15")
        val arr = j.optJSONArray("scans") ?: JSONArray()
        return List(arr.length()) { idx -> parseScan(arr.getJSONObject(idx)) }
    }

    suspend fun triggerAiScan(baseUrl: String, token: String): ScanRecord {
        val j = requestJson(baseUrl, token, "/api/v1/ai/scan", method = "POST")
        return ScanRecord(
            id = j.optInt("scan_id", 0),
            createdAt = "Baru saja",
            triggerType = "manual",
            provider = j.optString("provider", ""),
            model = j.optString("model", ""),
            status = j.optString("status", "AMAN"),
            riskScore = j.optInt("risk_score", 0),
            summary = j.optString("summary", ""),
            findings = j.optJSONArray("findings").toFindingList(),
            recommendations = j.optJSONArray("recommendations").toStringList(),
            latencyMs = j.optInt("latency_ms", 0)
        )
    }

    suspend fun fetchChat(baseUrl: String, token: String): List<ChatMessageItem> {
        val j = requestJson(baseUrl, token, "/api/v1/ai/chat")
        val arr = j.optJSONArray("messages") ?: JSONArray()
        return List(arr.length()) { idx ->
            val m = arr.getJSONObject(idx)
            ChatMessageItem(
                id = m.optInt("id", idx),
                createdAt = m.optString("created_at", ""),
                role = m.optString("role", "user"),
                content = m.optString("content", ""),
                model = m.optString("model", "")
            )
        }
    }

    suspend fun sendChat(baseUrl: String, token: String, message: String): String {
        val payload = JSONObject().put("message", message)
        val j = requestJson(baseUrl, token, "/api/v1/ai/chat", method = "POST", bodyObj = payload)
        return j.optString("reply", "")
    }

    suspend fun clearChat(baseUrl: String, token: String) {
        requestJson(baseUrl, token, "/api/v1/ai/chat", method = "DELETE")
    }

    private fun parseAiConfig(j: JSONObject): AiConfigData = AiConfigData(
        provider = j.optString("provider", "openai_compatible"),
        baseUrl = j.optString("base_url", "http://127.0.0.1:20128/v1"),
        model = j.optString("model", "gemini-2.5-flash"),
        hasApiKey = j.optBoolean("has_api_key", false),
        apiKeyMasked = j.optString("api_key_masked", ""),
        temperature = j.optDouble("temperature", 0.2).toFloat(),
        maxTokens = j.optInt("max_tokens", 1200),
        systemPrompt = j.optString("system_prompt", ""),
        autonomyMode = j.optString("autonomy_mode", "semi_auto"),
        autoScanIntervalMinutes = j.optInt("auto_scan_interval_minutes", 60),
        telegramAlerts = j.optBoolean("telegram_alerts", true),
        updatedAt = j.optString("updated_at", "")
    )

    private fun parseAction(j: JSONObject): ActionRecord = ActionRecord(
        id = j.optInt("id", 0),
        createdAt = j.optString("created_at", ""),
        updatedAt = j.optString("updated_at", ""),
        source = j.optString("source", ""),
        actionType = j.optString("action_type", ""),
        target = j.optString("target", ""),
        reason = j.optString("reason", ""),
        riskLevel = j.optString("risk_level", "medium"),
        status = j.optString("status", "pending"),
        resultOutput = j.optString("result_output", "")
    )

    private fun parseScan(j: JSONObject): ScanRecord = ScanRecord(
        id = j.optInt("id", 0),
        createdAt = j.optString("created_at", ""),
        triggerType = j.optString("trigger_type", ""),
        provider = j.optString("provider", ""),
        model = j.optString("model", ""),
        status = j.optString("status", "AMAN"),
        riskScore = j.optInt("risk_score", 0),
        summary = j.optString("summary", ""),
        findings = j.optJSONArray("findings").toFindingList(),
        recommendations = j.optJSONArray("recommendations").toStringList(),
        latencyMs = j.optInt("latency_ms", 0)
    )

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return List(length()) { optString(it, "") }.filter { it.isNotBlank() }
    }

    private fun JSONArray?.toAttackerList(): List<AttackerIp> {
        if (this == null) return emptyList()
        return List(length()) { idx ->
            val o = getJSONObject(idx)
            AttackerIp(ip = o.optString("ip", ""), attempts = o.optInt("attempts", 0))
        }
    }

    private fun JSONArray?.toServiceList(): List<ServiceStatus> {
        if (this == null) return emptyList()
        return List(length()) { idx ->
            val o = getJSONObject(idx)
            ServiceStatus(
                name = o.optString("name", ""),
                status = o.optString("status", "unknown"),
                kind = o.optString("kind", "systemd"),
                restartable = o.optBoolean("restartable", false)
            )
        }
    }

    private fun JSONArray?.toPm2List(): List<Pm2Process> {
        if (this == null) return emptyList()
        return List(length()) { idx ->
            val o = getJSONObject(idx)
            Pm2Process(
                name = o.optString("name", ""),
                status = o.optString("status", "unknown"),
                restarts = o.optInt("restarts", 0),
                memoryMb = o.optDouble("memory_mb", 0.0)
            )
        }
    }

    private fun JSONArray?.toDockerList(): List<DockerContainer> {
        if (this == null) return emptyList()
        return List(length()) { idx ->
            val o = getJSONObject(idx)
            DockerContainer(
                name = o.optString("name", ""),
                status = o.optString("status", ""),
                image = o.optString("image", "")
            )
        }
    }

    private fun JSONArray?.toDomainList(): List<DomainItem> {
        if (this == null) return emptyList()
        return List(length()) { idx ->
            val o = getJSONObject(idx)
            DomainItem(
                domain = o.optString("domain", ""),
                target = o.optString("target", ""),
                statusCode = o.optInt("status_code", 0),
                ok = o.optBoolean("ok", false)
            )
        }
    }

    private fun JSONArray?.toFindingList(): List<FindingItem> {
        if (this == null) return emptyList()
        return List(length()) { idx ->
            val o = getJSONObject(idx)
            FindingItem(
                severity = o.optString("severity", "info"),
                title = o.optString("title", ""),
                evidence = o.optString("evidence", ""),
                recommendation = o.optString("recommendation", "")
            )
        }
    }
}
