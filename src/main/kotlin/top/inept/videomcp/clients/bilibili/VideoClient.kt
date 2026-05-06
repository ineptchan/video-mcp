package top.inept.videomcp.clients.bilibili

import com.fasterxml.jackson.annotation.JsonClassDescription
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.service.annotation.GetExchange
import top.inept.videomcp.common.BilibiliResponse
import top.inept.videomcp.common.Dimension

interface VideoClient {
    @GetExchange("/x/player/online/total")
    fun getOnlineTotal(
        @RequestParam(required = false) aid: String?,
        @RequestParam(required = false) bvid: String?,
        @RequestParam cid: Long
    ): BilibiliResponse<VideoOnlineTotalResponse>

    @GetExchange("/x/player/pagelist")
    fun getPageList(
        @RequestParam(required = false) aid: String?,
        @RequestParam(required = false) bvid: String?,
    ): BilibiliResponse<List<VideoPageListResponse>>
}

data class VideoPageListResponse(
    /**
     * 当前分P cid
     */
    val cid: Long,

    /**
     * 当前分P
     */
    val page: Int,

    /**
     * 视频来源
     * vupload：普通上传（B站）
     * hunan：芒果TV
     * qq：腾讯
     */
    val from: String,

    /**
     * 当前分P标题
     */
    val part: String,

    /**
     * 当前分P持续时间，单位为秒
     */
    val duration: Long,

    /**
     * 当前分P分辨率
     */
    val dimension: Dimension,
)

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonClassDescription("Real-time online viewer information for a Bilibili video.")
data class VideoOnlineTotalResponse(
    @field:JsonPropertyDescription("Displayed total real-time online viewer count across all clients, for example: 100K+.")
    val total: String,

    @field:JsonPropertyDescription("Displayed real-time online viewer count on the web client.")
    val count: String,
)