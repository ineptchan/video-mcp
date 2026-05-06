package top.inept.videomcp.tools.bilibili

import jakarta.validation.constraints.Positive
import org.springframework.ai.mcp.annotation.McpTool
import org.springframework.ai.mcp.annotation.McpToolParam
import org.springframework.stereotype.Service
import org.springframework.validation.annotation.Validated
import top.inept.videomcp.clients.bilibili.VideoClient
import top.inept.videomcp.clients.bilibili.response.VideoInfoResponse
import top.inept.videomcp.clients.bilibili.response.VideoOnlineTotalResponse
import top.inept.videomcp.clients.bilibili.response.VideoViewResponse
import top.inept.videomcp.common.BilibiliResponse
import top.inept.videomcp.exception.client.BilibiliApiException
import top.inept.videomcp.exception.client.BilibiliRequestValidationException
import top.inept.videomcp.extensions.dataOrThrow
import top.inept.videomcp.validation.bilibili.AtLeastOneVideoId

@Validated
@Service
class VideoMcpTools(
    private val videoClient: VideoClient
) {
    @AtLeastOneVideoId
    @McpTool(
        name = "bilibili_video_info",
        annotations = McpTool.McpAnnotations(
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
        ),
        description = """
            Get selected detailed metadata for a Bilibili video from the web view API.
            Either aid or bvid must be provided.
            Pass cookie only when the target video requires login, for example SESSDATA=...
            Read-only.

            Parameters:
            - aid: Optional Bilibili AV id, for example 13502509.
            - bvid: Optional Bilibili BV id, for example BV1ex411J7GE.
            - cookie: Optional Cookie header value. Required only for videos that are not accessible to guests.

            Returns:
            - bvid, aid, videos, copyright, pic, title, pubdate, ctime, desc, state, duration.
            - owner, stat, argue_info, dynamic, cid, dimension, pages, subtitle.
            - is_cooperation from rights.is_cooperation.

            State values:
            - 1: orange approved; 0: public; -1: pending review; -2: rejected; -3: police locked;
              -4: locked by duplicate/collision; -5: admin locked; -6: repair pending review;
              -7: delayed review; -8: replacement pending review; -9: waiting transcoding;
              -10: delayed audit; -11: source pending repair; -12: transfer failed;
              -13: comment permission pending review; -14: temporary recycle bin;
              -15: distributing; -16: transcoding failed; -20: draft not submitted;
              -30: submitted; -40: scheduled publish; -50: owner-only; -100: deleted by user.
        """
    )
    fun getVideoInfo(
        @McpToolParam(
            description = "Bilibili AV id, for example 13502509. Either aid or bvid is required.",
            required = false
        )
        aid: String?,
        @McpToolParam(
            description = "Bilibili BV id, for example BV1ex411J7GE. Either aid or bvid is required.",
            required = false
        )
        bvid: String?,
        @McpToolParam(
            description = "Optional Cookie header value, for example SESSDATA=... Use only for videos requiring login.",
            required = false
        )
        cookie: String?,
    ): VideoInfoResponse {
        val response = videoClient.getView(
            aid = aid,
            bvid = bvid,
            cookie = cookie
        )
        val data = response.videoInfoDataOrThrow(aid = aid, bvid = bvid)

        return VideoInfoResponse.from(data)
    }

    @AtLeastOneVideoId
    @McpTool(
        name = "bilibili_video_online_total",
        annotations = McpTool.McpAnnotations(
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
        ),
        description = """
            Get the current online viewer count for a specific Bilibili video page.
            Either aid or bvid must be provided, and cid is required.
            Use this tool when the caller already knows the concrete cid.
            Read-only.

            Parameters:
            - aid: Optional Bilibili AV id, for example 170001.
            - bvid: Optional Bilibili BV id, for example BV1xx411c7mD.
            - cid: Required Bilibili page cid. Must be a positive integer.

            Returns:
            - total: Total online viewer count across all clients, displayed as Bilibili text, for example "10万+".
            - count: Current online viewer count on the web client, displayed as Bilibili text.
        """
    )
    fun getOnlineTotal(
        @McpToolParam(
            description = "Bilibili AV id, for example 170001. Either aid or bvid is required.",
            required = false
        )
        aid: String?,
        @McpToolParam(
            description = "Bilibili BV id, for example BV1xx411c7mD. Either aid or bvid is required.",
            required = false
        )
        bvid: String?,
        @Positive(message = "cid must be a positive number.")
        @McpToolParam(
            description = "Bilibili video cid. This identifies the concrete video part/page. Must be a positive integer.",
            required = true
        )
        cid: Long
    ): VideoOnlineTotalResponse {
        return videoClient.getOnlineTotal(
            aid = aid,
            bvid = bvid,
            cid = cid
        ).dataOrThrow()
    }

    @AtLeastOneVideoId
    @McpTool(
        name = "bilibili_video_online_total_auto_cid",
        annotations = McpTool.McpAnnotations(
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
        ),
        description = """
            Get the current online viewer count for a Bilibili video by automatically resolving cid.
            Either aid or bvid must be provided.
            This tool first queries the video's page list, then uses the only available page cid to query online viewer count.
            Use this tool only for single-page Bilibili videos.
            If the video has multiple pages, call bilibili_video_online_total with an explicit cid instead.
            Read-only.

            Parameters:
            - aid: Optional Bilibili AV id, for example 170001.
            - bvid: Optional Bilibili BV id, for example BV1xx411c7mD.

            Returns:
            - total: Total online viewer count across all clients, displayed as Bilibili text, for example "10万+".
            - count: Current online viewer count on the web client, displayed as Bilibili text.
        """
    )
    fun getOnlineTotal(
        @McpToolParam(
            description = "Bilibili AV id, for example 170001. Either aid or bvid is required.",
            required = false
        )
        aid: String?,
        @McpToolParam(
            description = "Bilibili BV id, for example BV1xx411c7mD. Either aid or bvid is required.",
            required = false
        )
        bvid: String?,
    ): VideoOnlineTotalResponse {
        val pageList = videoClient.getPageList(
            aid = aid,
            bvid = bvid,
        ).dataOrThrow()

        if (pageList.isEmpty()) {
            throw BilibiliRequestValidationException("No video page was found for the provided aid or bvid.")
        }

        if (pageList.size > 1) {
            throw BilibiliRequestValidationException(
                "The video has multiple pages. Please call bilibili_video_online_total with an explicit cid."
            )
        }

        return videoClient.getOnlineTotal(
            aid = aid,
            bvid = bvid,
            cid = pageList.first().cid,
        ).dataOrThrow()
    }

    private fun BilibiliResponse<VideoViewResponse>.videoInfoDataOrThrow(
        aid: String?,
        bvid: String?
    ): VideoViewResponse {
        val videoId = buildVideoIdDescription(aid = aid, bvid = bvid)
        if (code != 0) {
            throw BilibiliApiException(
                biliCode = code,
                message = "Failed to get Bilibili video info for $videoId: ${describeVideoInfoError(code, message)}"
            )
        }

        return data ?: throw BilibiliApiException(
            biliCode = code,
            message = "Failed to get Bilibili video info for $videoId: API returned code=0 but data is null."
        )
    }

    private fun buildVideoIdDescription(aid: String?, bvid: String?): String {
        return listOfNotNull(
            aid?.takeIf { it.isNotBlank() }?.let { "aid=$it" },
            bvid?.takeIf { it.isNotBlank() }?.let { "bvid=$it" },
        ).joinToString(", ").ifBlank { "unknown video id" }
    }

    private fun describeVideoInfoError(code: Int, message: String?): String {
        val detail = when (code) {
            -400 -> "request parameters are invalid; provide a valid aid or bvid"
            -403 -> "permission denied; the video may require login or a valid SESSDATA cookie"
            -404 -> "video not found for the provided aid or bvid"
            62002 -> "video is not visible"
            62004 -> "video is still under review"
            62012 -> "video is visible only to its owner"
            else -> "Bilibili API returned an unhandled error code"
        }

        return if (message.isNullOrBlank()) {
            "$detail."
        } else {
            "$detail. API message: $message."
        }
    }
}
