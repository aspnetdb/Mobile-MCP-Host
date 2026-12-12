package com.mobilemcphost.android.ui

import com.mobilemcphost.android.di.AppContainer
import com.mobilemcphost.shared.data.LlmSettings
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
}
