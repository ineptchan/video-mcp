package top.inept.videomcp.service.video

import org.springframework.stereotype.Service
import top.inept.videomcp.config.properties.VideoProcessingProperties
import top.inept.videomcp.exception.process.ExternalCommandException
import top.inept.videomcp.infrastructure.process.ExternalProcessRunner
import top.inept.videomcp.service.video.model.VideoDownloadRequest
import top.inept.videomcp.service.video.model.VideoDownloadResult
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import kotlin.io.path.exists

@Service
class YtDlpVideoDownloadService(
    private val cacheService: VideoCacheService,
    private val processRunner: ExternalProcessRunner,
    private val properties: VideoProcessingProperties,
) {
    fun download(request: VideoDownloadRequest): VideoDownloadResult {
        require(request.sourceUrl.isNotBlank()) { "sourceUrl must not be blank" }

        val effectiveCookiesFile = request.cookiesFile ?: defaultCookiesFile(request.sourceUrl)
        val cacheKey = request.cacheKey?.takeIf { it.isNotBlank() }
            ?.let { cacheService.sanitizeFileName(it) }
            ?: cacheService.cacheKeyForSource(cacheSource(request.sourceUrl, effectiveCookiesFile))
        val cacheDirectory = cacheService.cacheDirectory(cacheKey)

        if (!request.forceRefresh) {
            val cached = cacheService.findDownloadedVideo(cacheKey)
            if (cached != null) {
                return VideoDownloadResult(
                    cacheKey = cacheKey,
                    video = cached,
                    metadataJson = metadataFile(cacheDirectory).takeIf { it.exists() },
                    command = emptyList(),
                    stdout = "cache hit",
                    stderr = ""
                )
            }
        }

        val command = buildCommand(
            sourceUrl = request.sourceUrl,
            cacheDirectory = cacheDirectory,
            cookiesFile = effectiveCookiesFile
        )
        val result = processRunner.run(
            command = command,
            workingDirectory = cacheDirectory,
            timeout = DOWNLOAD_TIMEOUT
        )

        if (!result.success) {
            throw ExternalCommandException(
                result = result,
                message = ytDlpFailureMessage(request.sourceUrl, result.exitCode, result.stderr)
            )
        }

        val downloaded = cacheService.findDownloadedVideo(cacheKey)
            ?: throw IllegalStateException("yt-dlp finished successfully but no downloaded video file was found in $cacheDirectory")

        return VideoDownloadResult(
            cacheKey = cacheKey,
            video = downloaded,
            metadataJson = metadataFile(cacheDirectory).takeIf { it.exists() },
            command = command,
            stdout = result.stdout,
            stderr = result.stderr
        )
    }

    private fun buildCommand(
        sourceUrl: String,
        cacheDirectory: Path,
        cookiesFile: Path?,
    ): List<String> {
        val outputTemplate = cacheDirectory.resolve("video.%(ext)s").toString()
        val command = mutableListOf(
            properties.executables.ytDlp,
            "--no-playlist",
            "--restrict-filenames",
            "--windows-filenames",
            "--no-part",
            "--write-info-json",
            "--no-write-playlist-metafiles",
            "--merge-output-format",
            "mp4",
            "--remux-video",
            "mp4",
            "--format",
            "bv*[ext=mp4]+ba[ext=m4a]/bv*+ba/b[ext=mp4]/b",
            "--output",
            outputTemplate,
            sourceUrl
        )

        if (cookiesFile != null) {
            val normalized = cookiesFile.toAbsolutePath().normalize()
            require(Files.exists(normalized)) {
                "cookiesFile does not exist: $normalized"
            }
            command.add(command.size - 1, "--cookies")
            command.add(command.size - 1, normalized.toString())
        }

        return command
    }

    private fun metadataFile(cacheDirectory: Path): Path {
        return cacheDirectory.resolve("video.info.json").toAbsolutePath().normalize()
    }

    private fun defaultCookiesFile(sourceUrl: String): Path? {
        if (!isBilibiliUrl(sourceUrl)) {
            return null
        }
        return properties.bilibili.cookiesFile
            .trim()
            .takeIf { it.isNotBlank() }
            ?.let(Path::of)
    }

    private fun cacheSource(sourceUrl: String, cookiesFile: Path?): String {
        if (cookiesFile == null) {
            return sourceUrl
        }
        val normalized = cookiesFile.toAbsolutePath().normalize()
        return "$sourceUrl#cookies=$normalized"
    }

    private fun ytDlpFailureMessage(sourceUrl: String, exitCode: Int, stderr: String): String {
        val stderrPreview = stderr.take(2000)
        val hint = if (isBilibiliUrl(sourceUrl) && stderr.contains("Unable to extract play info", ignoreCase = true)) {
            " Bilibili play info extraction failed; update yt-dlp on the Linux host and configure video.processing.bilibili.cookies-file / BILIBILI_COOKIES_FILE when the video requires login, region access, or anti-bot validation."
        } else {
            ""
        }
        return "yt-dlp failed with exitCode=$exitCode.$hint stderr=$stderrPreview"
    }

    private fun isBilibiliUrl(sourceUrl: String): Boolean {
        val host = runCatching { URI(sourceUrl).host?.lowercase() }.getOrNull()
        return host == "bilibili.com" || host == "www.bilibili.com" || host?.endsWith(".bilibili.com") == true
    }

    private companion object {
        val DOWNLOAD_TIMEOUT: Duration = Duration.ofMinutes(30)
    }
}
