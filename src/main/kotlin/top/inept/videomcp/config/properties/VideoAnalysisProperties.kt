package top.inept.videomcp.config.properties

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "video.analysis")
data class VideoAnalysisProperties(
    val openai: OpenAi = OpenAi(),
) {
    data class OpenAi(
        val baseUrl: String = "https://api.openai.com/v1",
        val apiKey: String = "",
        val model: String = "",
        val maxOutputTokens: Long = 4096,
        val timeoutSeconds: Long = 120,
        val maxRetries: Int = 2,
    )
}
