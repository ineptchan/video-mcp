package top.inept.videomcp.extensions

import top.inept.videomcp.common.BilibiliResponse
import top.inept.videomcp.exception.client.BilibiliApiException

fun <T : Any> BilibiliResponse<T>.dataOrThrow(): T {
    if (code != 0) {
        throw BilibiliApiException(
            biliCode = code,
            message = message ?: "Unknown Bilibili API error"
        )
    }
    return data ?: throw BilibiliApiException(
        biliCode = code,
        message = "Bilibili API response data is null"
    )
}