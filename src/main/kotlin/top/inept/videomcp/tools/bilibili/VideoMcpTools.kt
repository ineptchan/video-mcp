package top.inept.videomcp.tools.bilibili

import jakarta.validation.constraints.Positive
import org.springframework.ai.mcp.annotation.McpTool
import org.springframework.ai.mcp.annotation.McpToolParam
import org.springframework.stereotype.Service
import org.springframework.validation.annotation.Validated
import top.inept.videomcp.clients.bilibili.VideoClient
import top.inept.videomcp.clients.bilibili.VideoOnlineTotalResponse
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
        name = "bilibili_video_online_total",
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
}