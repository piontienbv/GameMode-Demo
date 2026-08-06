package pion.tech.pionbase.feature.gfxtool.presentation.dashboard

import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess

enum class SafFailureReason {
    CANCELLED_OR_RESTRICTED,
    INVALID_GRANT,
    PROVIDER_RESTRICTED,
}

data class GfxDashboardState(
    val selectedGame: GameId = GameId.PUBG_MOBILE,
    val fps: Int = 60,
    val shadowsEnabled: Boolean = true,
    val isLoading: Boolean = false,
    val storageAccess: StorageAccess = StorageAccess.SafSelectionRequired,
    val acknowledgedRiskFingerprint: String? = null,
    val activeWarningMessageRes: Int? = null,
) {
    val currentRiskFingerprint: String
        get() = "${selectedGame.name}:$fps:$shadowsEnabled"
}

sealed interface GfxDashboardIntent {
    data class SelectGame(val gameId: GameId) : GfxDashboardIntent

    data class ChangeFps(val fps: Int) : GfxDashboardIntent

    data class ToggleShadows(val enabled: Boolean) : GfxDashboardIntent

    data object ApplySettings : GfxDashboardIntent

    data object RestoreBackup : GfxDashboardIntent

    data object AcknowledgeRiskWarning : GfxDashboardIntent

    data object RefreshStorageAccess : GfxDashboardIntent

    data class SafResult(
        val uri: String,
        val flags: Int,
    ) : GfxDashboardIntent

    data object SafCancelled : GfxDashboardIntent

    data object RetrySaf : GfxDashboardIntent

    data object UseShizuku : GfxDashboardIntent

    data object DismissStorageFallback : GfxDashboardIntent

    data object ShizukuPermissionResult : GfxDashboardIntent
}

sealed interface GfxDashboardEffect {
    data class ShowMessage(val messageRes: Int) : GfxDashboardEffect

    data class NavigateToSafPicker(val gameId: GameId) : GfxDashboardEffect

    data class PromptShizukuSetup(val access: StorageAccess) : GfxDashboardEffect

    data class ShowStorageFallbackDialog(
        val reason: SafFailureReason,
        val gameName: String,
    ) : GfxDashboardEffect

    data class ShowAntiCheatRiskDialog(val gameName: String) : GfxDashboardEffect
}
