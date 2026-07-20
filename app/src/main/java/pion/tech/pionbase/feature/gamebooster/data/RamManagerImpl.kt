package pion.tech.pionbase.feature.gamebooster.data

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import pion.tech.pionbase.feature.gamebooster.domain.RamManager
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

class RamManagerImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : RamManager {
        private val activityManager = context.getSystemService(ActivityManager::class.java)
        private val packageManager = context.packageManager

        override suspend fun clearMemory(whitelist: List<String>): Long =
            withContext(Dispatchers.IO) {
                val availableMemoryBefore = getAvailableMemoryBytes()
                val protectedPackages = whitelist.toHashSet()

                getInstalledApplications()
                    .asSequence()
                    .filterNot { applicationInfo -> applicationInfo.isSystemApplication() }
                    .map(ApplicationInfo::packageName)
                    .filterNot { packageName -> packageName == context.packageName }
                    .filterNot(protectedPackages::contains)
                    .forEach(activityManager::killBackgroundProcesses)

                delay(MEMORY_RECLAIM_DELAY_MILLIS.milliseconds)

                val freedBytes = getAvailableMemoryBytes() - availableMemoryBefore
                freedBytes.coerceAtLeast(0L) / BYTES_PER_MEGABYTE
            }

        private fun getAvailableMemoryBytes(): Long {
            val memoryInfo = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            return memoryInfo.availMem
        }

        private fun ApplicationInfo.isSystemApplication(): Boolean =
            flags and ApplicationInfo.FLAG_SYSTEM != 0

        @Suppress("DEPRECATION")
        private fun getInstalledApplications(): List<ApplicationInfo> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledApplications(
                    PackageManager.ApplicationInfoFlags.of(0L),
                )
            } else {
                // The typed flags overload only exists on API 33+. This is the required API 29-32
                // compatibility overload.
                packageManager.getInstalledApplications(0)
            }

        private companion object {
            const val MEMORY_RECLAIM_DELAY_MILLIS = 1_000L
            const val BYTES_PER_MEGABYTE = 1024L * 1024L
        }
    }
