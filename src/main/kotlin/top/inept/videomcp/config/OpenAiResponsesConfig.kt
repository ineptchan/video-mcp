package top.inept.videomcp.config

import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import top.inept.videomcp.config.properties.VideoAnalysisProperties
import java.time.Duration

@Configuration
class OpenAiResponsesConfig {
    @Bean
    fun openAIClient(properties: VideoAnalysisProperties): OpenAIClient {
        val openai = properties.openai
        return OpenAIOkHttpClient.builder()
            .baseUrl(openai.baseUrl.trimEnd('/'))
            .apiKey(openai.apiKey)
            .timeout(Duration.ofSeconds(openai.timeoutSeconds))
            .maxRetries(openai.maxRetries)
            .build()
    }
}
