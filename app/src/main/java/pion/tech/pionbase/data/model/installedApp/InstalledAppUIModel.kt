package pion.tech.pionbase.data.model.installedApp

import android.graphics.drawable.Drawable
import android.os.Parcelable
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize

@Parcelize
data class InstalledAppUIModel(
    val packageName: String,
    val appName: String,
    val versionName: String?,
    val isSystemApp: Boolean,
) : Parcelable {
    @IgnoredOnParcel
    var icon: Drawable? = null
}

fun InstalledAppDtoModel.toPresentation(): InstalledAppUIModel =
    InstalledAppUIModel(
        packageName = this.packageName,
        appName = this.appName,
        versionName = this.versionName,
        isSystemApp = this.isSystemApp,
    ).apply {
        icon = this@toPresentation.icon
    }
