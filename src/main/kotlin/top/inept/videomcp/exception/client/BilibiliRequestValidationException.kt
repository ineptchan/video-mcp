package top.inept.videomcp.exception.client

class BilibiliRequestValidationException(
    override val message: String
) : RuntimeException("Bilibili request validation failed: $message")