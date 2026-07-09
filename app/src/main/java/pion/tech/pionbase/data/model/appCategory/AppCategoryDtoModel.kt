package pion.tech.pionbase.data.model.appCategory

import com.squareup.moshi.Json

data class AppCategoryDtoModel(
    @Json(name = "id")
    val id: String,
    @Json(name = "name")
    val name: String,
)
