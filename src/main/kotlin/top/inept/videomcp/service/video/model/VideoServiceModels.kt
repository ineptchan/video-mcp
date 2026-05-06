package top.inept.videomcp.service.video.model

import java.nio.file.Path
import kotlin.io.path.name

data class CachedVideoFile(
    val cacheKey: String,
    val fileName: String,
    val path: Path,
    val sizeBytes: Long,
)

data class VideoDownloadRequest(
    val sourceUrl: String,
    val cacheKey: String? = null,
    val cookiesFile: Path? = null,
    val forceRefresh: Boolean = false,
)

data class VideoDownloadResult(
    val cacheKey: String,
    val video: CachedVideoFile,
    val metadataJson: Path?,
    val command: List<String>,
    val stdout: String,
    val stderr: String,
)

data class PrepareVideoMaterialRequest(
    val sourceUrl: String,
    val cacheKey: String? = null,
    val cookiesFile: Path? = null,
    val forceRefresh: Boolean = false,
    val extractAudio: Boolean = true,
    val frameIntervalSeconds: Double = 30.0,
    val maxFrames: Int = 120,
)

data class PrepareVideoMaterialResult(
    val download: VideoDownloadResult,
    val probe: VideoProbeResult,
    val audio: ExtractAudioResult?,
    val frames: List<ExtractFrameResult>,
)

data class VideoProbeResult(
    val source: Path,
    val format: VideoFormatInfo?,
    val streams: List<VideoStreamInfo>,
    val rawJson: String,
)

data class VideoFormatInfo(
    val durationSeconds: Double?,
    val sizeBytes: Long?,
    val bitRate: Long?,
    val formatName: String?,
)

data class VideoStreamInfo(
    val index: Int,
    val codecType: String?,
    val codecName: String?,
    val width: Int?,
    val height: Int?,
    val durationSeconds: Double?,
    val bitRate: Long?,
)

data class ExtractAudioRequest(
    val source: Path,
    val cacheKey: String? = null,
    val outputFileName: String? = null,
    val sampleRate: Int = 16000,
    val channels: Int = 1,
)

data class ExtractAudioResult(
    val source: Path,
    val audio: CachedVideoFile,
    val command: List<String>,
)

data class ExtractFrameRequest(
    val source: Path,
    val cacheKey: String? = null,
    val timestampSeconds: Double,
    val outputFileName: String? = null,
)

data class ExtractFrameResult(
    val source: Path,
    val frame: CachedVideoFile,
    val command: List<String>,
)

data class CreateClipRequest(
    val source: Path,
    val cacheKey: String? = null,
    val startSeconds: Double,
    val durationSeconds: Double,
    val outputFileName: String? = null,
    val reencode: Boolean = false,
)

data class CreateClipResult(
    val source: Path,
    val clip: CachedVideoFile,
    val command: List<String>,
)

data class VideoTranscribeRequest(
    val source: String,
    val cacheKey: String? = null,
    val artifactPrefix: String? = null,
    val language: String = "auto",
    val diarization: Boolean = false,
    val format: String = "segments",
)

data class VideoTranscribeResult(
    val videoId: String,
    val language: String?,
    val durationSeconds: Double?,
    val format: String,
    val text: String,
    val content: String?,
    val segments: List<TranscriptSegment>,
    val resources: TranscriptResources,
    val warnings: List<String> = emptyList(),
    val modelInfo: VideoTranscribeModelInfo,
)

data class TranscriptSegment(
    val id: Int?,
    val start: Double,
    val end: Double,
    val speaker: String? = null,
    val text: String,
)

data class TranscriptResources(
    val json: TranscriptAsset,
    val plain: TranscriptAsset,
    val srt: TranscriptAsset,
    val vtt: TranscriptAsset,
)

data class TranscriptAsset(
    val uri: String,
    val path: String,
    val mimeType: String,
)

data class VideoTranscribeModelInfo(
    val asr: String,
    val endpoint: String,
)

data class VideoHealthCheckRequest(
    val probeRemote: Boolean = false,
)

data class VideoHealthCheckResult(
    val status: String,
    val checks: List<VideoHealthCheckItem>,
    val summary: VideoHealthCheckSummary,
)

data class VideoHealthCheckItem(
    val name: String,
    val status: String,
    val message: String,
    val details: Map<String, String> = emptyMap(),
)

data class VideoHealthCheckSummary(
    val ok: Int,
    val warning: Int,
    val error: Int,
)

