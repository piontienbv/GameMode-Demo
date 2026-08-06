package pion.tech.pionbase.feature.gfxtool.data.storage

import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigTarget
import pion.tech.pionbase.feature.gfxtool.domain.model.EmptyGfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess

interface StorageStrategy {
    suspend fun probe(gameId: GameId): StorageAccess

    suspend fun read(target: ConfigTarget): GfxResult<ByteArray>

    suspend fun writeWithBackup(
        target: ConfigTarget,
        content: ByteArray,
    ): EmptyGfxResult

    suspend fun restoreBackup(target: ConfigTarget): EmptyGfxResult
}

