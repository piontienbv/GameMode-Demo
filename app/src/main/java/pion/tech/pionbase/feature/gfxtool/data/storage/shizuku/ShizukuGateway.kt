package pion.tech.pionbase.feature.gfxtool.data.storage.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import pion.tech.pionbase.BuildConfig
import rikka.shizuku.Shizuku
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface ShizukuGateway {
    fun isInstalled(): Boolean

    fun isBinderAlive(): Boolean

    fun isPreV11(): Boolean

    fun hasPermission(): Boolean

    fun shouldShowPermissionRationale(): Boolean

    fun uid(): Int

    suspend fun bindFileService(onDisconnected: () -> Unit): IGfxFileService
}

class ShizukuServiceBindingException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

@Singleton
class AndroidShizukuGateway
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : ShizukuGateway {
        @Suppress("DEPRECATION")
        override fun isInstalled(): Boolean =
            try {
                context.packageManager.getApplicationInfo(SHIZUKU_PACKAGE, 0)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }

        override fun isBinderAlive(): Boolean = Shizuku.pingBinder()

        override fun isPreV11(): Boolean = Shizuku.isPreV11()

        override fun hasPermission(): Boolean =
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

        override fun shouldShowPermissionRationale(): Boolean =
            Shizuku.shouldShowRequestPermissionRationale()

        override fun uid(): Int = Shizuku.getUid()

        override suspend fun bindFileService(onDisconnected: () -> Unit): IGfxFileService =
            try {
                withTimeout(BIND_TIMEOUT_MILLIS) {
                    suspendCancellableCoroutine { continuation ->
                        val args = createUserServiceArgs()
                        lateinit var connection: ServiceConnection
                        connection =
                            object : ServiceConnection {
                                override fun onServiceConnected(
                                    name: ComponentName?,
                                    binder: IBinder?,
                                ) {
                                    val remote = IGfxFileService.Stub.asInterface(binder)
                                    if (!continuation.isActive) return
                                    if (remote == null) {
                                        unbindQuietly(args, connection)
                                        continuation.resumeWithException(
                                            ShizukuServiceBindingException(
                                                "Missing Shizuku user-service binder",
                                            ),
                                        )
                                    } else {
                                        continuation.resume(remote)
                                    }
                                }

                                override fun onServiceDisconnected(name: ComponentName?) {
                                    onDisconnected()
                                    if (continuation.isActive) {
                                        continuation.resumeWithException(
                                            ShizukuServiceBindingException(
                                                "Shizuku user service disconnected",
                                            ),
                                        )
                                    }
                                }
                            }
                        continuation.invokeOnCancellation {
                            unbindQuietly(args, connection)
                        }
                        try {
                            Shizuku.bindUserService(args, connection)
                        } catch (error: Exception) {
                            if (continuation.isActive) {
                                unbindQuietly(args, connection)
                                continuation.resumeWithException(error)
                            }
                        }
                    }
                }
            } catch (error: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                throw ShizukuServiceBindingException(
                    "Timed out while binding the Shizuku user service",
                    error,
                )
            }

        private fun createUserServiceArgs(): Shizuku.UserServiceArgs =
            Shizuku
                .UserServiceArgs(
                    ComponentName(context, GfxShizukuUserService::class.java),
                ).processNameSuffix("gfx_file")
                .debuggable(BuildConfig.DEBUG)
                .version(USER_SERVICE_VERSION)
                .tag(USER_SERVICE_TAG)
                .daemon(false)

        private fun unbindQuietly(
            args: Shizuku.UserServiceArgs,
            connection: ServiceConnection,
        ) {
            runCatching {
                Shizuku.unbindUserService(args, connection, false)
            }
        }

        private companion object {
            const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
            const val USER_SERVICE_VERSION = 4
            const val USER_SERVICE_TAG = "gfx-file-service"
            const val BIND_TIMEOUT_MILLIS = 10_000L
        }
    }