data class VideoAsyncTaskSnapshot(
    val taskId: String,
    val type: String,
    val status: String,
    val createdAt: String,
    val startedAt: String? = null,
    val completedAt: String? = null,
    val cancelRequested: Boolean = false,
    val request: Map<String, Any?> = emptyMap(),
    val result: Any? = null,
    val error: String? = null,
)

data class VideoAsyncTaskSubmitResult(
    val task: VideoAsyncTaskSnapshot,
)

data class VideoAsyncTaskListResult(
    val count: Int,
    val tasks: List<VideoAsyncTaskSnapshot>,
)

data class VideoAsyncTaskCancelResult(
    val taskId: String,
    val status: String,
    val cancelRequested: Boolean,
    val message: String,
)

data class VideoAnalyzeClipRequest(
    val source: String,
    val startSec: Double,
    val endSec: Double,
    val question: String? = null,
    val analysisDepth: String = "balanced",
    val focus: List<String> = listOf("summary", "ocr", "visual_details", "actions"),
    val maxFrames: Int = 8,
    val useCachedAnalysis: Boolean = true,
    val language: String = "auto",
)

data class VideoAnalyzeRequest(
    val source: String,
    val analysisDepth: String = "balanced",
    val focus: List<String> = listOf("summary", "ocr", "qa_ready"),
    val frameSampling: VideoFrameSampling = VideoFrameSampling(),
    val modelProfile: String = "default",
    val language: String = "auto",
)

data class VideoFrameSampling(
    val strategy: String = "hybrid",
    val intervalSec: Double = 5.0,
    val maxFrames: Int = 120,
)

data class VideoAnalyzeResult(
    val videoId: String,
    val summary: String,
    val chapters: List<VideoChapter>,
    val timeline: List<VideoTimelineItem>,
    val evidence: List<VideoEvidence>,
    val resources: Map<String, String>,
    val warnings: List<String> = emptyList(),
    val modelInfo: VideoAnalyzeModelInfo,
)

data class VideoChapter(
    val start: Double,
    val end: Double,
    val title: String,
    val summary: String,
)

data class VideoTimelineItem(
    val start: Double,
    val end: Double,
    val transcript: String? = null,
    val ocr: List<String> = emptyList(),
    val visual: String,
    val events: List<String> = emptyList(),
    val confidence: Double,
    val assets: Map<String, String> = emptyMap(),
)

data class VideoEvidence(
    val start: Double,
    val end: Double,
    val kind: String,
    val text: String,
    val asset: String? = null,
)

data class VideoAnalyzeModelInfo(
    val api: String,
    val model: String,
    val frameCount: Int,
    val asr: String? = null,
    val endpoint: String,
)

data class VideoAnalyzeClipResult(
    val videoId: String,
    val clip: VideoClipRange,
    val answer: String? = null,
    val summary: String,
    val timeline: List<VideoClipTimelineItem>,
    val evidence: List<VideoClipEvidence>,
    val resources: Map<String, String>,
    val warnings: List<String> = emptyList(),
    val modelInfo: VideoAnalyzeClipModelInfo,
)

data class VideoClipRange(
    val startSec: Double,
    val endSec: Double,
    val durationSec: Double,
)

data class VideoClipTimelineItem(
    val start: Double,
    val end: Double,
    val transcript: String? = null,
    val ocr: List<String> = emptyList(),
    val visual: String,
    val events: List<String> = emptyList(),
    val confidence: Double,
    val assets: Map<String, String> = emptyMap(),
)

data class VideoClipEvidence(
    val start: Double,
    val end: Double,
    val kind: String,
    val text: String,
    val asset: String? = null,
)

data class VideoAnalyzeClipModelInfo(
    val api: String,
    val model: String,
    val frameCount: Int,
    val asr: String? = null,
    val endpoint: String,
)

data class PreparedVideoClipMaterial(
    val videoId: String,
    val videoFile: Path,
    val clip: VideoClipRange,
    val sourceDurationSeconds: Double?,
    val transcript: VideoTranscribeResult?,
    val frames: List<VideoClipFrame>,
    val resources: Map<String, String>,
    val warnings: List<String> = emptyList(),
)

data class PreparedVideoAnalysisMaterial(
    val videoId: String,
    val videoFile: Path,
    val durationSeconds: Double?,
    val transcript: VideoTranscribeResult?,
    val frames: List<VideoAnalysisFrame>,
    val resources: Map<String, String>,
    val warnings: List<String> = emptyList(),
)

data class VideoAnalysisFrame(
    val time: Double,
    val uri: String,
    val path: Path,
)

data class VideoClipFrame(
    val time: Double,
    val uri: String,
    val path: Path,
)

internal fun Path.asCacheKeyFallback(): String = fileName?.name ?: "video"
