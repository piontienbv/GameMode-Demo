package pion.tech.pionbase.data.model

import com.squareup.moshi.Json

data class ApiObjectResponseData<T>(
    @Json(name = "message")
    var message: String,
    @Json(name = "data")
    var dataResponse: T,
    @Json(name = "status")
    var status: Int,
)
