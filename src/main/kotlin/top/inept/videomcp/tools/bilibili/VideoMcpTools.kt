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
import top.inept.videomcp.service.video.VideoAnalysisService
import top.inept.videomcp.service.video.VideoClipAnalysisService
import top.inept.videomcp.service.video.VideoTranscriptionService
import top.inept.videomcp.service.video.model.VideoAnalyzeRequest
import top.inept.videomcp.service.video.model.VideoAnalyzeResult
import top.inept.videomcp.service.video.model.VideoAnalyzeClipRequest
import top.inept.videomcp.service.video.model.VideoAnalyzeClipResult
import top.inept.videomcp.service.video.model.VideoFrameSampling
import top.inept.videomcp.service.video.model.VideoTranscribeRequest
import top.inept.videomcp.service.video.model.VideoTranscribeResult
import top.inept.videomcp.validation.bilibili.AtLeastOneBilibiliVideoSource
import top.inept.videomcp.validation.bilibili.AtLeastOneVideoId
import java.net.URI

@Validated
@Service
class VideoMcpTools(
    private val videoClient: VideoClient,
    private val transcriptionService: VideoTranscriptionService,
    private val analysisService: VideoAnalysisService,
    private val clipAnalysisService: VideoClipAnalysisService,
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

    @AtLeastOneBilibiliVideoSource
    @McpTool(
        name = "bilibili_video_transcribe",
        annotations = McpTool.McpAnnotations(
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
        ),
        description = """
            Transcribe a Bilibili video using yt-dlp download and the configured hwdsl2/whisper-server.
            Provide exactly one preferred source form when possible: url, aid, or bvid.
            If url is provided it is used directly. Otherwise this tool builds a canonical Bilibili video URL from bvid or aid.

            Parameters:
            - url: Optional Bilibili video page URL, for example https://www.bilibili.com/video/BV1Sx421S7TV/.
            - aid: Optional Bilibili AV id, for example 13502509.
            - bvid: Optional Bilibili BV id, for example BV1Sx421S7TV.
            - language: Optional BCP-47 language code such as zh, en, ja. Use auto or omit for autodetect.
            - diarization: Optional. Defaults to false. Current whisper-server API does not expose diarization.
            - format: Optional. One of segments, srt, vtt, plain. Defaults to segments.

            Pipeline:
            - yt-dlp downloads the Bilibili video into data/video-cache.
            - ffprobe verifies the media and audio stream.
            - ffmpeg extracts 16 kHz mono WAV.
            - Whisper returns timestamped transcription.
            - transcript.json, transcript.txt, transcript.srt, and transcript.vtt are written as video:// resources.
        """
    )
    fun transcribeBilibiliVideo(
        @McpToolParam(
            description = "Bilibili video page URL, for example https://www.bilibili.com/video/BV1Sx421S7TV/.",
            required = false
        )
        url: String?,
        @McpToolParam(
            description = "Bilibili AV id, for example 13502509. Used when url is not provided.",
            required = false
        )
        aid: String?,
        @McpToolParam(
            description = "Bilibili BV id, for example BV1Sx421S7TV. Used when url is not provided.",
            required = false
        )
        bvid: String?,
        @McpToolParam(
            description = "Optional language code, such as zh, en, ja. Use auto when unknown.",
            required = false
        )
        language: String?,
        @McpToolParam(
            description = "Optional speaker diarization flag. Current whisper-server API does not expose diarization.",
            required = false
        )
        diarization: Boolean?,
        @McpToolParam(
            description = "Return format: segments, srt, vtt, or plain.",
            required = false
        )
        format: String?,
    ): VideoTranscribeResult {
        return transcriptionService.transcribe(
            VideoTranscribeRequest(
                source = bilibiliSourceUrl(url = url, aid = aid, bvid = bvid),
                language = language?.ifBlank { "auto" } ?: "auto",
                diarization = diarization ?: false,
                format = format?.ifBlank { "segments" } ?: "segments"
            )
        )
    }

    @McpTool(
        name = "bilibili_video_analyze",
        annotations = McpTool.McpAnnotations(
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
        ),
        description = """
            Analyze a whole Bilibili video using the OpenAI Responses API, not chat/completions.
            Provide exactly one preferred source form when possible: url, aid, or bvid.
            If url is provided it is used directly. Otherwise this tool builds a canonical Bilibili video URL from bvid or aid.

            Parameters:
            - url: Optional Bilibili video page URL, for example https://www.bilibili.com/video/BV1Sx421S7TV/.
            - aid: Optional Bilibili AV id, for example 13502509.
            - bvid: Optional Bilibili BV id, for example BV1Sx421S7TV.
            - analysisDepth: Optional. fast, balanced, or deep. Defaults to balanced.
            - focus: Optional comma-separated focus values: summary, ui, code, slides, charts, ocr, objects, actions, technical_details, qa_ready.
            - frameSamplingStrategy: Optional. scene_change, fixed_interval, or hybrid. Defaults to hybrid.
            - frameIntervalSec: Optional. Sampling interval in seconds. Defaults to 5.
            - maxFrames: Optional. 1..240. Defaults to 120.
            - modelProfile: Optional server-side profile label. Defaults to default.
            - language: Optional ASR language code. Defaults to auto.

            Pipeline:
            - yt-dlp downloads the Bilibili video into data/video-cache.
            - Whisper transcribes the full video when audio is available.
            - ffmpeg samples keyframes across the video.
            - The official OpenAI Java SDK calls POST /v1/responses with transcript plus keyframes.

            Returns:
            - videoId, summary, chapters, timeline, evidence, resources, warnings, and modelInfo.
            - modelInfo.api is responses.
        """
    )
    fun analyzeBilibiliVideo(
        @McpToolParam(
            description = "Bilibili video page URL, for example https://www.bilibili.com/video/BV1Sx421S7TV/.",
            required = false
        )
        url: String?,
        @McpToolParam(
            description = "Bilibili AV id, for example 13502509. Used when url is not provided.",
            required = false
        )
        aid: String?,
        @McpToolParam(
            description = "Bilibili BV id, for example BV1Sx421S7TV. Used when url is not provided.",
            required = false
        )
        bvid: String?,
        @McpToolParam(
            description = "Analysis depth: fast, balanced, or deep.",
            required = false
        )
        analysisDepth: String?,
        @McpToolParam(
            description = "Comma-separated focus values: summary, ui, code, slides, charts, ocr, objects, actions, technical_details, qa_ready.",
            required = false
        )
        focus: String?,
        @McpToolParam(
            description = "Frame sampling strategy: scene_change, fixed_interval, or hybrid.",
            required = false
        )
        frameSamplingStrategy: String?,
        @McpToolParam(
            description = "Frame sampling interval in seconds.",
            required = false
        )
        frameIntervalSec: Double?,
        @McpToolParam(
            description = "Maximum sampled keyframes to send to Responses API. Range: 1..240.",
            required = false
        )
        maxFrames: Int?,
        @McpToolParam(
            description = "Server-side model profile label, such as default or cloud-premium.",
            required = false
        )
        modelProfile: String?,
        @McpToolParam(
            description = "Optional ASR language code, such as zh, en, ja. Use auto when unknown.",
            required = false
        )
        language: String?,
    ): VideoAnalyzeResult {
        return analysisService.analyze(
            VideoAnalyzeRequest(
                source = bilibiliSourceUrl(url = url, aid = aid, bvid = bvid),
                analysisDepth = analysisDepth?.ifBlank { "balanced" } ?: "balanced",
                focus = parseAnalyzeFocus(focus),
                frameSampling = VideoFrameSampling(
                    strategy = frameSamplingStrategy?.ifBlank { "hybrid" } ?: "hybrid",
                    intervalSec = frameIntervalSec ?: 5.0,
                    maxFrames = maxFrames ?: 120
                ),
                modelProfile = modelProfile?.ifBlank { "default" } ?: "default",
                language = language?.ifBlank { "auto" } ?: "auto"
            )
        )
    }

    @McpTool(
        name = "bilibili_video_analyze_clip",
        annotations = McpTool.McpAnnotations(
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
        ),
        description = """
            Analyze a specific time range of a Bilibili video using the OpenAI Responses API, not chat/completions.
            Provide exactly one preferred source form when possible: url, aid, or bvid.
            If url is provided it is used directly. Otherwise this tool builds a canonical Bilibili video URL from bvid or aid.

            Parameters:
            - url: Optional Bilibili video page URL, for example https://www.bilibili.com/video/BV1Sx421S7TV/.
            - aid: Optional Bilibili AV id, for example 13502509.
            - bvid: Optional Bilibili BV id, for example BV1Sx421S7TV.
            - startSec: Required. Clip start time in seconds.
            - endSec: Required. Clip end time in seconds. Must be greater than startSec.
            - question: Optional focused question for this clip.
            - analysisDepth: Optional. fast, balanced, or deep. Defaults to balanced.
            - focus: Optional comma-separated focus values: summary, ui, code, slides, ocr, visual_details, actions, errors.
            - maxFrames: Optional. 1..24. Defaults to 8.
            - useCachedAnalysis: Optional. Reserved for cache reuse. Defaults to true.
            - language: Optional ASR language code. Defaults to auto.

            Pipeline:
            - yt-dlp downloads the Bilibili video into data/video-cache.
            - ffmpeg clips only the requested time range.
            - Whisper transcribes the short clip when audio is available.
            - ffmpeg extracts bounded keyframes for the clip.
            - The official OpenAI Java SDK calls POST /v1/responses with transcript plus keyframes.

            Returns:
            - videoId, clip, answer, summary, timeline, evidence, resources, warnings, and modelInfo.
            - modelInfo.api is responses.
        """
    )
    fun analyzeBilibiliVideoClip(
        @McpToolParam(
            description = "Bilibili video page URL, for example https://www.bilibili.com/video/BV1Sx421S7TV/.",
            required = false
        )
        url: String?,
        @McpToolParam(
            description = "Bilibili AV id, for example 13502509. Used when url is not provided.",
            required = false
        )
        aid: String?,
        @McpToolParam(
            description = "Bilibili BV id, for example BV1Sx421S7TV. Used when url is not provided.",
            required = false
        )
        bvid: String?,
        @McpToolParam(
            description = "Clip start time in seconds.",
            required = true
        )
        startSec: Double,
        @McpToolParam(
            description = "Clip end time in seconds. Must be greater than startSec.",
            required = true
        )
        endSec: Double,
        @McpToolParam(
            description = "Optional focused question for this clip.",
            required = false
        )
        question: String?,
        @McpToolParam(
            description = "Analysis depth: fast, balanced, or deep.",
            required = false
        )
        analysisDepth: String?,
        @McpToolParam(
            description = "Comma-separated focus values: summary, ui, code, slides, ocr, visual_details, actions, errors.",
            required = false
        )
        focus: String?,
        @McpToolParam(
            description = "Maximum keyframes to send to Responses API. Range: 1..24.",
            required = false
        )
        maxFrames: Int?,
        @McpToolParam(
            description = "Reserved for future cache reuse. Defaults to true.",
            required = false
        )
        useCachedAnalysis: Boolean?,
        @McpToolParam(
            description = "Optional ASR language code, such as zh, en, ja. Use auto when unknown.",
            required = false
        )
        language: String?,
    ): VideoAnalyzeClipResult {
        return clipAnalysisService.analyze(
            VideoAnalyzeClipRequest(
                source = bilibiliSourceUrl(url = url, aid = aid, bvid = bvid),
                startSec = startSec,
                endSec = endSec,
                question = question,
                analysisDepth = analysisDepth?.ifBlank { "balanced" } ?: "balanced",
                focus = parseFocus(focus),
                maxFrames = maxFrames ?: 8,
                useCachedAnalysis = useCachedAnalysis ?: true,
                language = language?.ifBlank { "auto" } ?: "auto"
            )
        )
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

    private fun parseFocus(focus: String?): List<String> {
        return focus
            ?.split(',')
            ?.mapNotNull { it.trim().takeIf(String::isNotBlank) }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf("summary", "ocr", "visual_details", "actions")
    }

    private fun parseAnalyzeFocus(focus: String?): List<String> {
        return focus
            ?.split(',')
            ?.mapNotNull { it.trim().takeIf(String::isNotBlank) }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf("summary", "ocr", "qa_ready")
    }

    private fun bilibiliSourceUrl(url: String?, aid: String?, bvid: String?): String {
        val explicitUrl = url?.takeIf { it.isNotBlank() }
        if (explicitUrl != null) {
            require(isBilibiliVideoUrl(explicitUrl)) {
                "url must be a Bilibili video page URL: $explicitUrl"
            }
            return normalizeBilibiliVideoUrl(explicitUrl)
        }

        val cleanBvid = bvid?.trim()?.takeIf { it.isNotBlank() }
        if (cleanBvid != null) {
            require(cleanBvid.matches(Regex("^BV[0-9A-Za-z]+$"))) {
                "bvid must look like a Bilibili BV id, for example BV1Sx421S7TV: $cleanBvid"
            }
            return "https://www.bilibili.com/video/$cleanBvid/"
        }

        val cleanAid = aid?.trim()?.takeIf { it.isNotBlank() }
        if (cleanAid != null) {
            require(cleanAid.all { it.isDigit() }) {
                "aid must contain only digits, for example 13502509: $cleanAid"
            }
            return "https://www.bilibili.com/video/av$cleanAid/"
        }

        throw BilibiliRequestValidationException("Either url, aid, or bvid must be provided.")
    }

    private fun isBilibiliVideoUrl(url: String): Boolean {
        val uri = runCatching { URI.create(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme in setOf("http", "https") &&
                (host == "www.bilibili.com" || host.endsWith(".bilibili.com")) &&
                uri.path.orEmpty().startsWith("/video/")
    }

    private fun normalizeBilibiliVideoUrl(url: String): String {
        val uri = URI.create(url)
        val p = uri.query
            ?.split('&')
            ?.firstOrNull { it.startsWith("p=") }
        val query = p?.let { "?$it" }.orEmpty()
        val path = uri.path.trimEnd('/').ifBlank { "/video/" }
        return "https://www.bilibili.com$path/$query"
    }
}
