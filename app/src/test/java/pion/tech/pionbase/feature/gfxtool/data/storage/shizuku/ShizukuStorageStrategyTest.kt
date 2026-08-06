package pion.tech.pionbase.feature.gfxtool.data.storage.shizuku

import android.os.IBinder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageRoute

@OptIn(ExperimentalCoroutinesApi::class)
class ShizukuStorageStrategyTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Test
    fun `probe reports shizuku not installed without binding`() =
        runTest(dispatcher) {
            val gateway = FakeShizukuGateway(installed = false)

            val result = ShizukuStorageStrategy(gateway, dispatcher).probe(GameId.PUBG_MOBILE)

            assertEquals(StorageAccess.ShizukuNotInstalled, result)
            assertEquals(0, gateway.bindCount)
        }

    @Test
    fun `probe reports stopped binder without binding`() =
        runTest(dispatcher) {
            val gateway = FakeShizukuGateway(binderAlive = false)

            val result = ShizukuStorageStrategy(gateway, dispatcher).probe(GameId.PUBG_MOBILE)

            assertEquals(StorageAccess.ShizukuServiceStopped, result)
            assertEquals(0, gateway.bindCount)
        }

    @Test
    fun `probe distinguishes required and denied permission`() =
        runTest(dispatcher) {
            val required = FakeShizukuGateway(permission = false)
            val denied =
                FakeShizukuGateway(
                    permission = false,
                    showPermissionRationale = true,
                )

            assertEquals(
                StorageAccess.ShizukuPermissionRequired,
                ShizukuStorageStrategy(required, dispatcher).probe(GameId.PUBG_MOBILE),
            )
            assertEquals(
                StorageAccess.ShizukuPermissionDenied,
                ShizukuStorageStrategy(denied, dispatcher).probe(GameId.PUBG_MOBILE),
            )
        }

    @Test
    fun `probe grants route and reuses connected service`() =
        runTest(dispatcher) {
            val gateway = FakeShizukuGateway()
            val strategy = ShizukuStorageStrategy(gateway, dispatcher)

            val first = strategy.probe(GameId.PUBG_MOBILE)
            val second = strategy.probe(GameId.PUBG_MOBILE)

            assertEquals(StorageAccess.Granted(StorageRoute.Shizuku(uid = 2000)), first)
            assertEquals(first, second)
            assertEquals(1, gateway.bindCount)
        }

    @Test
    fun `probe reports private game file instead of granting route`() =
        runTest(dispatcher) {
            val gateway = FakeShizukuGateway(canReadAndReplace = false)

            val result = ShizukuStorageStrategy(gateway, dispatcher).probe(GameId.PUBG_MOBILE)

            assertEquals(StorageAccess.ShizukuFileAccessDenied, result)
        }

    @Test
    fun `service disconnect clears cache and next probe binds again`() =
        runTest(dispatcher) {
            val gateway = FakeShizukuGateway()
            val strategy = ShizukuStorageStrategy(gateway, dispatcher)
            strategy.probe(GameId.PUBG_MOBILE)

            gateway.disconnect()
            strategy.probe(GameId.PUBG_MOBILE)

            assertEquals(2, gateway.bindCount)
        }

    @Test
    fun `binding failure maps to service stopped`() =
        runTest(dispatcher) {
            val gateway =
                FakeShizukuGateway(
                    bindFailure = ShizukuServiceBindingException("timeout"),
                )

            val result = ShizukuStorageStrategy(gateway, dispatcher).probe(GameId.PUBG_MOBILE)

            assertEquals(StorageAccess.ShizukuServiceStopped, result)
        }

    private class FakeShizukuGateway(
        private val installed: Boolean = true,
        private val binderAlive: Boolean = true,
        private val preV11: Boolean = false,
        private val permission: Boolean = true,
        private val showPermissionRationale: Boolean = false,
        private val bindFailure: Exception? = null,
        private val canReadAndReplace: Boolean = true,
    ) : ShizukuGateway {
        var bindCount = 0
        private var onDisconnected: (() -> Unit)? = null

        private val fileService =
            object : IGfxFileService {
                override fun exists(path: String): Boolean = true

                override fun readFile(path: String): ByteArray = byteArrayOf(1)

                override fun writeWithBackup(
                    path: String,
                    content: ByteArray,
                ): Boolean = true

                override fun restoreBackup(path: String): Boolean = true

                override fun canReadAndReplace(path: String): Boolean = canReadAndReplace

                override fun destroy() = Unit

                override fun asBinder(): IBinder = error("Binder is not used by this unit test")
            }

        override fun isInstalled(): Boolean = installed

        override fun isBinderAlive(): Boolean = binderAlive

        override fun isPreV11(): Boolean = preV11

        override fun hasPermission(): Boolean = permission

        override fun shouldShowPermissionRationale(): Boolean = showPermissionRationale

        override fun uid(): Int = 2000

        override suspend fun bindFileService(onDisconnected: () -> Unit): IGfxFileService {
            bindCount++
            bindFailure?.let { throw it }
            this.onDisconnected = onDisconnected
            return fileService
        }

        fun disconnect() {
            onDisconnected?.invoke()
        }
    }
}
