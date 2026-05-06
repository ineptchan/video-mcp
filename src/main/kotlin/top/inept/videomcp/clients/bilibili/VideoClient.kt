package top.inept.videomcp.clients.bilibili

import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.service.annotation.GetExchange
import top.inept.videomcp.clients.bilibili.response.VideoOnlineTotalResponse
import top.inept.videomcp.clients.bilibili.response.VideoPageListResponse
import top.inept.videomcp.clients.bilibili.response.VideoViewResponse
import top.inept.videomcp.common.BilibiliResponse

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

    @GetExchange("/x/web-interface/view")
    fun getView(
        @RequestParam(required = false) aid: String?,
        @RequestParam(required = false) bvid: String?,
        @RequestHeader(name = "Cookie", required = false) cookie: String? = null,
    ): BilibiliResponse<VideoViewResponse>

    @GetExchange("/x/web-interface/wbi/view")
    fun getWbiView(
        @RequestParam(required = false) aid: String?,
        @RequestParam(required = false) bvid: String?,
        @RequestHeader(name = "Cookie", required = false) cookie: String? = null,
    ): BilibiliResponse<VideoViewResponse>
}
