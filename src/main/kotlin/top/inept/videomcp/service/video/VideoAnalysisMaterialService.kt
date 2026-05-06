package top.inept.videomcp.service.video

import org.springframework.stereotype.Service
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.readValue
import top.inept.videomcp.service.video.model.ExtractFrameRequest
import top.inept.videomcp.service.video.model.PreparedVideoAnalysisMaterial
import top.inept.videomcp.service.video.model.TranscriptAsset
import top.inept.videomcp.service.video.model.TranscriptResources
import top.inept.videomcp.service.video.model.TranscriptSegment
import top.inept.videomcp.service.video.model.VideoAnalysisFrame
import top.inept.videomcp.service.video.model.VideoAnalyzeRequest
import top.inept.videomcp.service.video.model.VideoDownloadRequest
import top.inept.videomcp.service.video.model.VideoFrameSampling
import top.inept.videomcp.service.video.model.VideoTranscribeModelInfo
import top.inept.videomcp.service.video.model.VideoTranscribeRequest
import top.inept.videomcp.service.video.model.VideoTranscribeResult
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.name

@Service
class VideoAnalysisMaterialService(
    private val cacheService: VideoCacheService,
    private val downloadService: YtDlpVideoDownloadService,
    private val processingService: FfmpegVideoProcessingService,
    private val transcriptionService: VideoTranscriptionService,
    private val objectMapper: ObjectMapper,
) {
    fun prepare(request: VideoAnalyzeRequest): PreparedVideoAnalysisMaterial {
        require(request.source.isNotBlank()) { "source must not be blank" }
        val sampling = normalizeSampling(request.frameSampling)

        val source = resolveVideoSource(request.source)
        val probe = processingService.probe(source.videoFile)
        val duration = probe.format?.durationSeconds
        val warnings = mutableListOf<String>()

        val transcript = cachedTranscript(source.videoId, request.language, duration)
            ?: runCatching {
                transcriptionService.transcribe(
                    VideoTranscribeRequest(
                        source = source.videoFile.toString(),
                        cacheKey = source.videoId,
                        language = request.language,
                        diarization = false,
                        format = "segments"
                    )
                )
            }.getOrElse { cause ->
                warnings.add("Video transcription failed: ${cause.message}")
                null
            }

        val frames = frameTimestamps(duration, sampling)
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
                    VideoAnalysisFrame(
                        time = timestamp,
                        uri = cacheService.resourceUri(source.videoId, frame.frame.fileName),
                        path = frame.frame.path
                    )
                }.getOrElse { cause ->
                    warnings.add("Failed to extract frame at ${timestamp}s: ${cause.message}")
                    null
                }
            }

        val resources = linkedMapOf<String, String>()
        transcript?.resources?.let {
            resources["fullTranscript"] = it.json.uri
            resources["transcriptText"] = it.plain.uri
            resources["transcriptSrt"] = it.srt.uri
            resources["transcriptVtt"] = it.vtt.uri
        }
        frames.firstOrNull()?.let { resources["keyframe"] = it.uri }
        val frameIndexFileName = frameIndexFileName(sampling)
        val frameIndexPath = cacheService.resolveInsideCache(source.videoId, frameIndexFileName)
        Files.writeString(
            frameIndexPath,
            objectMapper.writeValueAsString(
                mapOf(
                    "videoId" to source.videoId,
                    "durationSeconds" to duration,
                    "frameSampling" to sampling,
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

        return PreparedVideoAnalysisMaterial(
            videoId = source.videoId,
            videoFile = source.videoFile,
            durationSeconds = duration,
            transcript = transcript,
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

    private fun normalizeSampling(sampling: VideoFrameSampling): VideoFrameSampling {
        val strategy = sampling.strategy.ifBlank { "hybrid" }.lowercase()
        require(strategy in supportedStrategies) {
            "frameSampling.strategy must be one of ${supportedStrategies.joinToString(", ")}: ${sampling.strategy}"
        }
        require(sampling.intervalSec > 0) { "frameSampling.intervalSec must be positive" }
        require(sampling.maxFrames in 1..240) { "frameSampling.maxFrames must be between 1 and 240" }
        return sampling.copy(
            strategy = strategy,
            intervalSec = sampling.intervalSec,
            maxFrames = sampling.maxFrames
        )
    }

    private fun frameTimestamps(durationSeconds: Double?, sampling: VideoFrameSampling): List<Double> {
        if (durationSeconds == null || durationSeconds <= 0 || sampling.maxFrames <= 0) {
            return emptyList()
        }
        val interval = sampling.intervalSec.coerceAtLeast(0.5)
        val timestamps = mutableListOf<Double>()
        var timestamp = 0.0
        while (timestamp < durationSeconds && timestamps.size < sampling.maxFrames) {
            timestamps.add(timestamp.coerceIn(0.0, durationSeconds))
            timestamp += interval
        }
        if (timestamps.isEmpty()) {
            timestamps.add(0.0)
        }
        return timestamps.distinct()
    }

    private fun frameFileName(timestamp: Double): String {
        return "frame-${timestamp.toSafeToken()}.jpg"
    }

    private fun frameIndexFileName(sampling: VideoFrameSampling): String {
        return "frames-${sampling.strategy}-${sampling.intervalSec.toSafeToken()}-${sampling.maxFrames}.json"
    }

    private fun cachedTranscript(
        videoId: String,
        requestedLanguage: String,
        durationSeconds: Double?,
    ): VideoTranscribeResult? {
        val jsonPath = cacheService.resolveInsideCache(videoId, "transcript.json")
        if (!Files.isRegularFile(jsonPath)) {
            return null
        }

        return runCatching {
            val payload = objectMapper.readValue<CachedTranscriptPayload>(
                Files.readString(jsonPath, StandardCharsets.UTF_8)
            )
            val language = payload.language?.takeIf { it.isNotBlank() }
            if (!canUseCachedLanguage(requestedLanguage, language)) {
                return null
            }

            val plainPath = cacheService.resolveInsideCache(videoId, "transcript.txt")
            val srtPath = cacheService.resolveInsideCache(videoId, "transcript.srt")
            val vttPath = cacheService.resolveInsideCache(videoId, "transcript.vtt")
            val text = payload.text?.trim()?.takeIf { it.isNotBlank() }
                ?: existingText(plainPath)
                ?: TranscriptFormatter.toPlain(payload.segments, fallbackText = "")
            val plain = existingText(plainPath)
                ?: TranscriptFormatter.toPlain(payload.segments, fallbackText = text)
            val srt = existingText(srtPath)
                ?: TranscriptFormatter.toSrt(payload.segments)
            val vtt = existingText(vttPath)
                ?: TranscriptFormatter.toVtt(payload.segments)

            writeIfMissing(plainPath, plain)
            writeIfMissing(srtPath, srt)
            writeIfMissing(vttPath, vtt)

            VideoTranscribeResult(
                videoId = videoId,
                language = language,
                durationSeconds = durationSeconds,
                format = "segments",
                text = text,
                content = null,
                segments = payload.segments,
                resources = TranscriptResources(
                    json = transcriptAsset(videoId, jsonPath, "application/json"),
                    plain = transcriptAsset(videoId, plainPath, "text/plain"),
                    srt = transcriptAsset(videoId, srtPath, "application/x-subrip"),
                    vtt = transcriptAsset(videoId, vttPath, "text/vtt")
                ),
                modelInfo = VideoTranscribeModelInfo(
                    asr = "hwdsl2/whisper-server",
                    endpoint = "cache"
                )
            )
        }.getOrNull()
    }

    private fun canUseCachedLanguage(requestedLanguage: String, cachedLanguage: String?): Boolean {
        return requestedLanguage.isBlank() ||
                requestedLanguage.equals("auto", ignoreCase = true) ||
                cachedLanguage == null ||
                cachedLanguage.equals(requestedLanguage, ignoreCase = true)
    }

    private fun existingText(path: Path): String? {
        return if (Files.isRegularFile(path)) {
            Files.readString(path, StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
        } else {
            null
        }
    }

    private fun writeIfMissing(path: Path, text: String) {
        if (!Files.isRegularFile(path)) {
            Files.writeString(path, text, StandardCharsets.UTF_8)
        }
    }

    private fun transcriptAsset(videoId: String, path: Path, mimeType: String): TranscriptAsset {
        return TranscriptAsset(
            uri = cacheService.resourceUri(videoId, path.name),
            path = path.toAbsolutePath().normalize().toString(),
            mimeType = mimeType
        )
    }

    private fun Double.toSafeToken(): String {
        return toString().replace('.', '_').replace('-', '_')
    }

    private data class ResolvedVideoSource(
        val videoId: String,
        val videoFile: Path,
    )

    private data class CachedTranscriptPayload(
        val language: String? = null,
        val text: String? = null,
        val segments: List<TranscriptSegment> = emptyList(),
    )

    private companion object {
        val supportedStrategies = setOf("scene_change", "fixed_interval", "hybrid")
    }
}
