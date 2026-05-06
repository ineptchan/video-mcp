package top.inept.videomcp.tools.video

import org.springframework.ai.mcp.annotation.McpTool
import org.springframework.ai.mcp.annotation.McpToolParam
import org.springframework.stereotype.Service
import org.springframework.validation.annotation.Validated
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

@Validated
@Service
class VideoProcessingMcpTools(
    private val transcriptionService: VideoTranscriptionService,
    private val analysisService: VideoAnalysisService,
    private val clipAnalysisService: VideoClipAnalysisService,
) {
    @McpTool(
        name = "video_transcribe",
        annotations = McpTool.McpAnnotations(
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
        ),
        description = """
            Transcribe video or audio into timestamped text using the configured hwdsl2/whisper-server.
            The server downloads HTTP(S) video sources with yt-dlp, probes media with ffprobe, extracts 16 kHz mono WAV with ffmpeg,
            calls OpenAI-compatible POST /v1/audio/transcriptions, and writes transcript resources under data/video-cache.

            Parameters:
            - source: Required. Video URL, audio/video local file path, or file:// URI.
            - language: Optional BCP-47 language code such as zh, en, ja. Use auto or omit for autodetect.
            - diarization: Optional. Defaults to false. Currently returns a warning when true because hwdsl2/whisper-server has no diarization field.
            - format: Optional. One of segments, srt, vtt, plain. Defaults to segments.

            Returns:
            - videoId: Stable cache id for the source.
            - language: Detected or requested language when available.
            - durationSeconds: Probed media duration when available.
            - text: Full transcript text.
            - segments: Timestamped transcript segments with start/end seconds.
            - content: Requested formatted content for plain, srt, or vtt; null for segments.
            - resources: transcript.json, transcript.txt, transcript.srt, and transcript.vtt resource metadata.
            - warnings and modelInfo.
        """
    )
    fun videoTranscribe(
        @McpToolParam(
            description = "Video URL, audio/video local file path, or file:// URI.",
            required = true
        )
        source: String,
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
                source = source,
                language = language?.ifBlank { "auto" } ?: "auto",
                diarization = diarization ?: false,
                format = format?.ifBlank { "segments" } ?: "segments"
            )
        )
    }

    @McpTool(
        name = "video_analyze",
        annotations = McpTool.McpAnnotations(
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
        ),
        description = """
            Analyze a whole video using the OpenAI Responses API, not chat/completions.
            The server resolves the source, transcribes the video when audio is available,
            samples keyframes, sends transcript plus images to POST /v1/responses through the official OpenAI Java SDK,
            and returns structured summary, chapters, timeline, evidence, and video:// resource URIs.

            Parameters:
            - source: Required. Video URL, local file path, or file:// URI.
            - analysisDepth: Optional. fast, balanced, or deep. Defaults to balanced.
            - focus: Optional comma-separated focus values: summary, ui, code, slides, charts, ocr, objects, actions, technical_details, qa_ready.
            - frameSamplingStrategy: Optional. scene_change, fixed_interval, or hybrid. Defaults to hybrid.
            - frameIntervalSec: Optional. Sampling interval in seconds. Defaults to 5.
            - maxFrames: Optional. 1..240. Defaults to 120.
            - modelProfile: Optional server-side profile label. Defaults to default.
            - language: Optional ASR language code. Defaults to auto.

            Returns:
            - videoId, summary, chapters, timeline, evidence, resources, warnings, and modelInfo.
            - modelInfo.api is responses.
        """
    )
    fun videoAnalyze(
        @McpToolParam(
            description = "Video URL, local file path, or file:// URI.",
            required = true
        )
        source: String,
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
                source = source,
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
        name = "video_analyze_clip",
        annotations = McpTool.McpAnnotations(
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
        ),
        description = """
            Analyze a specific time range of a video using the OpenAI Responses API, not chat/completions.
            The server resolves the source, clips only the requested range, transcribes that clip when audio is available,
            extracts bounded keyframes, sends transcript plus images to POST /v1/responses through the official OpenAI Java SDK,
            and returns structured timeline/evidence with video:// resource URIs.

            Parameters:
            - source: Required. Video URL, local file path, or file:// URI.
            - startSec: Required. Clip start time in seconds.
            - endSec: Required. Clip end time in seconds. Must be greater than startSec.
            - question: Optional focused question for this clip.
            - analysisDepth: Optional. fast, balanced, or deep. Defaults to balanced.
            - focus: Optional comma-separated focus values: summary, ui, code, slides, ocr, visual_details, actions, errors.
            - maxFrames: Optional. 1..24. Defaults to 8.
            - useCachedAnalysis: Optional. Reserved for cache reuse. Defaults to true.
            - language: Optional ASR language code. Defaults to auto.

            Returns:
            - videoId, clip, answer, summary, timeline, evidence, resources, warnings, and modelInfo.
            - modelInfo.api is responses.
        """
    )
    fun videoAnalyzeClip(
        @McpToolParam(
            description = "Video URL, local file path, or file:// URI.",
            required = true
        )
        source: String,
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
                source = source,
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
}
