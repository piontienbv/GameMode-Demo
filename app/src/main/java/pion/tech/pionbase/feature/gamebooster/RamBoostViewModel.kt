package pion.tech.pionbase.feature.gamebooster

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pion.tech.pionbase.feature.gamebooster.domain.RamManager
import javax.inject.Inject

@HiltViewModel
class RamBoostViewModel
    @Inject
    constructor(
        private val ramManager: RamManager,
    ) : ViewModel() {
        private val _state = MutableStateFlow<BoostState>(BoostState.Idle)
        val state = _state.asStateFlow()

        fun onIntent(intent: BoostIntent) {
            when (intent) {
                is BoostIntent.StartBoost -> startBoost(intent.whitelist)
            }
        }

        private fun startBoost(whitelist: List<String>) {
            if (state.value == BoostState.Boosting) return

            viewModelScope.launch {
                _state.update { BoostState.Boosting }
                val freedRamMb = ramManager.clearMemory(whitelist)
                _state.update { BoostState.Success(freedRamMb) }
            }
        }
    }
