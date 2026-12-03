package com.tinaut1986.porkilo.update

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class CheckStatus { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, ERROR }

data class UpdateUiState(
    val channel: UpdateChannel = UpdateChannel.STABLE,
    val autoCheck: Boolean = true,
    val installedVersion: String = "",
    // Debug builds are a separate app signed with another key: they cannot install release APKs over themselves
    val isDevBuild: Boolean = false,
    val status: CheckStatus = CheckStatus.IDLE,
    val available: ReleaseInfo? = null,
    val showDialog: Boolean = false,
    val downloading: Boolean = false,
    val progress: Float = 0f,
    val error: UpdateError? = null
)

sealed interface UpdateError {
    data object Download : UpdateError
    data object NeedsPermission : UpdateError
    data class Install(val message: String) : UpdateError
}

class UpdateViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("porkilo_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        UpdateUiState(
            channel = runCatching { UpdateChannel.valueOf(prefs.getString(KEY_CHANNEL, null) ?: "") }
                .getOrDefault(UpdateChannel.STABLE),
            autoCheck = prefs.getBoolean(KEY_AUTO_CHECK, true),
            installedVersion = installedVersion(application),
            isDevBuild = (application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        )
    )
    val state: StateFlow<UpdateUiState> = _state

    init {
        viewModelScope.launch {
            ApkInstaller.result.collect { result ->
                when (result) {
                    is ApkInstaller.Result.Failed ->
                        _state.update { it.copy(downloading = false, error = UpdateError.Install(result.message)) }
                    ApkInstaller.Result.Idle -> _state.update { it.copy(downloading = false) }
                    ApkInstaller.Result.Pending -> Unit
                }
            }
        }
    }

    fun checkOnStartup() {
        val current = _state.value
        if (current.isDevBuild || !current.autoCheck) return
        val lastCheck = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (System.currentTimeMillis() - lastCheck < AUTO_CHECK_INTERVAL_MS) return
        check(userInitiated = false)
    }

    fun checkNow() = check(userInitiated = true)

    private fun check(userInitiated: Boolean) {
        if (_state.value.isDevBuild || _state.value.status == CheckStatus.CHECKING) return
        _state.update { it.copy(status = CheckStatus.CHECKING, error = null) }
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { GitHubReleases.fetchReleases() } }
            val releases = result.getOrNull()
            if (releases == null) {
                _state.update { it.copy(status = CheckStatus.ERROR) }
                return@launch
            }
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            val current = _state.value
            val update = UpdateLogic.selectUpdate(releases, current.channel, current.installedVersion)
            val skipped = !userInitiated && update != null &&
                prefs.getString(KEY_SKIPPED_VERSION, null) == update.tag
            _state.update {
                it.copy(
                    status = if (update != null) CheckStatus.AVAILABLE else CheckStatus.UP_TO_DATE,
                    available = update,
                    showDialog = update != null && !skipped
                )
            }
        }
    }

    fun setChannel(channel: UpdateChannel) {
        if (channel == _state.value.channel) return
        prefs.edit().putString(KEY_CHANNEL, channel.name).apply()
        _state.update { it.copy(channel = channel, status = CheckStatus.IDLE, available = null) }
        check(userInitiated = true)
    }

    fun setAutoCheck(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
        _state.update { it.copy(autoCheck = enabled) }
    }

    fun showDialog() = _state.update { it.copy(showDialog = it.available != null, error = null) }

    fun dismissDialog() = _state.update { it.copy(showDialog = false, error = null) }

    fun skipVersion() {
        _state.value.available?.let { prefs.edit().putString(KEY_SKIPPED_VERSION, it.tag).apply() }
        dismissDialog()
    }

    fun downloadAndInstall() {
        val release = _state.value.available ?: return
        val url = release.apkUrl ?: return
        if (_state.value.downloading) return
        val app = getApplication<Application>()
        if (!ApkInstaller.canInstall(app)) {
            _state.update { it.copy(error = UpdateError.NeedsPermission) }
            return
        }
        _state.update { it.copy(downloading = true, progress = 0f, error = null) }
        viewModelScope.launch {
            val apk = File(File(app.cacheDir, "updates"), "porkilo-${release.tag}.apk")
            val installed = runCatching {
                withContext(Dispatchers.IO) {
                    apk.parentFile?.listFiles()?.forEach { if (it != apk) it.delete() }
                    GitHubReleases.download(url, release.apkSize, apk) { progress ->
                        _state.update { it.copy(progress = progress) }
                    }
                    if (!ApkInstaller.isOwnPackage(app, apk)) {
                        apk.delete()
                        throw IllegalStateException("Not a PorKilo package")
                    }
                    ApkInstaller.install(app, apk)
                }
            }
            if (installed.isFailure) {
                _state.update { it.copy(downloading = false, error = UpdateError.Download) }
            }
        }
    }

    companion object {
        private const val KEY_CHANNEL = "update_channel"
        private const val KEY_AUTO_CHECK = "update_auto_check"
        private const val KEY_LAST_CHECK = "update_last_check"
        private const val KEY_SKIPPED_VERSION = "update_skipped_version"
        private const val AUTO_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

        private fun installedVersion(context: Context): String = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }
}
