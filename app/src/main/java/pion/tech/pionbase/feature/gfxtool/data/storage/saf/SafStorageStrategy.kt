package pion.tech.pionbase.feature.gfxtool.data.storage.saf

import android.content.ContentResolver
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import pion.tech.pionbase.feature.gfxtool.data.storage.StorageStrategy
import pion.tech.pionbase.feature.gfxtool.di.GfxIoDispatcher
import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigTarget
import pion.tech.pionbase.feature.gfxtool.domain.model.EmptyGfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageError
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageRoute
import java.io.FileNotFoundException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SafStorageStrategy
    @Inject
    constructor(
        private val contentResolver: ContentResolver,
        private val grantStore: SafGrantStore,
        @GfxIoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : StorageStrategy {
        override suspend fun probe(gameId: GameId): StorageAccess =
            withContext(ioDispatcher) {
                val treeUri = grantStore.get(gameId) ?: return@withContext StorageAccess.SafSelectionRequired
                if (!hasPersistedWriteGrant(treeUri)) {
                    grantStore.remove(gameId)
                    return@withContext StorageAccess.SafSelectionRequired
                }
                try {
                    val root = treeDocumentUri(treeUri)
                    if (queryDisplayName(root) == null) {
                        grantStore.remove(gameId)
                        StorageAccess.FolderMissing
                    } else if (findChild(treeUri, root, "files") == null) {
                        StorageAccess.FolderMissing
                    } else {
                        StorageAccess.Granted(StorageRoute.Saf)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    grantStore.remove(gameId)
                    StorageAccess.SafProviderRestricted
                }
            }

        suspend fun acceptGrant(
            gameId: GameId,
            uri: Uri,
            resultFlags: Int,
        ): EmptyGfxResult =
            withContext(ioDispatcher) {
                val expectedSuffix = "Android/data/${gameId.packageName}"
                val documentId =
                    try {
                        DocumentsContract.getTreeDocumentId(uri)
                    } catch (_: Exception) {
                        return@withContext GfxResult.Failure(StorageError.INVALID_GRANT)
                    }
                if (!documentId.substringAfter(':').replace('\\', '/').endsWith(expectedSuffix)) {
                    return@withContext GfxResult.Failure(StorageError.INVALID_GRANT)
                }
                val takeFlags =
                    resultFlags and
                        (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                if (takeFlags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION == 0) {
                    return@withContext GfxResult.Failure(StorageError.READ_ONLY)
                }
                try {
                    contentResolver.takePersistableUriPermission(uri, takeFlags)
                    if (queryDisplayName(treeDocumentUri(uri)) == null) {
                        return@withContext GfxResult.Failure(StorageError.INVALID_GRANT)
                    }
                    grantStore.put(gameId, uri)
                    GfxResult.Success(Unit)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    GfxResult.Failure(mapStorageException(e))
                }
            }

        override suspend fun read(target: ConfigTarget): GfxResult<ByteArray> =
            withContext(ioDispatcher) {
                val treeUri =
                    grantStore.get(target.gameId)
                        ?: return@withContext GfxResult.Failure(StorageError.ACCESS_DENIED)
                try {
                    val document =
                        resolve(treeUri, target.relativePath, createParents = false)
                            ?: return@withContext GfxResult.Failure(StorageError.FILE_NOT_FOUND)
                    contentResolver.openInputStream(document)?.use {
                        GfxResult.Success(it.readBytes())
                    } ?: GfxResult.Failure(StorageError.FILE_NOT_FOUND)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    GfxResult.Failure(mapStorageException(e))
                }
            }

        override suspend fun writeWithBackup(
            target: ConfigTarget,
            content: ByteArray,
        ): EmptyGfxResult =
            withContext(ioDispatcher) {
                val treeUri =
                    grantStore.get(target.gameId)
                        ?: return@withContext GfxResult.Failure(StorageError.ACCESS_DENIED)
                try {
                    val parentPath = target.relativePath.substringBeforeLast('/', "")
                    val fileName = target.relativePath.substringAfterLast('/')
                    val parent =
                        resolveDirectory(treeUri, parentPath, createParents = true)
                            ?: return@withContext GfxResult.Failure(StorageError.FOLDER_NOT_FOUND)
                    val existing = findChild(treeUri, parent, fileName)
                    val originalContent = existing?.let(::readDocument)
                    if (existing != null) {
                        val backupName = "$fileName.bak"
                        if (findChild(treeUri, parent, backupName) == null) {
                            val backup =
                                DocumentsContract.createDocument(
                                    contentResolver,
                                    parent,
                                    MIME_BINARY,
                                    backupName,
                                ) ?: return@withContext GfxResult.Failure(StorageError.BACKUP_FAILED)
                            val original = checkNotNull(originalContent)
                            if (!writeDocument(backup, original) || !readDocument(backup).contentEquals(original)) {
                                DocumentsContract.deleteDocument(contentResolver, backup)
                                return@withContext GfxResult.Failure(StorageError.BACKUP_FAILED)
                            }
                        }
                    }

                    val tempName = "$fileName.gfx.tmp"
                    findChild(treeUri, parent, tempName)?.let {
                        DocumentsContract.deleteDocument(contentResolver, it)
                    }
                    val temp =
                        DocumentsContract.createDocument(contentResolver, parent, MIME_BINARY, tempName)
                            ?: return@withContext GfxResult.Failure(StorageError.WRITE_FAILED)
                    if (!writeDocument(temp, content) || !readDocument(temp).contentEquals(content)) {
                        DocumentsContract.deleteDocument(contentResolver, temp)
                        return@withContext GfxResult.Failure(StorageError.VERIFICATION_FAILED)
                    }
                    existing?.let { DocumentsContract.deleteDocument(contentResolver, it) }
                    val replacement =
                        DocumentsContract.renameDocument(contentResolver, temp, fileName)
                            ?: DocumentsContract
                                .createDocument(contentResolver, parent, MIME_BINARY, fileName)
                                ?.takeIf { writeDocument(it, content) }
                    if (replacement == null || !readDocument(replacement).contentEquals(content)) {
                        originalContent?.let { original ->
                            findChild(treeUri, parent, fileName)?.let {
                                DocumentsContract.deleteDocument(contentResolver, it)
                            }
                            DocumentsContract
                                .createDocument(contentResolver, parent, MIME_BINARY, fileName)
                                ?.let { writeDocument(it, original) }
                        }
                        return@withContext GfxResult.Failure(StorageError.WRITE_FAILED)
                    }
                    GfxResult.Success(Unit)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    GfxResult.Failure(mapStorageException(e))
                }
            }

        override suspend fun restoreBackup(target: ConfigTarget): EmptyGfxResult =
            withContext(ioDispatcher) {
                val treeUri =
                    grantStore.get(target.gameId)
                        ?: return@withContext GfxResult.Failure(StorageError.ACCESS_DENIED)
                try {
                    val parentPath = target.relativePath.substringBeforeLast('/', "")
                    val fileName = target.relativePath.substringAfterLast('/')
                    val parent =
                        resolveDirectory(treeUri, parentPath, createParents = false)
                            ?: return@withContext GfxResult.Failure(StorageError.FOLDER_NOT_FOUND)
                    val backup =
                        findChild(treeUri, parent, "$fileName.bak")
                            ?: return@withContext GfxResult.Failure(StorageError.FILE_NOT_FOUND)
                    replaceWithoutBackup(treeUri, parent, fileName, readDocument(backup))
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    GfxResult.Failure(mapStorageException(e))
                }
            }

        private fun replaceWithoutBackup(
            treeUri: Uri,
            parent: Uri,
            fileName: String,
            content: ByteArray,
        ): EmptyGfxResult {
            val existing = findChild(treeUri, parent, fileName)
            findChild(treeUri, parent, "$fileName.restore.tmp")?.let {
                DocumentsContract.deleteDocument(contentResolver, it)
            }
            val temp =
                DocumentsContract.createDocument(contentResolver, parent, MIME_BINARY, "$fileName.restore.tmp")
                    ?: return GfxResult.Failure(StorageError.RESTORE_FAILED)
            if (!writeDocument(temp, content) || !readDocument(temp).contentEquals(content)) {
                DocumentsContract.deleteDocument(contentResolver, temp)
                return GfxResult.Failure(StorageError.RESTORE_FAILED)
            }
            existing?.let { DocumentsContract.deleteDocument(contentResolver, it) }
            val renamed = DocumentsContract.renameDocument(contentResolver, temp, fileName)
            return if (renamed != null && readDocument(renamed).contentEquals(content)) {
                GfxResult.Success(Unit)
            } else {
                GfxResult.Failure(StorageError.RESTORE_FAILED)
            }
        }

        private fun hasPersistedWriteGrant(uri: Uri): Boolean =
            contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && it.isWritePermission
            }

        private fun resolve(
            treeUri: Uri,
            relativePath: String,
            createParents: Boolean,
        ): Uri? {
            val parentPath = relativePath.substringBeforeLast('/', "")
            val fileName = relativePath.substringAfterLast('/')
            val parent = resolveDirectory(treeUri, parentPath, createParents) ?: return null
            return findChild(treeUri, parent, fileName)
        }

        private fun resolveDirectory(
            treeUri: Uri,
            relativePath: String,
            createParents: Boolean,
        ): Uri? {
            var current = treeDocumentUri(treeUri)
            if (relativePath.isBlank()) return current
            relativePath.split('/').forEachIndexed { index, segment ->
                val child = findChild(treeUri, current, segment)
                if (child != null) {
                    current = child
                } else {
                    if (!createParents || index == 0) return null
                    current =
                        DocumentsContract.createDocument(
                            contentResolver,
                            current,
                            DocumentsContract.Document.MIME_TYPE_DIR,
                            segment,
                        ) ?: return null
                }
            }
            return current
        }

        private fun findChild(
            treeUri: Uri,
            parent: Uri,
            displayName: String,
        ): Uri? {
            val parentId = DocumentsContract.getDocumentId(parent)
            val children =
                DocumentsContract.buildChildDocumentsUriUsingTree(
                    treeUri,
                    parentId,
                )
            contentResolver
                .query(
                    children,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    ),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        if (cursor.getString(1) == displayName) {
                            return DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                        }
                    }
                }
            return null
        }

        private fun queryDisplayName(uri: Uri): String? =
            contentResolver
                .query(
                    uri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor -> cursor.firstString() }

        private fun Cursor.firstString(): String? = if (moveToFirst()) getString(0) else null

        private fun treeDocumentUri(treeUri: Uri): Uri =
            DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )

        private fun readDocument(uri: Uri): ByteArray =
            contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw FileNotFoundException(uri.toString())

        private fun writeDocument(
            uri: Uri,
            content: ByteArray,
        ): Boolean {
            contentResolver.openFileDescriptor(uri, "rwt")?.use { descriptor ->
                ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { output ->
                    output.write(content)
                    output.flush()
                }
                return true
            }
            return false
        }

        private fun mapStorageException(error: Exception): StorageError =
            when (error) {
                is SecurityException -> StorageError.ACCESS_DENIED
                is FileNotFoundException -> StorageError.FILE_NOT_FOUND
                is IOException -> StorageError.PROVIDER_ERROR
                else -> StorageError.UNKNOWN
            }

        private companion object {
            const val MIME_BINARY = "application/octet-stream"
        }
    }
