package com.rilah.guard.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rilah.guard.data.ActionRecord
import com.rilah.guard.data.AiConfigData
import com.rilah.guard.data.AiTestResult
import com.rilah.guard.data.AppUpdateInfo
import com.rilah.guard.data.AppUpdater
import com.rilah.guard.data.ChatMessageItem
import com.rilah.guard.data.GuardApiClient
import com.rilah.guard.data.OverviewData
import com.rilah.guard.data.ScanRecord
import com.rilah.guard.data.SecurePrefs
import com.rilah.guard.data.SecurityEventsData
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GuardUiState(
    val serverUrl: String = SecurePrefs.DEFAULT_SERVER_URL,
    val apiToken: String = "",
    val biometricEnabled: Boolean = false,
    val currentVersionCode: Int = 3,
    val currentVersionName: String = "1.0.2",
    val lastSyncedLabel: String = "",
    val isLoading: Boolean = false,
    val isScanning: Boolean = false,
    val isTestingAi: Boolean = false,
    val isFetchingModels: Boolean = false,
    val isSendingChat: Boolean = false,
    val isSavingConfig: Boolean = false,
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val downloadProgress: Float = 0f,
    val updateInfo: AppUpdateInfo? = null,
    val hasNewerUpdate: Boolean = false,
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val overview: OverviewData? = null,
    val events: SecurityEventsData? = null,
    val actions: List<ActionRecord> = emptyList(),
    val scans: List<ScanRecord> = emptyList(),
    val chatMessages: List<ChatMessageItem> = emptyList(),
    val aiConfig: AiConfigData = AiConfigData(),
    val availableModels: List<String> = emptyList(),
    val aiTestResult: AiTestResult? = null
)

class GuardViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = SecurePrefs(app)
    private val api = GuardApiClient()
    private val updater = AppUpdater(app)

    private val _state = MutableStateFlow(
        GuardUiState(
            serverUrl = prefs.serverUrl,
            apiToken = prefs.apiToken,
            biometricEnabled = prefs.biometricEnabled,
            currentVersionCode = updater.currentVersionCode(),
            currentVersionName = updater.currentVersionName()
        )
    )
    val state: StateFlow<GuardUiState> = _state.asStateFlow()

    init {
        if (prefs.apiToken.isNotBlank()) {
            refreshAll()
        }
    }

    fun clearBanner() {
        _state.update { it.copy(errorMessage = null, statusBanner = null) }
    }

    fun saveConnection(url: String, token: String, biometric: Boolean) {
        prefs.serverUrl = url
        prefs.apiToken = token
        prefs.biometricEnabled = biometric
        _state.update {
            it.copy(
                serverUrl = prefs.serverUrl,
                apiToken = prefs.apiToken,
                biometricEnabled = biometric,
                errorMessage = null,
                statusBanner = "Konfigurasi koneksi disimpan."
            )
        }
        if (prefs.apiToken.isNotBlank()) {
            refreshAll()
        }
    }

    fun refreshAll() {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        if (token.isBlank()) {
            _state.update { it.copy(errorMessage = "Masukkan API Bearer Token (mulai rg_...) di tab Settings.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val ovDef = async { api.fetchOverview(url, token) }
                val evDef = async { runCatching { api.fetchEvents(url, token) }.getOrNull() }
                val actDef = async { runCatching { api.fetchActions(url, token) }.getOrDefault(emptyList()) }
                val scanDef = async { runCatching { api.fetchScans(url, token) }.getOrDefault(emptyList()) }
                val cfgDef = async { runCatching { api.fetchAiConfig(url, token) }.getOrNull() }
                val chatDef = async { runCatching { api.fetchChat(url, token) }.getOrDefault(emptyList()) }
                val updDef = async { runCatching { api.fetchAppUpdate(url, token) }.getOrNull() }

                val ov = ovDef.await()
                val upd = updDef.await()
                val hasNewer = upd != null && upd.available && upd.versionCode > _state.value.currentVersionCode
                val nowStr = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())

                _state.update {
                    it.copy(
                        isLoading = false,
                        lastSyncedLabel = "Sync $nowStr",
                        overview = ov,
                        events = evDef.await(),
                        actions = actDef.await(),
                        scans = scanDef.await(),
                        aiConfig = cfgDef.await() ?: it.aiConfig,
                        chatMessages = chatDef.await(),
                        updateInfo = upd ?: it.updateInfo,
                        hasNewerUpdate = hasNewer
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Gagal terhubung ke VPS Rilah Guard."
                    )
                }
            }
        }
    }

    fun checkForAppUpdate(silent: Boolean = false) {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        if (token.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isCheckingUpdate = true, errorMessage = null) }
            try {
                val upd = api.fetchAppUpdate(url, token)
                val hasNewer = upd.available && upd.versionCode > _state.value.currentVersionCode
                _state.update {
                    it.copy(
                        isCheckingUpdate = false,
                        updateInfo = upd,
                        hasNewerUpdate = hasNewer,
                        statusBanner = if (silent) it.statusBanner
                        else if (hasNewer) "Update v${upd.versionName} tersedia untuk diunduh."
                        else "Aplikasi sudah versi terbaru (v${it.currentVersionName})."
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isCheckingUpdate = false,
                        errorMessage = if (silent) it.errorMessage else (e.message ?: "Gagal cek update.")
                    )
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        val info = _state.value.updateInfo ?: return
        if (!info.available) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isDownloadingUpdate = true,
                    downloadProgress = 0f,
                    errorMessage = null,
                    statusBanner = "Mengunduh Rilah Guard v${info.versionName}..."
                )
            }
            try {
                val apkFile = updater.downloadAndVerifyApk(url, token, info) { prog ->
                    _state.update { it.copy(downloadProgress = prog) }
                }
                val launched = updater.launchInstaller(apkFile)
                _state.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        statusBanner = if (launched) "SHA-256 valid. Silakan konfirmasi instalasi update."
                        else "Aktifkan izin 'Install unknown apps' untuk Rilah Guard, lalu tekan Update lagi."
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        errorMessage = e.message ?: "Gagal mengunduh update APK."
                    )
                }
            }
        }
    }

    fun fetchAvailableModels() {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        if (token.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isFetchingModels = true, errorMessage = null) }
            try {
                val (models, err) = api.fetchAvailableModels(url, token)
                _state.update {
                    it.copy(
                        isFetchingModels = false,
                        availableModels = models,
                        statusBanner = if (models.isNotEmpty()) "${models.size} model ditemukan. Pilih di chip bawah." else null,
                        errorMessage = if (models.isEmpty() && err.isNotBlank()) err else null
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isFetchingModels = false,
                        errorMessage = e.message ?: "Gagal mengambil daftar model."
                    )
                }
            }
        }
    }

    fun triggerAiScan() {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        if (token.isBlank()) {
            _state.update { it.copy(errorMessage = "API Token belum dikonfigurasi.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isScanning = true, errorMessage = null, statusBanner = null) }
            try {
                val result = api.triggerAiScan(url, token)
                _state.update {
                    it.copy(
                        isScanning = false,
                        statusBanner = "Audit AI selesai (${result.status}, risiko ${result.riskScore}/100, ${result.latencyMs}ms)."
                    )
                }
                refreshAll()
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = e.message ?: "Gagal menjalankan scan AI."
                    )
                }
            }
        }
    }

    fun approveAction(id: Int) {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        viewModelScope.launch {
            _state.update { it.copy(errorMessage = null, statusBanner = null) }
            try {
                val (ok, act) = api.approveAction(url, token, id)
                _state.update {
                    it.copy(
                        statusBanner = if (ok) "Aksi ${act.actionType} (${act.target}) berhasil dieksekusi."
                        else "Aksi ${act.actionType} selesai dengan peringatan: ${act.resultOutput}"
                    )
                }
                refreshAll()
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = e.message ?: "Gagal menyetujui aksi.") }
            }
        }
    }

    fun rejectAction(id: Int) {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        viewModelScope.launch {
            try {
                api.rejectAction(url, token, id)
                _state.update { it.copy(statusBanner = "Usulan aksi #$id ditolak.") }
                refreshAll()
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = e.message ?: "Gagal menolak aksi.") }
            }
        }
    }

    fun runManualAction(actionType: String, target: String, reason: String) {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        viewModelScope.launch {
            _state.update { it.copy(errorMessage = null, statusBanner = null) }
            try {
                val (ok, act) = api.runManualAction(url, token, actionType, target, reason)
                _state.update {
                    it.copy(
                        statusBanner = if (ok) "${act.actionType} (${act.target}) berhasil."
                        else "Gagal: ${act.resultOutput}"
                    )
                }
                refreshAll()
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = e.message ?: "Gagal menjalankan aksi manual.") }
            }
        }
    }

    fun saveAiConfig(cfg: AiConfigData, newApiKey: String, clearApiKey: Boolean) {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        viewModelScope.launch {
            _state.update { it.copy(isSavingConfig = true, errorMessage = null, statusBanner = null) }
            try {
                val updated = api.updateAiConfig(url, token, cfg, newApiKey, clearApiKey)
                _state.update {
                    it.copy(
                        isSavingConfig = false,
                        aiConfig = updated,
                        statusBanner = "Konfigurasi AI (${updated.provider} / ${updated.model}) disimpan ke VPS."
                    )
                }
                refreshAll()
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isSavingConfig = false,
                        errorMessage = e.message ?: "Gagal menyimpan konfigurasi AI."
                    )
                }
            }
        }
    }

    fun testAiConnection() {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        viewModelScope.launch {
            _state.update { it.copy(isTestingAi = true, aiTestResult = null, errorMessage = null) }
            try {
                val res = api.testAiConfig(url, token)
                _state.update { it.copy(isTestingAi = false, aiTestResult = res) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isTestingAi = false,
                        errorMessage = e.message ?: "Gagal menguji koneksi AI."
                    )
                }
            }
        }
    }

    fun sendChatMessage(message: String) {
        val clean = message.trim()
        if (clean.isBlank()) return
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        viewModelScope.launch {
            _state.update { it.copy(isSendingChat = true, errorMessage = null) }
            try {
                api.sendChat(url, token, clean)
                val updated = api.fetchChat(url, token)
                _state.update { it.copy(isSendingChat = false, chatMessages = updated) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isSendingChat = false,
                        errorMessage = e.message ?: "AI gagal merespons pesan."
                    )
                }
            }
        }
    }

    fun clearChat() {
        val url = _state.value.serverUrl
        val token = _state.value.apiToken
        viewModelScope.launch {
            try {
                api.clearChat(url, token)
                _state.update { it.copy(chatMessages = emptyList(), statusBanner = "Riwayat chat dibersihkan.") }
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = e.message) }
            }
        }
    }
}
