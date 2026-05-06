package top.inept.videomcp.service.video

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import org.springframework.stereotype.Service
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.readValue
import top.inept.videomcp.config.properties.VideoProcessingProperties
import top.inept.videomcp.exception.process.ExternalCommandException
import top.inept.videomcp.infrastructure.process.CommandResult
import top.inept.videomcp.infrastructure.process.ExternalProcessRunner
import top.inept.videomcp.service.video.model.CreateClipRequest
import top.inept.videomcp.service.video.model.CreateClipResult
import top.inept.videomcp.service.video.model.ExtractAudioRequest
import top.inept.videomcp.service.video.model.ExtractAudioResult
import top.inept.videomcp.service.video.model.ExtractFrameRequest
import top.inept.videomcp.service.video.model.ExtractFrameResult
import top.inept.videomcp.service.video.model.VideoFormatInfo
import top.inept.videomcp.service.video.model.VideoProbeResult
import top.inept.videomcp.service.video.model.VideoStreamInfo
import top.inept.videomcp.service.video.model.asCacheKeyFallback
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

@Service
class FfmpegVideoProcessingService(
    private val cacheService: VideoCacheService,
    private val processRunner: ExternalProcessRunner,
    private val objectMapper: ObjectMapper,
    private val properties: VideoProcessingProperties,
) {
    fun probe(source: Path): VideoProbeResult {
        val normalized = requireExistingFile(source, "source")
        val command = listOf(
            properties.executables.ffprobe,
            "-v",
            "error",
            "-show_format",
            "-show_streams",
            "-print_format",
            "json",
            normalized.toString()
        )
        val result = processRunner.run(
            command = command,
            workingDirectory = cacheService.cacheRoot(),
            timeout = PROBE_TIMEOUT
        )

        if (!result.success) {
            throw ExternalCommandException(
                result = result,
                message = "ffprobe failed for $normalized with exitCode=${result.exitCode}. stderr=${result.stderr.take(2000)}"
            )
        }

        val ffprobe = objectMapper.readValue<FfprobeOutput>(result.stdout)
        val streams = ffprobe.streams.map { stream ->
            VideoStreamInfo(
                index = stream.index ?: -1,
                codecType = stream.codecType,
                codecName = stream.codecName,
                width = stream.width,
                height = stream.height,
                durationSeconds = stream.duration?.toDoubleOrNull(),
                bitRate = stream.bitRate?.toLongOrNull(),
            )
        }

        return VideoProbeResult(
            source = normalized,
            format = ffprobe.format?.let {
                VideoFormatInfo(
                    durationSeconds = it.duration?.toDoubleOrNull(),
                    sizeBytes = it.size?.toLongOrNull(),
                    bitRate = it.bitRate?.toLongOrNull(),
                    formatName = it.formatName,
                )
            },
            streams = streams,
            rawJson = result.stdout
        )
    }

    fun extractAudio(request: ExtractAudioRequest): ExtractAudioResult {
        require(request.sampleRate > 0) { "sampleRate must be positive" }
        require(request.channels > 0) { "channels must be positive" }

        val source = requireExistingFile(request.source, "source")
        val cacheKey = request.cacheKey?.takeIf { it.isNotBlank() }
            ?.let { cacheService.sanitizeFileName(it) }
            ?: source.asCacheKeyFallback()
        val output = cacheService.resolveInsideCache(
            cacheKey = cacheKey,
            fileName = request.outputFileName ?: "${source.nameWithoutExtension}.audio.wav"
        )

        val command = listOf(
            properties.executables.ffmpeg,
            "-hide_banner",
            "-loglevel",
            "error",
            "-y",
            "-i",
            source.toString(),
            "-vn",
            "-map",
            "0:a:0",
            "-ac",
            request.channels.toString(),
            "-ar",
            request.sampleRate.toString(),
            "-c:a",
            "pcm_s16le",
            output.toString()
        )
        val result = runFfmpeg(command, output, AUDIO_TIMEOUT)

        return ExtractAudioResult(
            source = source,
            audio = cacheService.cachedFile(cacheKey, output),
            command = result.command
        )
    }

    fun extractFrame(request: ExtractFrameRequest): ExtractFrameResult {
        require(request.timestampSeconds >= 0) { "timestampSeconds must be zero or positive" }

        val source = requireExistingFile(request.source, "source")
        val cacheKey = request.cacheKey?.takeIf { it.isNotBlank() }
            ?.let { cacheService.sanitizeFileName(it) }
            ?: source.asCacheKeyFallback()
        val output = cacheService.resolveInsideCache(
            cacheKey = cacheKey,
            fileName = request.outputFileName ?: "${source.nameWithoutExtension}.${request.timestampSeconds.toSafeToken()}.jpg"
        )
        val command = listOf(
            properties.executables.ffmpeg,
            "-hide_banner",
            "-loglevel",
            "error",
            "-y",
            "-ss",
            request.timestampSeconds.toString(),
            "-i",
            source.toString(),
            "-frames:v",
            "1",
            "-q:v",
            "2",
            output.toString()
        )
        val result = runFfmpeg(command, output, FRAME_TIMEOUT)

        return ExtractFrameResult(
            source = source,
            frame = cacheService.cachedFile(cacheKey, output),
            command = result.command
        )
    }

    fun createClip(request: CreateClipRequest): CreateClipResult {
        require(request.startSeconds >= 0) { "startSeconds must be zero or positive" }
        require(request.durationSeconds > 0) { "durationSeconds must be positive" }

        val source = requireExistingFile(request.source, "source")
        val cacheKey = request.cacheKey?.takeIf { it.isNotBlank() }
            ?.let { cacheService.sanitizeFileName(it) }
            ?: source.asCacheKeyFallback()
        val extension = source.extension.ifBlank { "mp4" }
        val output = cacheService.resolveInsideCache(
            cacheKey = cacheKey,
            fileName = request.outputFileName
                ?: "${source.nameWithoutExtension}.${request.startSeconds.toSafeToken()}-${request.durationSeconds.toSafeToken()}.$extension"
        )
        val codecArguments = if (request.reencode) {
            listOf(
                "-c:v",
                "libx264",
                "-preset",
                "veryfast",
                "-crf",
                "23",
                "-c:a",
                "aac",
                "-b:a",
                "128k"
            )
        } else {
            listOf("-c", "copy", "-avoid_negative_ts", "make_zero")
        }
        val command = listOf(
            properties.executables.ffmpeg,
            "-hide_banner",
            "-loglevel",
            "error",
            "-y",
            "-ss",
            request.startSeconds.toString(),
            "-t",
            request.durationSeconds.toString(),
            "-i",
            source.toString()
        ) + codecArguments + output.toString()
        val result = runFfmpeg(command, output, CLIP_TIMEOUT)

        return CreateClipResult(
            source = source,
            clip = cacheService.cachedFile(cacheKey, output),
            command = result.command
        )
    }

    private fun runFfmpeg(command: List<String>, output: Path, timeout: Duration): CommandResult {
        val result = processRunner.run(
            command = command,
            workingDirectory = cacheService.cacheRoot(),
            timeout = timeout
        )
        if (!result.success) {
            throw ExternalCommandException(
                result = result,
                message = "ffmpeg failed with exitCode=${result.exitCode}. stderr=${result.stderr.take(2000)}"
            )
        }
        if (!Files.exists(output)) {
            throw IllegalStateException("ffmpeg finished successfully but expected output file was not created: $output")
        }
        return result
    }

    private fun requireExistingFile(path: Path, name: String): Path {
        val normalized = path.toAbsolutePath().normalize()
        require(Files.isRegularFile(normalized)) {
            "$name must be an existing file: $normalized"
        }
        return normalized
    }

    private fun Double.toSafeToken(): String {
        return toString().replace('.', '_').replace('-', '_')
    }

    private companion object {
        val PROBE_TIMEOUT: Duration = Duration.ofSeconds(30)
        val AUDIO_TIMEOUT: Duration = Duration.ofMinutes(10)
        val FRAME_TIMEOUT: Duration = Duration.ofMinutes(2)
        val CLIP_TIMEOUT: Duration = Duration.ofMinutes(10)
    }
}

@JsonIgnoreProperties(ignoreUnknown = true)
private data class FfprobeOutput(
    val streams: List<FfprobeStream> = emptyList(),
    val format: FfprobeFormat? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
private data class FfprobeStream(
    val index: Int? = null,

    @param:JsonProperty("codec_type")
    @get:JsonProperty("codec_type")
    val codecType: String? = null,

    @param:JsonProperty("codec_name")
    @get:JsonProperty("codec_name")
    val codecName: String? = null,

    val width: Int? = null,
    val height: Int? = null,
    val duration: String? = null,

    @param:JsonProperty("bit_rate")
    @get:JsonProperty("bit_rate")
    val bitRate: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
private data class FfprobeFormat(
    val duration: String? = null,
    val size: String? = null,

    @param:JsonProperty("bit_rate")
    @get:JsonProperty("bit_rate")
    val bitRate: String? = null,

    @param:JsonProperty("format_name")
    @get:JsonProperty("format_name")
    val formatName: String? = null,
)
