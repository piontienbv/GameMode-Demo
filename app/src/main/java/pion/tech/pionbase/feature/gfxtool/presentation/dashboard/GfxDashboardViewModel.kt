package pion.tech.pionbase.feature.gfxtool.presentation.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pion.tech.pionbase.R
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxError
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.OptimizerSettings
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageError
import pion.tech.pionbase.feature.gfxtool.domain.model.toConfig
import pion.tech.pionbase.feature.gfxtool.domain.repository.GfxOptimizerRepository
import pion.tech.pionbase.feature.gfxtool.domain.usecase.GfxRiskPolicy
import javax.inject.Inject

@HiltViewModel
class GfxDashboardViewModel
    @Inject
    constructor(
        private val repository: GfxOptimizerRepository,
        private val riskPolicy: GfxRiskPolicy,
    ) : ViewModel() {
        private val _state = MutableStateFlow(GfxDashboardState())
        val state = _state.asStateFlow()

        private val _effects = Channel<GfxDashboardEffect>(Channel.BUFFERED)
        val effects = _effects.receiveAsFlow()

        private var pendingApply = false
        private var awaitingShizukuSetup = false

        init {
            refreshStorageAccess()
        }

        fun onIntent(intent: GfxDashboardIntent) {
            when (intent) {
                is GfxDashboardIntent.SelectGame -> selectGame(intent.gameId)
                is GfxDashboardIntent.ChangeFps -> changeFps(intent.fps)
                is GfxDashboardIntent.ToggleShadows -> toggleShadows(intent.enabled)
                GfxDashboardIntent.ApplySettings -> requestApply()
                GfxDashboardIntent.RestoreBackup -> restoreBackup()
                GfxDashboardIntent.AcknowledgeRiskWarning -> acknowledgeRisk()
                GfxDashboardIntent.RefreshStorageAccess -> refreshStorageAccess()
                is GfxDashboardIntent.SafResult -> acceptSafResult(intent)
                GfxDashboardIntent.SafCancelled ->
                    showSafFallback(SafFailureReason.CANCELLED_OR_RESTRICTED)
                GfxDashboardIntent.RetrySaf -> retrySaf()
                GfxDashboardIntent.UseShizuku -> continueWithShizuku()
                GfxDashboardIntent.DismissStorageFallback -> dismissStorageFallback()
                GfxDashboardIntent.ShizukuPermissionResult -> continueAfterShizukuPermission()
            }
        }

        private fun selectGame(gameId: GameId) {
            pendingApply = false
            awaitingShizukuSetup = false
            _state.update {
                it.copy(
                    selectedGame = gameId,
                    fps = if (gameId == GameId.PUBG_MOBILE && it.fps == 120) 60 else it.fps,
                    storageAccess = StorageAccess.SafSelectionRequired,
                    acknowledgedRiskFingerprint = null,
                    activeWarningMessageRes = null,
                )
            }
            refreshStorageAccess()
        }

        private fun changeFps(fps: Int) {
            if (fps !in setOf(60, 90, 120)) return
            if (state.value.selectedGame == GameId.PUBG_MOBILE && fps == 120) return
            _state.update {
                it.copy(
                    fps = fps,
                    acknowledgedRiskFingerprint = null,
                    activeWarningMessageRes = null,
                )
            }
        }

        private fun toggleShadows(enabled: Boolean) {
            _state.update {
                it.copy(
                    shadowsEnabled = enabled,
                    acknowledgedRiskFingerprint = null,
                    activeWarningMessageRes = null,
                )
            }
        }

        private fun requestApply() {
            if (state.value.isLoading) return
            awaitingShizukuSetup = false
            val config = currentConfig()
            if (
                riskPolicy.requiresAcknowledgement(config) &&
                state.value.acknowledgedRiskFingerprint != state.value.currentRiskFingerprint
            ) {
                viewModelScope.launch {
                    _effects.send(
                        GfxDashboardEffect.ShowAntiCheatRiskDialog(
                            state.value.selectedGame.displayName,
                        ),
                    )
                }
                return
            }
            pendingApply = true
            ensureAccessAndApply()
        }

        private fun acknowledgeRisk() {
            _state.update {
                it.copy(
                    acknowledgedRiskFingerprint = it.currentRiskFingerprint,
                    activeWarningMessageRes = R.string.gfx_risk_acknowledged,
                )
            }
            requestApply()
        }

        private fun ensureAccessAndApply() {
            viewModelScope.launch {
                setLoading(true)
                when (val access = repository.probeAccess(state.value.selectedGame)) {
                    is StorageAccess.Granted -> {
                        _state.update { it.copy(storageAccess = access) }
                        applyNow()
                    }
                    StorageAccess.SafSelectionRequired -> {
                        setLoading(false)
                        _state.update { it.copy(storageAccess = access) }
                        _effects.send(
                            GfxDashboardEffect.NavigateToSafPicker(state.value.selectedGame),
                        )
                    }
                    StorageAccess.SafProviderRestricted -> {
                        setLoading(false)
                        _state.update { it.copy(storageAccess = access) }
                        _effects.send(
                            GfxDashboardEffect.ShowStorageFallbackDialog(
                                SafFailureReason.PROVIDER_RESTRICTED,
                                state.value.selectedGame.displayName,
                            ),
                        )
                    }
                    StorageAccess.FolderMissing -> {
                        pendingApply = false
                        setLoading(false)
                        _state.update { it.copy(storageAccess = access) }
                        _effects.send(GfxDashboardEffect.ShowMessage(R.string.gfx_folder_missing))
                    }
                    else -> {
                        setLoading(false)
                        _state.update { it.copy(storageAccess = StorageAccess.SafProviderRestricted) }
                        _effects.send(
                            GfxDashboardEffect.ShowStorageFallbackDialog(
                                SafFailureReason.PROVIDER_RESTRICTED,
                                state.value.selectedGame.displayName,
                            ),
                        )
                    }
                }
            }
        }

        private fun acceptSafResult(result: GfxDashboardIntent.SafResult) {
            viewModelScope.launch {
                setLoading(true)
                when (
                    val accepted =
                        repository.acceptSafGrant(
                            state.value.selectedGame,
                            result.uri,
                            result.flags,
                        )
                ) {
                    is GfxResult.Success -> {
                        _state.update {
                            it.copy(storageAccess = StorageAccess.Granted(pion.tech.pionbase.feature.gfxtool.domain.model.StorageRoute.Saf))
                        }
                        if (pendingApply) applyNow() else setLoading(false)
                    }
                    is GfxResult.Failure -> {
                        setLoading(false)
                        val reason =
                            when (accepted.error) {
                                StorageError.INVALID_GRANT,
                                StorageError.READ_ONLY,
                                -> SafFailureReason.INVALID_GRANT
                                else -> SafFailureReason.PROVIDER_RESTRICTED
                            }
                        _state.update {
                            it.copy(
                                storageAccess =
                                    if (reason == SafFailureReason.INVALID_GRANT) {
                                        StorageAccess.SafSelectionRequired
                                    } else {
                                        StorageAccess.SafProviderRestricted
                                    },
                            )
                        }
                        _effects.send(
                            GfxDashboardEffect.ShowStorageFallbackDialog(
                                reason,
                                state.value.selectedGame.displayName,
                            ),
                        )
                    }
                }
            }
        }

        private fun showSafFallback(reason: SafFailureReason) {
            if (state.value.isLoading) setLoading(false)
            viewModelScope.launch {
                _effects.send(
                    GfxDashboardEffect.ShowStorageFallbackDialog(
                        reason,
                        state.value.selectedGame.displayName,
                    ),
                )
            }
        }

        private fun retrySaf() {
            if (state.value.isLoading) return
            viewModelScope.launch {
                _effects.send(
                    GfxDashboardEffect.NavigateToSafPicker(state.value.selectedGame),
                )
            }
        }

        private fun dismissStorageFallback() {
            pendingApply = false
            awaitingShizukuSetup = false
        }

        private fun continueWithShizuku() {
            if (state.value.isLoading) return
            viewModelScope.launch {
                setLoading(true)
                val access = repository.probeShizukuFallback(state.value.selectedGame)
                _state.update { it.copy(storageAccess = access, isLoading = false) }
                when (access) {
                    is StorageAccess.Granted -> {
                        awaitingShizukuSetup = false
                        if (pendingApply) applyNow()
                    }
                    StorageAccess.FolderMissing -> {
                        pendingApply = false
                        awaitingShizukuSetup = false
                        _effects.send(GfxDashboardEffect.ShowMessage(R.string.gfx_folder_missing))
                    }
                    else -> {
                        awaitingShizukuSetup = true
                        _effects.send(GfxDashboardEffect.PromptShizukuSetup(access))
                    }
                }
            }
        }

        private fun continueAfterShizukuPermission() {
            continueWithShizuku()
        }

        private suspend fun applyNow() {
            setLoading(true)
            try {
                when (val result = repository.applyConfig(currentConfig())) {
                    is GfxResult.Success -> {
                        pendingApply = false
                        _effects.send(GfxDashboardEffect.ShowMessage(R.string.gfx_apply_success))
                    }
                    is GfxResult.Failure -> showError(result.error)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _effects.send(GfxDashboardEffect.ShowMessage(R.string.gfx_unknown_error))
            } finally {
                setLoading(false)
            }
        }

        private fun restoreBackup() {
            if (state.value.isLoading) return
            viewModelScope.launch {
                setLoading(true)
                try {
                    when (val result = repository.restoreBackup(state.value.selectedGame)) {
                        is GfxResult.Success ->
                            _effects.send(GfxDashboardEffect.ShowMessage(R.string.gfx_restore_success))
                        is GfxResult.Failure -> showError(result.error)
                    }
                } finally {
                    setLoading(false)
                }
            }
        }

        private fun refreshStorageAccess() {
            viewModelScope.launch {
                val access = repository.probeAccess(state.value.selectedGame)
                _state.update { it.copy(storageAccess = access) }
                if (
                    access !is StorageAccess.Granted &&
                    pendingApply &&
                    awaitingShizukuSetup
                ) {
                    continueWithShizuku()
                }
            }
        }

        private fun currentConfig() =
            state.value.selectedGame.toConfig(
                OptimizerSettings(
                    fps = state.value.fps,
                    shadowsEnabled = state.value.shadowsEnabled,
                ),
            )

        private suspend fun showError(error: GfxError) {
            pendingApply = false
            _effects.send(GfxDashboardEffect.ShowMessage(error.toMessageRes()))
        }

        private fun GfxError.toMessageRes(): Int =
            when (this) {
                StorageError.FILE_NOT_FOUND,
                StorageError.FOLDER_NOT_FOUND,
                -> R.string.gfx_config_not_found
                StorageError.ACCESS_DENIED,
                StorageError.INVALID_GRANT,
                StorageError.READ_ONLY,
                -> R.string.gfx_storage_denied
                StorageError.SHIZUKU_SERVICE_DISCONNECTED,
                StorageError.SHIZUKU_UNAVAILABLE,
                StorageError.SHIZUKU_PERMISSION_DENIED,
                -> R.string.gfx_shizuku_unavailable
                pion.tech.pionbase.feature.gfxtool.domain.model.ConfigError.UNSUPPORTED_VERSION ->
                    R.string.gfx_pubg_format_unsupported
                pion.tech.pionbase.feature.gfxtool.domain.model.ConfigError.CORRUPTED ->
                    R.string.gfx_config_corrupted
                else -> R.string.gfx_unknown_error
            }

        private fun setLoading(loading: Boolean) {
            _state.update { it.copy(isLoading = loading) }
        }
    }
