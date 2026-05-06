package top.inept.videomcp.config.properties

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "video.transcription")
data class VideoTranscriptionProperties(
    val whisper: Whisper = Whisper(),
) {
    data class Whisper(
        val baseUrl: String = "http://192.168.2.3:3002",
        val trustLocalhostCertificates: Boolean = false,
        val connectTimeoutSeconds: Long = 10,
        val readTimeoutSeconds: Long = 600,
    )
}
