package top.inept.videomcp.resources.bilibili

import org.springframework.ai.mcp.annotation.McpResource
import org.springframework.stereotype.Service

@Service
class BilibiliVideoResource {

    @McpResource(
        uri = "bilibili://video/tools",
        name = "Bilibili Video Tools",
        description = "Describe available Bilibili video MCP tools and their input requirements.",
        mimeType = "application/json"
    )
    fun videoTools(): String {
        return """
            {
              "name": "Bilibili Video Tools",
              "description": "Read-only MCP resources and tools for querying Bilibili video information.",
              "tools": [
                {
                  "name": "bilibili_video_info",
                  "description": "Get selected detailed metadata for a Bilibili video from the web view API.",
                  "requiredParams": [],
                  "optionalParams": ["aid", "bvid", "cookie"],
                  "validation": [
                    "Either aid or bvid must be provided.",
                    "cookie is optional and should contain a Cookie header value such as SESSDATA=... only when guest access is restricted."
                  ],
                  "returns": {
                    "bvid": "Bilibili BV id.",
                    "aid": "Bilibili AV id.",
                    "videos": "Total page count.",
                    "copyright": "Video copyright type.",
                    "pic": "Cover image URL.",
                    "title": "Video title.",
                    "pubdate": "Publish time as a Unix seconds timestamp.",
                    "ctime": "Upload/create time as a Unix seconds timestamp.",
                    "desc": "Video description.",
                    "state": "Video state code, for example 0 means public, -50 means owner-only, -100 means deleted by user.",
                    "duration": "Total duration in seconds.",
                    "owner": "Uploader information.",
                    "stat": "Video counters.",
                    "argue_info": "Warning or dispute information.",
                    "dynamic": "Dynamic text posted with the video.",
                    "cid": "First page cid.",
                    "dimension": "First page dimension. May be null or contain zero values for older videos.",
                    "pages": "Video page list. Each page dimension may be null for older videos.",
                    "subtitle": "Subtitle metadata.",
                    "is_cooperation": "Whether this is a cooperative submission, copied from rights.is_cooperation."
                  },
                  "notes": [
                    "Read-only.",
                    "Bilibili error responses are converted to explicit validation or API errors, including permission, not-found, invisible, reviewing, and owner-only cases."
                  ]
                },
                {
                  "name": "bilibili_video_online_total",
                  "description": "Get the current online viewer count for a specific Bilibili video page when cid is already known.",
                  "requiredParams": ["cid"],
                  "optionalParams": ["aid", "bvid"],
                  "validation": [
                    "Either aid or bvid must be provided.",
                    "cid must be a positive integer."
                  ],
                  "returns": {
                    "total": "Total online viewer count across all clients, displayed as Bilibili text, for example \"10万+\".",
                    "count": "Current online viewer count on the web client, displayed as Bilibili text."
                  },
                  "notes": [
                    "Read-only.",
                    "Use this tool when the concrete page cid is known."
                  ]
                },
                {
                  "name": "bilibili_video_online_total_auto_cid",
                  "description": "Get the current online viewer count for a single-page Bilibili video by automatically resolving cid from the page list.",
                  "requiredParams": [],
                  "optionalParams": ["aid", "bvid"],
                  "validation": [
                    "Either aid or bvid must be provided.",
                    "The target video must have exactly one page.",
                    "For multi-page videos, call bilibili_video_online_total with an explicit cid."
                  ],
                  "returns": {
                    "total": "Total online viewer count across all clients, displayed as Bilibili text, for example \"10万+\".",
                    "count": "Current online viewer count on the web client, displayed as Bilibili text."
                  },
                  "notes": [
                    "Read-only.",
                    "This tool calls the Bilibili page list API first to resolve cid."
                  ]
                },
                {
                  "name": "bilibili_video_transcribe",
                  "description": "Transcribe a Bilibili video by passing a Bilibili URL, aid, or bvid through yt-dlp, ffmpeg, and the configured hwdsl2/whisper-server.",
                  "requiredParams": [],
                  "optionalParams": ["url", "aid", "bvid", "language", "diarization", "format"],
                  "validation": [
                    "Either url, aid, or bvid must be provided.",
                    "url must be a Bilibili video page URL whose path starts with /video/.",
                    "bvid must look like BV1Sx421S7TV.",
                    "aid must contain only digits.",
                    "format must be one of segments, srt, vtt, plain."
                  ],
                  "pipeline": [
                    "If url is provided, yt-dlp downloads it directly.",
                    "If bvid is provided, the tool builds https://www.bilibili.com/video/{bvid}/.",
                    "If aid is provided, the tool builds https://www.bilibili.com/video/av{aid}/.",
                    "ffprobe verifies the downloaded media and audio stream.",
                    "ffmpeg extracts 16 kHz mono WAV.",
                    "Whisper transcribes with response_format=verbose_json.",
                    "transcript.json, transcript.txt, transcript.srt, and transcript.vtt are saved under data/video-cache and returned as video:// resources."
                  ],
                  "returns": {
                    "videoId": "Stable cache id for the Bilibili source URL.",
                    "language": "Detected or requested language.",
                    "durationSeconds": "Probed media duration.",
                    "text": "Full transcript text.",
                    "content": "Requested formatted output for plain, srt, or vtt; null for segments.",
                    "segments": "Timestamped transcript segments.",
                    "resources": "json, plain, srt, and vtt transcript assets.",
                    "warnings": "Non-fatal limitations, such as unsupported diarization.",
                    "modelInfo": "ASR adapter and endpoint information."
                  },
                  "notes": [
                    "This is not read-only on local disk because it writes cache and transcript files, but it is non-destructive.",
                    "yt-dlp, ffprobe, ffmpeg, and Whisper failures include stage-specific details."
                  ]
                },
                {
                  "name": "bilibili_video_analyze",
                  "description": "Analyze a whole Bilibili video by passing a Bilibili URL, aid, or bvid through yt-dlp, Whisper, keyframe sampling, and the OpenAI Responses API.",
                  "requiredParams": [],
                  "optionalParams": ["url", "aid", "bvid", "analysisDepth", "focus", "frameSamplingStrategy", "frameIntervalSec", "maxFrames", "modelProfile", "language"],
                  "validation": [
                    "Either url, aid, or bvid must be provided.",
                    "url must be a Bilibili video page URL whose path starts with /video/.",
                    "bvid must look like BV1Sx421S7TV.",
                    "aid must contain only digits.",
                    "analysisDepth should be fast, balanced, or deep.",
                    "focus is a comma-separated list such as summary,ocr,qa_ready.",
                    "frameSamplingStrategy should be scene_change, fixed_interval, or hybrid.",
                    "maxFrames should be in the 1..240 range."
                  ],
                  "pipeline": [
                    "If url is provided, yt-dlp downloads it directly.",
                    "If bvid is provided, the tool builds https://www.bilibili.com/video/{bvid}/.",
                    "If aid is provided, the tool builds https://www.bilibili.com/video/av{aid}/.",
                    "Whisper transcribes the full video when audio is available.",
                    "ffmpeg samples keyframes across the video.",
                    "The official OpenAI Java SDK calls POST /v1/responses with transcript plus keyframes; chat/completions is not used."
                  ],
                  "returns": {
                    "videoId": "Stable cache id for the Bilibili source URL.",
                    "summary": "Whole-video summary.",
                    "chapters": "Timestamped chapter summaries.",
                    "timeline": "Structured timestamped transcript/OCR/visual/events entries.",
                    "evidence": "Timestamped evidence with transcript, OCR, frame, or visual_reasoning kind.",
                    "resources": "video:// resource URIs for analysis, transcripts, keyframes, and keyframe index.",
                    "warnings": "Non-fatal limitations.",
                    "modelInfo": "Responses API model, endpoint, frame count, and ASR adapter information."
                  },
                  "notes": [
                    "This is not read-only on local disk because it writes cache, transcript, frame, and analysis files, but it is non-destructive.",
                    "The Bilibili wrapper reuses the same analysis implementation as video_analyze after canonicalizing the source URL."
                  ]
                },
                {
                  "name": "bilibili_video_analyze_clip",
                  "description": "Analyze a specific time range of a Bilibili video by passing a Bilibili URL, aid, or bvid through yt-dlp, ffmpeg, Whisper, keyframe extraction, and the OpenAI Responses API.",
                  "requiredParams": ["startSec", "endSec"],
                  "optionalParams": ["url", "aid", "bvid", "question", "analysisDepth", "focus", "maxFrames", "useCachedAnalysis", "language"],
                  "validation": [
                    "Either url, aid, or bvid must be provided.",
                    "url must be a Bilibili video page URL whose path starts with /video/.",
                    "bvid must look like BV1Sx421S7TV.",
                    "aid must contain only digits.",
                    "endSec must be greater than startSec.",
                    "analysisDepth should be fast, balanced, or deep.",
                    "focus is a comma-separated list such as summary,ocr,visual_details,actions.",
                    "maxFrames should be in the 1..24 range."
                  ],
                  "pipeline": [
                    "If url is provided, yt-dlp downloads it directly.",
                    "If bvid is provided, the tool builds https://www.bilibili.com/video/{bvid}/.",
                    "If aid is provided, the tool builds https://www.bilibili.com/video/av{aid}/.",
                    "ffmpeg clips only the requested time range.",
                    "Whisper transcribes the short clip when audio is available.",
                    "ffmpeg extracts bounded keyframes for the clip.",
                    "The official OpenAI Java SDK calls POST /v1/responses with transcript plus keyframes; chat/completions is not used."
                  ],
                  "returns": {
                    "videoId": "Stable cache id for the Bilibili source URL.",
                    "clip": "Analyzed start, end, and duration in seconds.",
                    "answer": "Direct answer when question is provided; otherwise a concise clip-level conclusion.",
                    "summary": "Clip summary.",
                    "timeline": "Structured timestamped transcript/OCR/visual/events entries.",
                    "evidence": "Timestamped evidence with transcript, OCR, frame, or visual_reasoning kind.",
                    "resources": "video:// resource URIs for clip, transcripts, keyframes, and keyframe index.",
                    "warnings": "Non-fatal limitations.",
                    "modelInfo": "Responses API model, endpoint, frame count, and ASR adapter information."
                  },
                  "notes": [
                    "This is not read-only on local disk because it writes cache, clip, transcript, and frame files, but it is non-destructive.",
                    "The Bilibili wrapper reuses the same analysis implementation as video_analyze_clip after canonicalizing the source URL."
                  ]
                }
              ]
            }
        """.trimIndent()
    }
}
