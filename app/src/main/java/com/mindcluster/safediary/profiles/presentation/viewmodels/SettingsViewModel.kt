package com.mindcluster.safediary.profiles.presentation.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mindcluster.safediary.assistantai.domain.model.DiaritoPersonality
import com.mindcluster.safediary.assistantai.infrastructure.local.PersonalityPreferences
import com.mindcluster.safediary.assistantai.infrastructure.remote.api.AssistantApiService
import com.mindcluster.safediary.assistantai.infrastructure.remote.dto.MemoryFactDto
import com.mindcluster.safediary.assistantai.infrastructure.remote.dto.UpdateMemorySettingRequestDto
import com.mindcluster.safediary.shared.infrastructure.network.RetrofitClientProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val selectedToneIndex: Int = 0,
    val isLanguageSheetOpen: Boolean = false,
    val memoryEnabled: Boolean = true,
    val personalitySummary: String? = null,
    val memoryFacts: List<MemoryFactDto> = emptyList(),
    val isMemoryLoading: Boolean = false,
    val isMemoryBusy: Boolean = false
)

class SettingsViewModel @JvmOverloads constructor(
    application: Application,
    private val personalityPreferences: PersonalityPreferences = PersonalityPreferences(application),
    private val assistantApi: AssistantApiService = RetrofitClientProvider.createService()
) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(
        SettingsUiState(
            selectedToneIndex = DiaritoPersonality.entries.indexOf(personalityPreferences.get()).coerceAtLeast(0)
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        refreshMemories()
    }

    fun selectTone(index: Int) {
        val personality = DiaritoPersonality.entries.getOrNull(index) ?: DiaritoPersonality.SOL
        personalityPreferences.set(personality)
        _uiState.update { it.copy(selectedToneIndex = index) }
    }

    fun openLanguageSheet() {
        _uiState.update { it.copy(isLanguageSheetOpen = true) }
    }

    fun closeLanguageSheet() {
        _uiState.update { it.copy(isLanguageSheetOpen = false) }
    }

    fun refreshMemories() {
        viewModelScope.launch {
            _uiState.update { it.copy(isMemoryLoading = true) }
            runCatching { assistantApi.getMemories() }
                .onSuccess { overview ->
                    _uiState.update {
                        it.copy(
                            memoryEnabled = overview.memoryEnabled,
                            personalitySummary = overview.personalitySummary?.takeIf { s -> s.isNotBlank() },
                            memoryFacts = overview.facts,
                            isMemoryLoading = false
                        )
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isMemoryLoading = false) }
                }
        }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val previous = _uiState.value.memoryEnabled
            _uiState.update { it.copy(memoryEnabled = enabled, isMemoryBusy = true) }
            runCatching { assistantApi.updateMemorySettings(UpdateMemorySettingRequestDto(enabled)) }
                .onSuccess { overview ->
                    _uiState.update {
                        it.copy(
                            memoryEnabled = overview.memoryEnabled,
                            personalitySummary = overview.personalitySummary?.takeIf { s -> s.isNotBlank() },
                            memoryFacts = overview.facts,
                            isMemoryBusy = false
                        )
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(memoryEnabled = previous, isMemoryBusy = false) }
                }
        }
    }

    fun deleteMemoryFact(factId: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isMemoryBusy = true) }
            runCatching { assistantApi.deleteMemoryFact(factId) }
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            memoryFacts = state.memoryFacts.filterNot { it.id == factId },
                            isMemoryBusy = false
                        )
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isMemoryBusy = false) }
                }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            _uiState.update { it.copy(isMemoryBusy = true) }
            runCatching { assistantApi.clearMemories() }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            memoryFacts = emptyList(),
                            personalitySummary = null,
                            isMemoryBusy = false
                        )
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isMemoryBusy = false) }
                }
        }
    }
}
