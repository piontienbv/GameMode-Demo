package pion.tech.pionbase.feature.gfxtool.data.storage.saf

import android.content.Intent
import android.provider.DocumentsContract
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import javax.inject.Inject

class SafIntentFactory
    @Inject
    constructor() {
        fun create(gameId: GameId): Intent {
            val documentId = "primary:Android/data/${gameId.packageName}"
            val treeUri =
                DocumentsContract.buildTreeDocumentUri(
                    EXTERNAL_STORAGE_AUTHORITY,
                    documentId,
                )
            val initialUri =
                DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    documentId,
                )
            return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
            }
        }

        private companion object {
            const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
        }
    }
