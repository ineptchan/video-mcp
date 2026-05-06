package top.inept.videomcp.tools.video

import org.springframework.ai.mcp.annotation.McpTool
import org.springframework.ai.mcp.annotation.McpToolParam
import org.springframework.stereotype.Service
import org.springframework.validation.annotation.Validated
import top.inept.videomcp.service.video.VideoTranscriptionService
import top.inept.videomcp.service.video.model.VideoTranscribeRequest
import top.inept.videomcp.service.video.model.VideoTranscribeResult

@Validated
@Service
class VideoProcessingMcpTools(
    private val transcriptionService: VideoTranscriptionService,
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
}
