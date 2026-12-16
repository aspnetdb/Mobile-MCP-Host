package com.mobilemcphost.android.ui

import com.mobilemcphost.android.di.AppContainer
import com.mobilemcphost.shared.data.LlmSettings
import com.mobilemcphost.shared.llm.LlmModel
import com.mobilemcphost.shared.update.UpdateCheckResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SettingsState(
    val settings: LlmSettings = LlmSettings(),
    val saved: Boolean = false,
    val testing: Boolean = false,
    val testResult: String? = null,
    val testError: String? = null,
    val checkingUpdate: Boolean = false,
    val updateResult: UpdateCheckResult? = null,
    val currentVersion: String = "0.1.1",
    val loadingModels: Boolean = false,
    val availableModels: List<LlmModel> = emptyList(),
    val modelsError: String? = null,
)

class SettingsPresenter(private val container: AppContainer) {

    private val _state = MutableStateFlow(SettingsState())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    init {
        container.scope.launch {
            _state.value = _state.value.copy(settings = container.repos.llmSettings())
        }
    }

    fun update(transform: (LlmSettings) -> LlmSettings) {
        _state.value = _state.value.copy(settings = transform(_state.value.settings), saved = false)
    }

    fun save() {
        val current = _state.value.settings
        container.scope.launch {
            container.repos.saveLlmSettings(current)
            _state.value = _state.value.copy(saved = true)
        }
    }

    fun test() {
        val current = _state.value.settings
        if (!current.isConfigured) {
            _state.value = _state.value.copy(testError = "请先填写 Base URL / API Key / 模型名")
            return
        }
        _state.value = _state.value.copy(testing = true, testResult = null, testError = null)
        container.scope.launch {
            try {
                val result = container.llmClient.testConnection(current)
                _state.value = _state.value.copy(testing = false, testResult = result)
            } catch (e: Exception) {
                _state.value = _state.value.copy(testing = false, testError = e.message ?: e.toString())
            }
        }
    }

    fun loadModels() {
        val current = _state.value.settings
        if (current.baseUrl.isBlank() || current.apiKey.isBlank()) {
            _state.value = _state.value.copy(modelsError = "请先填写 Base URL 和 API Key")
            return
        }
        _state.value = _state.value.copy(loadingModels = true, modelsError = null)
        container.scope.launch {
            try {
                val models = container.llmClient.listModels(current)
                _state.value = _state.value.copy(loadingModels = false, availableModels = models)
            } catch (e: Exception) {
                _state.value = _state.value.copy(loadingModels = false, modelsError = e.message ?: e.toString())
            }
        }
    }

    fun checkForUpdate() {
        _state.value = _state.value.copy(checkingUpdate = true, updateResult = null)
        container.scope.launch {
            try {
                val currentVersion = _state.value.currentVersion
                val result = container.updateClient.checkForUpdate(currentVersion)
                _state.value = _state.value.copy(checkingUpdate = false, updateResult = result)
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    checkingUpdate = false,
                    updateResult = UpdateCheckResult(
                        hasUpdate = false,
                        currentVersion = _state.value.currentVersion,
                        latestVersion = _state.value.currentVersion,
                        downloadUrl = null,
                        downloadUrlZip = null,
                        changelog = "检查失败: ${e.message}"
                    )
                )
            }
        }
    }
}
