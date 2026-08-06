package pion.tech.pionbase.feature.gfxtool.data.storage.saf

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId

@RunWith(AndroidJUnit4::class)
class SafIntentFactoryTest {
    @Test
    fun createsCanonicalPersistableTreeIntentForSelectedGame() {
        val intent = SafIntentFactory().create(GameId.PUBG_MOBILE)

        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, intent.action)
        val initialUri =
            intent.getParcelableExtra<Uri>(DocumentsContract.EXTRA_INITIAL_URI)
        assertEquals(
            "content://com.android.externalstorage.documents/tree/" +
                "primary%3AAndroid%2Fdata%2Fcom.vng.pubgmobile/document/" +
                "primary%3AAndroid%2Fdata%2Fcom.vng.pubgmobile",
            initialUri.toString(),
        )
        val requiredFlags =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        assertTrue(intent.flags and requiredFlags == requiredFlags)
    }
}
