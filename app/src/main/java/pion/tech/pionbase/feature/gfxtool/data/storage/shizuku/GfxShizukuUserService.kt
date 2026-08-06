package pion.tech.pionbase.feature.gfxtool.data.storage.shizuku

import java.io.File
import java.io.FileNotFoundException
import kotlin.system.exitProcess

class GfxShizukuUserService : IGfxFileService.Stub() {
    override fun exists(path: String): Boolean = checkedGameDataFile(path).exists()

    override fun readFile(path: String): ByteArray {
        val file = checkedGameDataFile(path)
        if (!file.isFile) throw FileNotFoundException(path)
        return file.readBytes()
    }

    override fun writeWithBackup(
        path: String,
        content: ByteArray,
    ): Boolean {
        val target = checkedGameDataFile(path)
        val parent = target.parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs()) return false
        val backup = File(parent, "${target.name}.bak")
        if (target.isFile && !backup.exists()) {
            target.copyTo(backup, overwrite = false)
            if (!backup.readBytes().contentEquals(target.readBytes())) return false
        }
        return replaceVerified(target, content)
    }

    override fun restoreBackup(path: String): Boolean {
        val target = checkedGameDataFile(path)
        val backup = File(target.parentFile, "${target.name}.bak")
        if (!backup.isFile) return false
        return replaceVerified(target, backup.readBytes())
    }

    override fun canReadAndReplace(path: String): Boolean {
        val target = checkedGameDataFile(path)
        val parent = target.parentFile ?: return false
        return target.isFile &&
                target.canRead() &&
                parent.isDirectory &&
                parent.canWrite()
    }

    override fun destroy() {
        exitProcess(0)
    }

    private fun replaceVerified(
        target: File,
        content: ByteArray,
    ): Boolean {
        val parent = target.parentFile ?: return false
        val temp = File(parent, "${target.name}.gfx.tmp")
        if (temp.exists() && !temp.delete()) return false
        temp.outputStream().use {
            it.write(content)
            it.flush()
            it.fd.sync()
        }
        if (!temp.readBytes().contentEquals(content)) {
            temp.delete()
            return false
        }
        if (target.exists() && !target.delete()) {
            temp.delete()
            return false
        }
        if (!temp.renameTo(target)) return false
        return target.readBytes().contentEquals(content)
    }

}

internal fun checkedGameDataFile(path: String): File {
    val candidate = File(path).canonicalFile
    val allowedRoot = File("/storage/emulated/0/Android/data").canonicalFile
    require(candidate.path.startsWith(allowedRoot.path + File.separator)) {
        "Path is outside the allowed external game-data root"
    }
    require(
        ALLOWED_PACKAGES.any { packageName ->
            val packageRoot = File(allowedRoot, packageName).canonicalFile
            candidate == packageRoot ||
                    candidate.path.startsWith(packageRoot.path + File.separator)
        },
    ) {
        "Package is not allowlisted"
    }
    return candidate
}

private val ALLOWED_PACKAGES =
    setOf(
        "com.vng.pubgmobile",
        "com.dts.freefireth",
        "com.vng.codmvn",
        "com.roblox.client",
    )
