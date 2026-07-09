package pion.tech.pionbase.data.model.appCategory

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class AppCategoryUIModel(
    val id: String,
    val name: String,
) : Parcelable

fun AppCategoryDtoModel.toPresentation(): AppCategoryUIModel = AppCategoryUIModel(id = this.id, name = this.name)
