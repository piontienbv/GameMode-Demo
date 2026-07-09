package pion.tech.pionbase.data.model.template

import com.squareup.moshi.Json

data class TemplateResponseDtoModel(
    @Json(name = "id")
    val id: String,
    @Json(name = "name")
    val name: String,
    @Json(name = "status")
    val status: Boolean,
    @Json(name = "is_pro")
    val isPro: Boolean? = null,
    @Json(name = "custom_fields")
    val customField: TemplateDtoModel,
)
