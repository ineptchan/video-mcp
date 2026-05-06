package top.inept.videomcp.service.video

import org.springframework.stereotype.Service
import top.inept.videomcp.service.video.model.VideoDownloadRequest
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path

@Service
class VideoSourceResolver(
    private val cacheService: VideoCacheService,
    private val downloadService: YtDlpVideoDownloadService,
) {
    fun resolve(source: String, cacheKey: String? = null): ResolvedVideoSource {
        require(source.isNotBlank()) { "source must not be blank" }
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
}

data class ResolvedVideoSource(
    val videoId: String,
    val videoFile: Path,
)
