package top.inept.videomcp.service.video

import org.springframework.stereotype.Service
import tools.jackson.databind.ObjectMapper
import top.inept.videomcp.clients.whisper.WhisperTranscriptionClient
import top.inept.videomcp.clients.whisper.WhisperTranscriptionRequest
import top.inept.videomcp.clients.whisper.response.WhisperVerboseJsonResponse
import top.inept.videomcp.exception.client.WhisperServerException
import top.inept.videomcp.service.video.model.ExtractAudioRequest
import top.inept.videomcp.service.video.model.TranscriptAsset
import top.inept.videomcp.service.video.model.TranscriptResources
import top.inept.videomcp.service.video.model.TranscriptSegment
import top.inept.videomcp.service.video.model.VideoDownloadRequest
import top.inept.videomcp.service.video.model.VideoProbeResult
import top.inept.videomcp.service.video.model.VideoTranscribeModelInfo
import top.inept.videomcp.service.video.model.VideoTranscribeRequest
import top.inept.videomcp.service.video.model.VideoTranscribeResult
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.name

@Service
class VideoTranscriptionService(
    private val cacheService: VideoCacheService,
    private val downloadService: YtDlpVideoDownloadService,
    private val processingService: FfmpegVideoProcessingService,
    private val whisperClient: WhisperTranscriptionClient,
    private val objectMapper: ObjectMapper,
) {
    fun transcribe(request: VideoTranscribeRequest): VideoTranscribeResult {
        require(request.source.isNotBlank()) { "source must not be blank" }
        val format = normalizeFormat(request.format)
        val warnings = mutableListOf<String>()
        if (request.diarization) {
            warnings.add("Speaker diarization was requested, but hwdsl2/whisper-server does not expose diarization in its OpenAI-compatible API; speaker fields are null.")
        }

        val source = resolveVideoSource(request.source, request.cacheKey)
        val probe = processingService.probe(source.videoFile)
        if (probe.streams.none { it.codecType == "audio" }) {
            throw IllegalArgumentException(
                "Cannot transcribe videoId=${source.videoId}: no audio stream was found in ${source.videoFile}."
            )
        }

        val audio = processingService.extractAudio(
            ExtractAudioRequest(
                source = source.videoFile,
                cacheKey = source.videoId,
                outputFileName = "audio.wav",
                sampleRate = 16000,
                channels = 1
            )
        )

        val whisper = try {
            whisperClient.transcribeVerboseJson(
                WhisperTranscriptionRequest(
                    audioFile = audio.audio.path,
                    language = request.language
                )
            )
        } catch (cause: WhisperServerException) {
            throw WhisperServerException(
                "Failed to transcribe videoId=${source.videoId} from source=${request.source}. ${cause.message}",
                cause
            )
        }

        val segments = segmentsFrom(whisper, probe)
        val text = whisper.text?.trim()
            ?: TranscriptFormatter.toPlain(segments, fallbackText = "")
        val plain = TranscriptFormatter.toPlain(segments, fallbackText = text)
        val srt = TranscriptFormatter.toSrt(segments)
        val vtt = TranscriptFormatter.toVtt(segments)
        val language = languageOrRequested(whisper.language, request.language)
        val resources = writeTranscriptResources(
            videoId = source.videoId,
            artifactPrefix = request.artifactPrefix,
            text = text,
            plain = plain,
            srt = srt,
            vtt = vtt,
            language = language,
            segments = segments
        )

        return VideoTranscribeResult(
            videoId = source.videoId,
            language = language,
            durationSeconds = probe.format?.durationSeconds ?: whisper.duration,
            format = format,
            text = text,
            content = TranscriptFormatter.contentFor(format, text, segments),
            segments = segments,
            resources = resources,
            warnings = warnings,
            modelInfo = VideoTranscribeModelInfo(
                asr = "hwdsl2/whisper-server",
                endpoint = whisperClient.endpoint()
            )
        )
    }

    private fun resolveVideoSource(source: String, cacheKey: String?): ResolvedVideoSource {
        return if (source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true)) {
            val download = downloadService.download(VideoDownloadRequest(sourceUrl = source, cacheKey = cacheKey))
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
                videoId = cacheKey
                    ?.takeIf { it.isNotBlank() }
                    ?.let { cacheService.sanitizeFileName(it) }
                    ?: cacheService.cacheKeyForPath(path),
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

    private fun segmentsFrom(
        whisper: WhisperVerboseJsonResponse,
        probe: VideoProbeResult
    ): List<TranscriptSegment> {
        val segments = whisper.segments
            .filter { !it.text.isNullOrBlank() }
            .mapIndexed { index, segment ->
                TranscriptSegment(
                    id = segment.id ?: index,
                    start = segment.start ?: 0.0,
                    end = segment.end ?: segment.start ?: 0.0,
                    text = segment.text!!.trim()
                )
            }

        if (segments.isNotEmpty()) {
            return segments
        }

        val text = whisper.text?.trim()
        if (text.isNullOrBlank()) {
            return emptyList()
        }

        return listOf(
            TranscriptSegment(
                id = 0,
                start = 0.0,
                end = probe.format?.durationSeconds ?: whisper.duration ?: 0.0,
                text = text
            )
        )
    }

    private fun writeTranscriptResources(
        videoId: String,
        artifactPrefix: String?,
        text: String,
        plain: String,
        srt: String,
        vtt: String,
        language: String?,
        segments: List<TranscriptSegment>,
    ): TranscriptResources {
        val prefix = artifactPrefix
            ?.takeIf { it.isNotBlank() }
            ?.let { cacheService.sanitizeFileName(it) }
            ?.let { "$it-" }
            .orEmpty()
        val jsonPath = cacheService.resolveInsideCache(videoId, "${prefix}transcript.json")
        val plainPath = cacheService.resolveInsideCache(videoId, "${prefix}transcript.txt")
        val srtPath = cacheService.resolveInsideCache(videoId, "${prefix}transcript.srt")
        val vttPath = cacheService.resolveInsideCache(videoId, "${prefix}transcript.vtt")

        val transcriptJson = mapOf(
            "videoId" to videoId,
            "language" to language,
            "text" to text,
            "segments" to segments
        )
        Files.writeString(
            jsonPath,
            objectMapper.writeValueAsString(transcriptJson),
            StandardCharsets.UTF_8
        )
        Files.writeString(plainPath, plain, StandardCharsets.UTF_8)
        Files.writeString(srtPath, srt, StandardCharsets.UTF_8)
        Files.writeString(vttPath, vtt, StandardCharsets.UTF_8)

        return TranscriptResources(
            json = asset(videoId, jsonPath, "application/json"),
            plain = asset(videoId, plainPath, "text/plain"),
            srt = asset(videoId, srtPath, "application/x-subrip"),
            vtt = asset(videoId, vttPath, "text/vtt")
        )
    }

    private fun asset(videoId: String, path: Path, mimeType: String): TranscriptAsset {
        return TranscriptAsset(
            uri = cacheService.resourceUri(videoId, path.name),
            path = path.toAbsolutePath().normalize().toString(),
            mimeType = mimeType
        )
    }

    private fun normalizeFormat(format: String): String {
        val normalized = format.ifBlank { "segments" }.lowercase()
        require(normalized in supportedFormats) {
            "format must be one of ${supportedFormats.joinToString(", ")}: $format"
        }
        return normalized
    }

    private fun languageOrRequested(detected: String?, requested: String): String? {
        return detected?.takeIf { it.isNotBlank() }
            ?: requested.takeIf { it.isNotBlank() && !it.equals("auto", ignoreCase = true) }
    }

    private data class ResolvedVideoSource(
        val videoId: String,
        val videoFile: Path,
    )

    private companion object {
        val supportedFormats = setOf("segments", "srt", "vtt", "plain")
    }
}
