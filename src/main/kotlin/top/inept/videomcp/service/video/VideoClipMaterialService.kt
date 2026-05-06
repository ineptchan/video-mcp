package top.inept.videomcp.service.video

import org.springframework.stereotype.Service
import tools.jackson.databind.ObjectMapper
import top.inept.videomcp.service.video.model.CreateClipRequest
import top.inept.videomcp.service.video.model.ExtractFrameRequest
import top.inept.videomcp.service.video.model.PreparedVideoClipMaterial
import top.inept.videomcp.service.video.model.VideoAnalyzeClipRequest
import top.inept.videomcp.service.video.model.VideoClipFrame
import top.inept.videomcp.service.video.model.VideoClipRange
import top.inept.videomcp.service.video.model.VideoDownloadRequest
import top.inept.videomcp.service.video.model.VideoTranscribeRequest
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

@Service
class VideoClipMaterialService(
    private val cacheService: VideoCacheService,
    private val downloadService: YtDlpVideoDownloadService,
    private val processingService: FfmpegVideoProcessingService,
    private val transcriptionService: VideoTranscriptionService,
    private val objectMapper: ObjectMapper,
) {
    fun prepare(request: VideoAnalyzeClipRequest): PreparedVideoClipMaterial {
        require(request.source.isNotBlank()) { "source must not be blank" }
        require(request.startSec >= 0) { "startSec must be zero or positive" }
        require(request.endSec > request.startSec) { "endSec must be greater than startSec" }
        require(request.maxFrames in 1..24) { "maxFrames must be between 1 and 24" }

        val source = resolveVideoSource(request.source)
        val probe = processingService.probe(source.videoFile)
        val duration = probe.format?.durationSeconds
        if (duration != null) {
            require(request.startSec < duration) {
                "startSec must be less than source duration $duration"
            }
        }
        val endSec = duration?.let { minOf(request.endSec, it) } ?: request.endSec
        val warnings = mutableListOf<String>()
        if (duration != null && request.endSec > duration) {
            warnings.add("Requested endSec ${request.endSec} exceeded source duration $duration and was clamped to $endSec.")
        }
        val clip = VideoClipRange(
            startSec = request.startSec,
            endSec = endSec,
            durationSec = endSec - request.startSec
        )
        require(clip.durationSec > 0) { "clip duration must be positive" }

        val clipResult = processingService.createClip(
            CreateClipRequest(
                source = source.videoFile,
                cacheKey = source.videoId,
                startSeconds = clip.startSec,
                durationSeconds = clip.durationSec,
                outputFileName = clipFileName(clip),
                reencode = true
            )
        )
        val transcript = runCatching {
            transcriptionService.transcribe(
                VideoTranscribeRequest(
                    source = clipResult.clip.path.toString(),
                    cacheKey = source.videoId,
                    artifactPrefix = clipArtifactPrefix(clip),
                    language = request.language,
                    diarization = false,
                    format = "segments"
                )
            )
        }

        val transcriptResult = transcript.getOrElse { cause ->
            warnings.add("Clip transcription failed: ${cause.message}")
            null
        }

        val frames = frameTimestamps(clip, request.maxFrames)
            .mapNotNull { timestamp ->
                runCatching {
                    val frame = processingService.extractFrame(
                        ExtractFrameRequest(
                            source = source.videoFile,
                            cacheKey = source.videoId,
                            timestampSeconds = timestamp,
                            outputFileName = frameFileName(timestamp)
                        )
                    )
                    VideoClipFrame(
                        time = timestamp,
                        uri = cacheService.resourceUri(source.videoId, frame.frame.fileName),
                        path = frame.frame.path
                    )
                }.getOrElse { cause ->
                    warnings.add("Failed to extract frame at ${timestamp}s: ${cause.message}")
                    null
                }
            }

        val resources = linkedMapOf(
            "clip" to cacheService.resourceUri(source.videoId, clipResult.clip.fileName)
        )
        transcriptResult?.resources?.let {
            resources["transcript"] = it.json.uri
            resources["transcriptText"] = it.plain.uri
            resources["transcriptSrt"] = it.srt.uri
            resources["transcriptVtt"] = it.vtt.uri
        }
        frames.firstOrNull()?.let { resources["keyframe"] = it.uri }
        val frameIndexFileName = frameIndexFileName(clip)
        val frameIndexPath = cacheService.resolveInsideCache(source.videoId, frameIndexFileName)
        Files.writeString(
            frameIndexPath,
            objectMapper.writeValueAsString(
                mapOf(
                    "videoId" to source.videoId,
                    "clip" to clip,
                    "frames" to frames.map {
                        mapOf(
                            "time" to it.time,
                            "uri" to it.uri,
                            "path" to it.path.toAbsolutePath().normalize().toString()
                        )
                    }
                )
            ),
            StandardCharsets.UTF_8
        )
        resources["keyframes"] = cacheService.resourceUri(source.videoId, frameIndexFileName)

        return PreparedVideoClipMaterial(
            videoId = source.videoId,
            videoFile = source.videoFile,
            clip = clip,
            sourceDurationSeconds = duration,
            transcript = transcriptResult,
            frames = frames,
            resources = resources,
            warnings = warnings
        )
    }

    private fun resolveVideoSource(source: String): ResolvedVideoSource {
        return if (source.startsWith("http://", ignoreCase = true) || source.startsWith(
                "https://",
                ignoreCase = true
            )
        ) {
            val download = downloadService.download(VideoDownloadRequest(sourceUrl = source))
            ResolvedVideoSource(
                videoId = download.cacheKey,
                videoFile = download.video.path
            )
        } else {
            val path = pathFromSource(source)
            require(Files.isRegularFile(path)) {
                "source must be an existing local file, file URI, or HTTP(S) URL: $source"
            }
            ResolvedVideoSource(
                videoId = cacheService.cacheKeyForPath(path),
                videoFile = path
            )
        }
    }

    private fun pathFromSource(source: String): Path {
        val path = if (source.startsWith("file:", ignoreCase = true)) {
            Path.of(URI.create(source))
        } else {
            Path.of(source)
        }
        return path.toAbsolutePath().normalize()
    }

    private fun frameTimestamps(clip: VideoClipRange, maxFrames: Int): List<Double> {
        if (maxFrames <= 1 || clip.durationSec <= 0) {
            return listOf(clip.startSec)
        }
        val count = minOf(maxFrames, maxOf(1, kotlin.math.ceil(clip.durationSec / 2.0).toInt()))
        if (count == 1) {
            return listOf(clip.startSec)
        }
        val step = clip.durationSec / count
        return (0 until count).map { index ->
            clip.startSec + (step * index) + (step / 2.0)
        }.map { timestamp ->
            timestamp.coerceIn(clip.startSec, clip.endSec)
        }
    }

    private fun clipFileName(clip: VideoClipRange): String {
        return "${clipArtifactPrefix(clip)}.mp4"
    }

    private fun clipArtifactPrefix(clip: VideoClipRange): String {
        return "clip-${clip.startSec.toSafeToken()}-${clip.durationSec.toSafeToken()}"
    }

    private fun frameFileName(timestamp: Double): String {
        return "frame-${timestamp.toSafeToken()}.jpg"
    }

    private fun frameIndexFileName(clip: VideoClipRange): String {
        return "frames-${clip.startSec.toSafeToken()}-${clip.durationSec.toSafeToken()}.json"
    }

    private fun Double.toSafeToken(): String {
        return toString().replace('.', '_').replace('-', '_')
    }

    private data class ResolvedVideoSource(
        val videoId: String,
        val videoFile: Path,
    )
}
