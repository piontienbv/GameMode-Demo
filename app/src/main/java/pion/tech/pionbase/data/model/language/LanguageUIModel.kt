package pion.tech.pionbase.data.model.language

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class LanguageUIModel(
    val thumbnail: String,
    val nameCountry: String,
    val localeCode: String,
    var isSelected: Boolean,
) : Parcelable

fun LanguageDtoModel.toPresentation() =
    LanguageUIModel(
        thumbnail = this.thumbnail,
        nameCountry = this.nameCountry,
        localeCode = this.localeCode,
        isSelected = false,
    )
