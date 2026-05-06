package top.inept.videomcp.exception.client

class BilibiliApiException(
    val biliCode: Int,
    override val message: String
) : RuntimeException("Bilibili API error: code=$biliCode, message=$message")
