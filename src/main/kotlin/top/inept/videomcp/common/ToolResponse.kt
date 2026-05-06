package top.inept.videomcp.common

data class ToolResponse<T>(
    val ok: Boolean,
    val data: T? = null,
    val errorCode: String? = null,
    val message: String? = null
)