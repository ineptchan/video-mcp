package top.inept.videomcp.clients.whisper

import org.springframework.core.io.FileSystemResource
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.readValue
import top.inept.videomcp.clients.whisper.response.WhisperVerboseJsonResponse
import top.inept.videomcp.config.properties.VideoTranscriptionProperties
import top.inept.videomcp.exception.client.WhisperServerException
import java.net.URI
import java.net.http.HttpClient
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

@Component
class WhisperTranscriptionClient(
    private val objectMapper: ObjectMapper,
    private val properties: VideoTranscriptionProperties,
) {
    private val httpClient: HttpClient by lazy {
        val builder = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(properties.whisper.connectTimeoutSeconds))
        if (shouldTrustLocalhostCertificate()) {
            builder.sslContext(localTrustAllSslContext())
            builder.sslParameters(SSLParameters().apply { endpointIdentificationAlgorithm = "" })
        }
        builder.build()
    }

    private val restClient: RestClient by lazy {
        val requestFactory = JdkClientHttpRequestFactory(httpClient).apply {
            setReadTimeout(Duration.ofSeconds(properties.whisper.readTimeoutSeconds))
        }
        RestClient.builder()
            .requestFactory(requestFactory)
            .build()
    }

    fun transcribeVerboseJson(request: WhisperTranscriptionRequest): WhisperVerboseJsonResponse {
        require(Files.isRegularFile(request.audioFile)) {
            "audioFile must be an existing file: ${request.audioFile.toAbsolutePath().normalize()}"
        }

        val response = sendTranscriptionRequest(
            audioFile = request.audioFile,
            language = request.language,
            responseFormat = "verbose_json"
        )

        return runCatching {
            objectMapper.readValue<WhisperVerboseJsonResponse>(response)
        }.getOrElse { cause ->
            throw WhisperServerException(
                "Whisper server returned invalid verbose_json for ${request.audioFile}: ${cause.message}. Body=${response.take(1000)}",
                cause
            )
        }
    }

    fun endpoint(): String {
        return transcriptionsUri().toString()
    }

    private fun sendTranscriptionRequest(
        audioFile: Path,
        language: String?,
        responseFormat: String,
    ): String {
        val body = LinkedMultiValueMap<String, Any>().apply {
            add("file", FileSystemResource(audioFile.toAbsolutePath().normalize()))
            add("model", "whisper-1")
            add("response_format", responseFormat)
            add("temperature", "0")
            add("prompt", "")
            if (!language.isNullOrBlank() && !language.equals("auto", ignoreCase = true)) {
                add("language", language)
            }
        }

        return try {
            restClient.post()
                .uri(transcriptionsUri())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .accept(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String::class.java)
                ?: throw WhisperServerException("Whisper server returned an empty response body at ${transcriptionsUri()}.")
        } catch (cause: RestClientResponseException) {
            throw WhisperServerException(
                "Whisper server transcription failed with HTTP ${cause.statusCode.value()} at ${transcriptionsUri()}. " +
                    "Response body=${cause.responseBodyAsString.take(2000)}",
                cause
            )
        } catch (cause: RestClientException) {
            throw WhisperServerException(
                "Failed to call Whisper server at ${transcriptionsUri()}: ${cause.message}. " +
                    "This usually means the endpoint, protocol, or reverse proxy rejected the HTTP request. " +
                    "The Whisper server is expected to support HTTP/1.1 multipart/form-data at /v1/audio/transcriptions.",
                cause
            )
        } catch (cause: Exception) {
            if (cause is WhisperServerException) {
                throw cause
            }
            throw WhisperServerException(
                "Failed to call Whisper server at ${transcriptionsUri()}: ${cause.message}. " +
                    "Check that the reverse proxy is reachable and the certificate is trusted by the JVM, " +
                    "or set video.transcription.whisper.base-url to the direct Docker service URL. " +
                    "For local reverse proxies, video.transcription.whisper.trust-localhost-certificates=true enables local dev certificates.",
                cause
            )
        }
    }

    private fun transcriptionsUri(): URI {
        val normalizedBase = properties.whisper.baseUrl.trimEnd('/')
        return URI.create("$normalizedBase/v1/audio/transcriptions")
    }

    private fun shouldTrustLocalhostCertificate(): Boolean {
        val uri = runCatching { URI.create(properties.whisper.baseUrl) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return properties.whisper.trustLocalhostCertificates &&
            uri.scheme.equals("https", ignoreCase = true) &&
            host in setOf("localhost", "127.0.0.1", "::1")
    }

    private fun localTrustAllSslContext(): SSLContext {
        val trustManagers = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) = Unit
                override fun checkServerTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) = Unit
                override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = emptyArray()
            }
        )
        return SSLContext.getInstance("TLS").apply {
            init(null, trustManagers, java.security.SecureRandom())
        }
    }
}

data class WhisperTranscriptionRequest(
    val audioFile: Path,
    val language: String?,
)
