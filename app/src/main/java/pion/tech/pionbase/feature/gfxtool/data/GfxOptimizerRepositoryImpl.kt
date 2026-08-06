package pion.tech.pionbase.feature.gfxtool.data

import android.net.Uri
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pion.tech.pionbase.feature.gfxtool.data.storage.StorageStrategy
import pion.tech.pionbase.feature.gfxtool.data.storage.saf.SafStorageStrategy
import pion.tech.pionbase.feature.gfxtool.data.storage.shizuku.ShizukuStorageStrategy
import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigError
import pion.tech.pionbase.feature.gfxtool.domain.model.EmptyGfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfigCatalog
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageError
import pion.tech.pionbase.feature.gfxtool.domain.parser.GameConfigManager
import pion.tech.pionbase.feature.gfxtool.domain.repository.GfxOptimizerRepository
import javax.inject.Inject
import javax.inject.Singleton
import androidx.core.net.toUri

@Singleton
class GfxOptimizerRepositoryImpl
    @Inject
    constructor(
        private val safStorage: SafStorageStrategy,
        private val shizukuStorage: ShizukuStorageStrategy,
        private val configManager: GameConfigManager,
    ) : GfxOptimizerRepository {
        private val operationMutex = Mutex()

        override suspend fun probeAccess(gameId: GameId): StorageAccess =
            safStorage.probe(gameId)

        override suspend fun probeShizukuFallback(gameId: GameId): StorageAccess =
            shizukuStorage.probe(gameId)

        override suspend fun acceptSafGrant(
            gameId: GameId,
            uri: String,
            flags: Int,
        ): EmptyGfxResult =
            safStorage.acceptGrant(gameId, uri.toUri(), flags)

        override suspend fun applyConfig(config: GameConfig): EmptyGfxResult =
            operationMutex.withLock {
                val gameId = config.gameId()
                val target = GameConfigCatalog.targetFor(gameId)
                val storage =
                    selectGrantedStorage(gameId)
                        ?: return@withLock GfxResult.Failure(StorageError.ACCESS_DENIED)
                when (val read = storage.read(target)) {
                    is GfxResult.Failure -> read
                    is GfxResult.Success ->
                        when (val transformed = configManager.transform(gameId, read.data, config)) {
                            is GfxResult.Failure -> transformed
                            is GfxResult.Success -> {
                                if (transformed.data.isEmpty()) {
                                    GfxResult.Failure(ConfigError.VERIFICATION_FAILED)
                                } else {
                                    storage.writeWithBackup(target, transformed.data)
                                }
                            }
                        }
                }
            }

        override suspend fun restoreBackup(gameId: GameId): EmptyGfxResult =
            operationMutex.withLock {
                val storage =
                    selectGrantedStorage(gameId)
                        ?: return@withLock GfxResult.Failure(StorageError.ACCESS_DENIED)
                storage.restoreBackup(GameConfigCatalog.targetFor(gameId))
            }

        private suspend fun selectGrantedStorage(gameId: GameId): StorageStrategy? =
            when (safStorage.probe(gameId)) {
                is StorageAccess.Granted -> safStorage
                else ->
                    when (shizukuStorage.probe(gameId)) {
                        is StorageAccess.Granted -> shizukuStorage
                        else -> null
                    }
            }

        private fun GameConfig.gameId(): GameId =
            when (this) {
                is GameConfig.Pubg -> GameId.PUBG_MOBILE
                is GameConfig.FreeFire -> GameId.FREE_FIRE
                is GameConfig.CallOfDutyMobile -> GameId.CALL_OF_DUTY_MOBILE
                is GameConfig.Roblox -> GameId.ROBLOX
            }
    }
