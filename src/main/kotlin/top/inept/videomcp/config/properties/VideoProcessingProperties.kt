package top.inept.videomcp.config.properties

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "video.processing")
data class VideoProcessingProperties(
    val executables: Executables = Executables(),
    val bilibili: Bilibili = Bilibili(),
) {
    data class Executables(
        val ytDlp: String = "yt-dlp",
        val ffmpeg: String = "ffmpeg",
        val ffprobe: String = "ffprobe",
    )

    data class Bilibili(
        val cookiesFile: String = "",
    )
}
