package top.inept.videomcp.common

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class BilibiliResponse<T>(
    val code: Int,
    val message: String? = null,
    val data: T? = null,
)