package pion.tech.pionbase.feature.gfxtool.data.storage.shizuku

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pion.tech.pionbase.feature.gfxtool.data.storage.StorageStrategy
import pion.tech.pionbase.feature.gfxtool.di.GfxIoDispatcher
import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigTarget
import pion.tech.pionbase.feature.gfxtool.domain.model.EmptyGfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfigCatalog
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageError
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageRoute
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ShizukuStorageStrategy
    @Inject
    constructor(
        private val gateway: ShizukuGateway,
        @GfxIoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : StorageStrategy {
        private val serviceMutex = Mutex()

        @Volatile
        private var service: IGfxFileService? = null

        override suspend fun probe(gameId: GameId): StorageAccess =
            withContext(ioDispatcher) {
                if (!gateway.isInstalled()) return@withContext StorageAccess.ShizukuNotInstalled
                if (!gateway.isBinderAlive()) return@withContext StorageAccess.ShizukuServiceStopped
                if (gateway.isPreV11()) return@withContext StorageAccess.Unavailable
                if (!gateway.hasPermission()) {
                    return@withContext if (gateway.shouldShowPermissionRationale()) {
                        StorageAccess.ShizukuPermissionDenied
                    } else {
                        StorageAccess.ShizukuPermissionRequired
                    }
                }
                try {
                    val uid = gateway.uid()
                    val root = gameRoot(gameId)
                    val remote = getService()
                    when {
                        !remote.exists(root) -> StorageAccess.FolderMissing
                        !remote.exists(absolutePath(GameConfigCatalog.targetFor(gameId))) ->
                            StorageAccess.FolderMissing
                        !remote.canReadAndReplace(
                            absolutePath(GameConfigCatalog.targetFor(gameId)),
                        ) -> StorageAccess.ShizukuFileAccessDenied
                        else -> StorageAccess.Granted(StorageRoute.Shizuku(uid))
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    service = null
                    StorageAccess.ShizukuServiceStopped
                }
            }

        override suspend fun read(target: ConfigTarget): GfxResult<ByteArray> =
            withContext(ioDispatcher) {
                try {
                    val remote = getService()
                    val path = absolutePath(target)
                    if (!remote.exists(path)) {
                        GfxResult.Failure(StorageError.FILE_NOT_FOUND)
                    } else {
                        GfxResult.Success(remote.readFile(path))
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    service = null
                    GfxResult.Failure(
                        if (gateway.isBinderAlive()) {
                            StorageError.ACCESS_DENIED
                        } else {
                            StorageError.SHIZUKU_SERVICE_DISCONNECTED
                        },
                    )
                }
            }

        override suspend fun writeWithBackup(
            target: ConfigTarget,
            content: ByteArray,
        ): EmptyGfxResult =
            withContext(ioDispatcher) {
                try {
                    if (getService().writeWithBackup(absolutePath(target), content)) {
                        GfxResult.Success(Unit)
                    } else {
                        GfxResult.Failure(StorageError.WRITE_FAILED)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    service = null
                    GfxResult.Failure(
                        if (gateway.isBinderAlive()) {
                            StorageError.ACCESS_DENIED
                        } else {
                            StorageError.SHIZUKU_SERVICE_DISCONNECTED
                        },
                    )
                }
            }

        override suspend fun restoreBackup(target: ConfigTarget): EmptyGfxResult =
            withContext(ioDispatcher) {
                try {
                    if (getService().restoreBackup(absolutePath(target))) {
                        GfxResult.Success(Unit)
                    } else {
                        GfxResult.Failure(StorageError.RESTORE_FAILED)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    service = null
                    GfxResult.Failure(StorageError.SHIZUKU_SERVICE_DISCONNECTED)
                }
            }

        private suspend fun getService(): IGfxFileService =
            service ?: serviceMutex.withLock {
                service ?: bindService().also { service = it }
            }

        private suspend fun bindService(): IGfxFileService {
            check(gateway.isBinderAlive()) { "Shizuku binder is not alive" }
            check(gateway.hasPermission()) {
                "Shizuku permission is not granted"
            }
            return gateway.bindFileService { service = null }
        }

        private fun absolutePath(target: ConfigTarget): String =
            "${gameRoot(target.gameId)}/${target.relativePath}"

        private fun gameRoot(gameId: GameId): String =
            "/storage/emulated/0/Android/data/${gameId.packageName}"
    }
