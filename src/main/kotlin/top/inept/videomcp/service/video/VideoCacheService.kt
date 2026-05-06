package top.inept.videomcp.service.video

import org.springframework.stereotype.Service
import top.inept.videomcp.service.video.model.CachedVideoFile
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

@Service
class VideoCacheService {
    private val cacheRoot: Path = Path.of("data", "video-cache").toAbsolutePath().normalize()

    fun cacheRoot(): Path {
        ensureCacheRoot()
        return cacheRoot
    }

    fun cacheDirectory(cacheKey: String): Path {
        val directory = cacheRoot().resolve(sanitizeFileName(cacheKey)).normalize()
        require(directory.startsWith(cacheRoot)) {
            "Resolved cache directory escapes video cache root: $directory"
        }
        directory.createDirectories()
        return directory
    }

    fun cacheKeyForSource(sourceUrl: String): String {
        val uriPart = runCatching {
            val uri = URI(sourceUrl)
            listOfNotNull(uri.host, uri.path.takeIf { !it.isNullOrBlank() }).joinToString("_")
        }.getOrDefault("video")
        return "${sanitizeFileName(uriPart).ifBlank { "video" }}-${sha256(sourceUrl).take(12)}"
    }

    fun cacheKeyForPath(path: Path): String {
        val normalized = path.toAbsolutePath().normalize()
        return "${sanitizeFileName(normalized.fileName?.name ?: "video")}-${sha256(normalized.toString()).take(12)}"
    }

    fun resourceUri(cacheKey: String, fileName: String): String {
        return "video://${sanitizeFileName(cacheKey)}/${sanitizeFileName(fileName)}"
    }

    fun sanitizeFileName(value: String): String {
        return value
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_', '.', '-')
            .take(120)
            .ifBlank { "video" }
    }

    fun resolveInsideCache(cacheKey: String, fileName: String): Path {
        val directory = cacheDirectory(cacheKey)
        val path = directory.resolve(sanitizeFileName(fileName)).normalize()
        require(path.startsWith(directory)) {
            "Resolved path escapes video cache directory: $path"
        }
        return path
    }

    fun existingResourceFile(cacheKey: String, fileName: String): Path {
        val directory = cacheDirectory(cacheKey)
        val path = directory
            .resolve(sanitizeFileName(fileName))
            .toAbsolutePath()
            .normalize()
        require(path.startsWith(directory)) {
            "Resolved resource path escapes video cache directory: $path"
        }
        require(isAllowedResourceFile(path.name)) {
            "Unsupported video resource asset: ${path.name}."
        }
        require(Files.isRegularFile(path)) {
            "Video resource does not exist: ${resourceUri(cacheKey, fileName)}"
        }
        return path
    }

    fun findDownloadedVideo(cacheKey: String): CachedVideoFile? {
        val directory = cacheDirectory(cacheKey)
        return Files.list(directory).use { stream ->
            stream
                .filter { it.isRegularFile() }
                .filter { it.isDownloadedVideoCandidate() }
                .map { it.toCachedVideoFile(cacheKey) }
                .sorted(downloadedVideoComparator)
                .findFirst()
                .orElse(null)
        }
    }

    fun cachedFile(cacheKey: String, path: Path): CachedVideoFile {
        val normalized = path.toAbsolutePath().normalize()
        require(normalized.startsWith(cacheDirectory(cacheKey))) {
            "Path is not inside the cache directory for key $cacheKey: $normalized"
        }
        return CachedVideoFile(
            cacheKey = cacheKey,
            fileName = normalized.name,
            path = normalized,
            sizeBytes = if (normalized.exists()) normalized.fileSize() else 0
        )
    }

    private fun ensureCacheRoot() {
        cacheRoot.createDirectories()
    }

    private fun sha256(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "m4v")
        val allowedResourceFiles = setOf(
            "transcript.json",
            "transcript.txt",
            "transcript.srt",
            "transcript.vtt",
            "analysis.json",
        )
        val downloadedVideoComparator: Comparator<CachedVideoFile> = compareBy<CachedVideoFile> {
            if (it.fileName.substringBeforeLast('.', "") == "video") {
                0
            } else {
                1
            }
        }.thenBy { it.fileName }

        fun Path.isDownloadedVideoCandidate(): Boolean {
            val extension = name.substringAfterLast('.', "").lowercase()
            val stem = name.substringBeforeLast('.', "")
            return extension in videoExtensions &&
                    stem != "video.info" &&
                    !stem.startsWith("clip-")
        }

        fun Path.toCachedVideoFile(cacheKey: String): CachedVideoFile {
            return CachedVideoFile(
                cacheKey = cacheKey,
                fileName = name,
                path = toAbsolutePath().normalize(),
                sizeBytes = fileSize()
            )
        }

        fun isAllowedResourceFile(fileName: String): Boolean {
            return fileName in allowedResourceFiles ||
                    fileName.matches(Regex("""clip-[A-Za-z0-9._-]+-transcript\.(json|txt|srt|vtt)""")) ||
                    fileName.matches(Regex("""clip-[A-Za-z0-9._-]+\.mp4""")) ||
                    fileName.matches(Regex("""frame-[A-Za-z0-9._-]+\.jpg""")) ||
                    fileName.matches(Regex("""frames-[A-Za-z0-9._-]+\.json"""))
        }
    }
}
