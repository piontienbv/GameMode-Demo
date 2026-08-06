package pion.tech.pionbase.feature.gfxtool.domain.repository

import pion.tech.pionbase.feature.gfxtool.domain.model.EmptyGfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess

interface GfxOptimizerRepository {
    suspend fun probeAccess(gameId: GameId): StorageAccess

    suspend fun probeShizukuFallback(gameId: GameId): StorageAccess

    suspend fun acceptSafGrant(
        gameId: GameId,
        uri: String,
        flags: Int,
    ): EmptyGfxResult

    suspend fun applyConfig(config: GameConfig): EmptyGfxResult

    suspend fun restoreBackup(gameId: GameId): EmptyGfxResult
}
