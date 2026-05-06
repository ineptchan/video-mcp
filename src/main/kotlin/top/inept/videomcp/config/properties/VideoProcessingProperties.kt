package top.inept.videomcp.config.properties

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "video.processing")
data class VideoProcessingProperties(
    val executables: Executables = Executables(),
) {
    data class Executables(
        val ytDlp: String = "yt-dlp",
        val ffmpeg: String = "ffmpeg",
        val ffprobe: String = "ffprobe",
    )
}
