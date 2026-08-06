package pion.tech.pionbase.feature.gfxtool.domain.model

interface GfxError

sealed interface GfxResult<out T> {
    data class Success<T>(val data: T) : GfxResult<T>

    data class Failure(val error: GfxError) : GfxResult<Nothing>
}

typealias EmptyGfxResult = GfxResult<Unit>

enum class ConfigError : GfxError {
    EMPTY_FILE,
    CORRUPTED,
    UNSUPPORTED_FORMAT,
    UNSUPPORTED_VERSION,
    INVALID_VALUE,
    SERIALIZATION_FAILED,
    VERIFICATION_FAILED,
}

enum class StorageError : GfxError {
    ACCESS_DENIED,
    INVALID_GRANT,
    FOLDER_NOT_FOUND,
    FILE_NOT_FOUND,
    READ_ONLY,
    DISK_FULL,
    PROVIDER_ERROR,
    BACKUP_FAILED,
    WRITE_FAILED,
    VERIFICATION_FAILED,
    RESTORE_FAILED,
    SHIZUKU_UNAVAILABLE,
    SHIZUKU_PERMISSION_DENIED,
    SHIZUKU_SERVICE_DISCONNECTED,
    UNSUPPORTED_ROUTE,
    UNKNOWN,
}

sealed interface StorageRoute {
    data object Saf : StorageRoute

    data class Shizuku(val uid: Int) : StorageRoute
}

sealed interface StorageAccess {
    data class Granted(val route: StorageRoute) : StorageAccess

    data object FolderMissing : StorageAccess

    data object SafSelectionRequired : StorageAccess

    data object SafProviderRestricted : StorageAccess

    data object ShizukuNotInstalled : StorageAccess

    data object ShizukuServiceStopped : StorageAccess

    data object ShizukuPermissionRequired : StorageAccess

    data object ShizukuPermissionDenied : StorageAccess

    data object ShizukuFileAccessDenied : StorageAccess

    data object Unavailable : StorageAccess
}
