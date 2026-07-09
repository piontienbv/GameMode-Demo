package pion.tech.pionbase.data.model.template

import com.squareup.moshi.Json

data class TemplateDtoModel(
    @Json(name = "name")
    val name: String? = null,
    @Json(name = "duration")
    val duration: String? = null,
    @Json(name = "video_preview")
    val videoPreview: String? = null,
    @Json(name = "aspect_ratio")
    val aspectRatio: String? = null,
    @Json(name = "music")
    val music: String? = null,
    @Json(name = "thumbnail")
    val thumbnail: String? = null,
    @Json(name = "template_type")
    val templateType: String? = null,
    @Json(name = "image_model")
    val imageModel: String? = null,
    @Json(name = "category_id")
    val categoryId: String? = null,
    @Json(name = "country_id")
    val countryId: String? = null,
)
