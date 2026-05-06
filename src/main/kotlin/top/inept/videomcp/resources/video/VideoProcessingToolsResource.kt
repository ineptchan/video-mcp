package top.inept.videomcp.resources.video

import org.springframework.ai.mcp.annotation.McpResource
import org.springframework.stereotype.Service
import io.modelcontextprotocol.spec.McpSchema
import top.inept.videomcp.service.video.VideoCacheService
import java.util.Base64
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.io.path.name

@Service
class VideoProcessingToolsResource(
    private val cacheService: VideoCacheService,
) {

    @McpResource(
        uri = "video://tools",
        name = "Video Processing Tools",
        description = "Describe high-level video MCP tools and their input/output contracts.",
        mimeType = "application/json"
    )
    fun videoTools(): String {
        return """
            {
              "name": "Video Processing Tools",
              "description": "High-level video tools. Internal steps such as yt-dlp download, ffmpeg extraction, and Whisper calls are services, not MCP tools.",
              "cache": {
                "root": "data/video-cache",
                "resourceUriPattern": "video://{videoId}/{assetName}"
              },
              "tools": [
                {
                  "name": "video_health_check",
                  "description": "Diagnose runtime dependencies and configuration for the video MCP server.",
                  "requiredParams": [],
                  "optionalParams": ["probeRemote"],
                  "params": {
                    "probeRemote": "Optional boolean. Defaults to false. When true, sends lightweight OPTIONS requests to configured Whisper and OpenAI endpoints."
                  },
                  "checks": [
                    "Cache directory exists and is writable.",
                    "yt-dlp, ffmpeg, and ffprobe are available and respond to --version.",
                    "Whisper base URL and timeout configuration are valid.",
                    "OpenAI base URL, model, API key presence, timeout, and retries are valid.",
                    "Optional remote endpoint reachability checks when probeRemote=true."
                  ],
                  "returns": {
                    "status": "ok, warning, or error.",
                    "checks": "Individual check results with name, status, message, and details.",
                    "summary": "Counts of ok, warning, and error checks."
                  }
                },
                {
                  "name": "video_task_submit_transcribe",
                  "description": "Submit a non-blocking transcription task. Parameters match video_transcribe.",
                  "requiredParams": ["source"],
                  "optionalParams": ["language", "diarization", "format"],
                  "returns": {
                    "task": "Queued task snapshot with taskId, type=transcribe, status, timestamps, and request summary."
                  }
                },
                {
                  "name": "video_task_submit_analyze",
                  "description": "Submit a non-blocking whole-video analysis task. Parameters match video_analyze.",
                  "requiredParams": ["source"],
                  "optionalParams": ["analysisDepth", "focus", "frameSamplingStrategy", "frameIntervalSec", "maxFrames", "modelProfile", "language"],
                  "returns": {
                    "task": "Queued task snapshot with taskId, type=analyze, status, timestamps, and request summary."
                  }
                },
                {
                  "name": "video_task_submit_analyze_clip",
                  "description": "Submit a non-blocking clip analysis task. Parameters match video_analyze_clip.",
                  "requiredParams": ["source", "startSec", "endSec"],
                  "optionalParams": ["question", "analysisDepth", "focus", "maxFrames", "useCachedAnalysis", "language"],
                  "returns": {
                    "task": "Queued task snapshot with taskId, type=analyze_clip, status, timestamps, and request summary."
                  }
                },
                {
                  "name": "video_task_status",
                  "description": "Read one asynchronous video task. Completed tasks include result on success or error on failure/cancellation.",
                  "requiredParams": ["taskId"],
                  "optionalParams": [],
                  "returns": {
                    "taskId": "Task id.",
                    "status": "queued, running, cancelling, succeeded, failed, or cancelled.",
                    "result": "Present only when the task succeeded and this specific task is requested.",
                    "error": "Present when the task failed or was cancelled."
                  }
                },
                {
                  "name": "video_task_list",
                  "description": "List recent asynchronous video tasks without heavy result payloads.",
                  "requiredParams": [],
                  "optionalParams": ["status", "limit"],
                  "params": {
                    "status": "Optional filter: queued, running, cancelling, succeeded, failed, or cancelled.",
                    "limit": "Optional result limit. Defaults to 20, maximum 200."
                  }
                },
                {
                  "name": "video_task_cancel",
                  "description": "Request best-effort cancellation for an asynchronous video task.",
                  "requiredParams": ["taskId"],
                  "optionalParams": [],
                  "notes": [
                    "External process steps observe interruption and are force-killed.",
                    "Remote HTTP calls may finish before cancellation is observed."
                  ]
                },
                {
                  "name": "video_transcribe",
                  "description": "Transcribe video or audio with timestamps using the configured hwdsl2/whisper-server OpenAI-compatible API.",
                  "requiredParams": ["source"],
                  "optionalParams": ["language", "diarization", "format"],
                  "params": {
                    "source": "Video URL, local file path, or file:// URI.",
                    "language": "Optional BCP-47 language code such as zh, en, ja. Defaults to auto.",
                    "diarization": "Optional boolean. Defaults to false. If true, a warning is returned because the configured whisper-server API does not provide speaker diarization.",
                    "format": "segments, srt, vtt, or plain. Defaults to segments."
                  },
                  "pipeline": [
                    "Resolve HTTP(S) sources with yt-dlp or local sources directly.",
                    "Probe media with ffprobe and fail clearly when no audio stream exists.",
                    "Extract 16 kHz mono WAV with ffmpeg.",
                    "Call POST /v1/audio/transcriptions with response_format=verbose_json.",
                    "Write transcript.json, transcript.txt, transcript.srt, and transcript.vtt under data/video-cache."
                  ],
                  "returns": {
                    "videoId": "Stable cache id for the source.",
                    "language": "Detected language when returned by Whisper, otherwise the requested language when not auto.",
                    "durationSeconds": "Media duration when ffprobe can detect it.",
                    "text": "Full transcript text.",
                    "content": "Requested formatted content for plain, srt, or vtt; null for segments.",
                    "segments": "Timestamped transcript segments with start/end seconds and optional speaker.",
                    "resources": "json, plain, srt, and vtt transcript assets with video:// URI, local path, and mime type.",
                    "warnings": "Non-fatal limitations, for example unsupported diarization.",
                    "modelInfo": "ASR adapter and endpoint information."
                  },
                  "errors": [
                    "Blank source: source must not be blank.",
                    "Unsupported format: format must be one of segments, srt, vtt, plain.",
                    "Missing local file: source must be an existing local file, file URI, or HTTP(S) URL.",
                    "No audio stream: Cannot transcribe videoId=... because no audio stream was found.",
                    "yt-dlp, ffprobe, or ffmpeg failures include exit code and stderr excerpt.",
                    "Whisper server failures include endpoint, HTTP status or connection/certificate hint, and response body excerpt."
                  ]
                },
                {
                  "name": "video_analyze",
                  "description": "Analyze a whole video with transcript, sampled keyframes, chapters, timeline, evidence, and OpenAI Responses API visual reasoning.",
                  "requiredParams": ["source"],
                  "optionalParams": ["analysisDepth", "focus", "frameSamplingStrategy", "frameIntervalSec", "maxFrames", "modelProfile", "language"],
                  "params": {
                    "source": "Video URL, local file path, or file:// URI.",
                    "analysisDepth": "fast, balanced, or deep. Defaults to balanced.",
                    "focus": "Comma-separated values: summary, ui, code, slides, charts, ocr, objects, actions, technical_details, qa_ready.",
                    "frameSamplingStrategy": "scene_change, fixed_interval, or hybrid. Defaults to hybrid.",
                    "frameIntervalSec": "Frame sampling interval in seconds. Defaults to 5.",
                    "maxFrames": "Maximum sampled keyframes sent to Responses API. Range: 1..240, default 120.",
                    "modelProfile": "Server-side model profile label. Defaults to default.",
                    "language": "Optional ASR language code. Defaults to auto."
                  },
                  "pipeline": [
                    "Resolve HTTP(S) sources with yt-dlp or local sources directly.",
                    "Probe media with ffprobe.",
                    "Transcribe the full video when audio is available.",
                    "Sample keyframes across the video.",
                    "Call POST /v1/responses through the official OpenAI Java SDK, not chat/completions.",
                    "Return structured summary, chapters, timeline, evidence, and video:// resource URIs."
                  ],
                  "returns": {
                    "videoId": "Stable cache id for the source.",
                    "summary": "Whole-video summary.",
                    "chapters": "Timestamped chapter summaries.",
                    "timeline": "Timestamped visual/transcript events.",
                    "evidence": "Transcript, frame, OCR, or visual_reasoning evidence.",
                    "resources": "analysis, fullTranscript, transcriptText, transcriptSrt, transcriptVtt, keyframe, and keyframes video:// assets.",
                    "warnings": "Non-fatal limitations or partial processing failures.",
                    "modelInfo": "api=responses, configured model, frame count, ASR adapter, and endpoint."
                  },
                  "errors": [
                    "Missing OpenAI settings: OPENAI_API_KEY and OPENAI_MODEL must be configured.",
                    "Invalid analysisDepth, focus, or frameSampling values are returned as validation errors.",
                    "yt-dlp, ffprobe, ffmpeg, Whisper, or Responses API failures include stage-specific details."
                  ]
                },
                {
                  "name": "video_analyze_clip",
                  "description": "Analyze one time range with transcript, keyframes, and OpenAI Responses API visual reasoning.",
                  "requiredParams": ["source", "startSec", "endSec"],
                  "optionalParams": ["question", "analysisDepth", "focus", "maxFrames", "useCachedAnalysis", "language"],
                  "params": {
                    "source": "Video URL, local file path, or file:// URI.",
                    "startSec": "Clip start time in seconds.",
                    "endSec": "Clip end time in seconds; must be greater than startSec.",
                    "question": "Optional focused question for the clip.",
                    "analysisDepth": "fast, balanced, or deep. Defaults to balanced.",
                    "focus": "Comma-separated values: summary, ui, code, slides, ocr, visual_details, actions, errors.",
                    "maxFrames": "Maximum keyframes sent to Responses API. Range: 1..24, default 8.",
                    "useCachedAnalysis": "Reserved for cache reuse. Defaults to true.",
                    "language": "Optional ASR language code. Defaults to auto."
                  },
                  "pipeline": [
                    "Resolve HTTP(S) sources with yt-dlp or local sources directly.",
                    "Probe media with ffprobe and clip only the requested time range.",
                    "Transcribe the short clip when audio is available.",
                    "Extract bounded keyframes from the original video range.",
                    "Call POST /v1/responses through the official OpenAI Java SDK, not chat/completions.",
                    "Return structured timeline/evidence and video:// resource URIs."
                  ],
                  "returns": {
                    "videoId": "Stable cache id for the source.",
                    "clip": "startSec, endSec, and durationSec.",
                    "answer": "Direct answer when question is provided.",
                    "summary": "Concise clip conclusion.",
                    "timeline": "Timestamped visual/transcript events.",
                    "evidence": "Transcript, frame, OCR, or visual_reasoning evidence.",
                    "resources": "clip, transcript, and keyframe video:// assets.",
                    "warnings": "Non-fatal limitations or partial processing failures.",
                    "modelInfo": "api=responses, configured model, frame count, ASR adapter, and endpoint."
                  },
                  "errors": [
                    "Missing OpenAI settings: OPENAI_API_KEY and OPENAI_MODEL must be configured.",
                    "Invalid range: endSec must be greater than startSec.",
                    "Invalid maxFrames: maxFrames must be between 1 and 24.",
                    "yt-dlp, ffprobe, ffmpeg, Whisper, or Responses API failures include stage-specific details."
                  ]
                }
              ]
            }
        """.trimIndent()
    }

    @McpResource(
        uri = "video://{videoId}/{assetName}",
        name = "Video Cache Asset",
        description = "Read cached transcript, clip, keyframe, and frame-index assets generated by video tools.",
        mimeType = "application/octet-stream"
    )
    fun videoCacheAsset(videoId: String, assetName: String): McpSchema.ReadResourceResult {
        val path = cacheService.existingResourceFile(
            cacheKey = videoId,
            fileName = assetName
        )
        val uri = cacheService.resourceUri(videoId, path.name)
        val mimeType = mimeTypeFor(path.name)
        val content: McpSchema.ResourceContents = if (isTextMimeType(mimeType)) {
            McpSchema.TextResourceContents(uri, mimeType, Files.readString(path, StandardCharsets.UTF_8))
        } else {
            val blob = Base64.getEncoder().encodeToString(Files.readAllBytes(path))
            McpSchema.BlobResourceContents(uri, mimeType, blob)
        }
        return McpSchema.ReadResourceResult(listOf(content))
    }

    private fun mimeTypeFor(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "json" -> "application/json"
            "txt" -> "text/plain"
            "srt" -> "application/x-subrip"
            "vtt" -> "text/vtt"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "mp4" -> "video/mp4"
            else -> "application/octet-stream"
        }
    }

    private fun isTextMimeType(mimeType: String): Boolean {
        return mimeType.startsWith("text/") || mimeType == "application/json"
    }
}
