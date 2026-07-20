package pion.tech.pionbase.feature.gamebooster.service

import pion.tech.pionbase.feature.gamebooster.data.GameModeSettings

internal fun shouldRejectIncomingCall(
    settings: GameModeSettings?,
    isIncoming: Boolean,
): Boolean =
    isIncoming &&
        settings?.isGameModeActive == true &&
        settings.isCallBlockingEnabled
