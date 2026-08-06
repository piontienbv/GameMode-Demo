package pion.tech.pionbase.feature.gfxtool.data.storage.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

class ShizukuPathPolicyTest {
    @Test
    fun `package root is allowed`() {
        val path = "/storage/emulated/0/Android/data/com.vng.pubgmobile"

        assertEquals(File(path).canonicalFile, checkedGameDataFile(path))
    }

    @Test
    fun `file below package root is allowed`() {
        val path = "/storage/emulated/0/Android/data/com.vng.pubgmobile/files/Active.sav"

        assertEquals(File(path).canonicalFile, checkedGameDataFile(path))
    }

    @Test
    fun `package name prefix is not allowed`() {
        val path = "/storage/emulated/0/Android/data/com.vng.pubgmobile.fake/files/Active.sav"

        assertThrows(IllegalArgumentException::class.java) {
            checkedGameDataFile(path)
        }
    }

    @Test
    fun `parent traversal outside package root is not allowed`() {
        val path = "/storage/emulated/0/Android/data/com.vng.pubgmobile/../other.game/files/config"

        assertThrows(IllegalArgumentException::class.java) {
            checkedGameDataFile(path)
        }
    }
}
