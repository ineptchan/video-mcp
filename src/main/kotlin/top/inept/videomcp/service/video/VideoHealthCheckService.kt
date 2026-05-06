package top.inept.videomcp.service.video

import org.springframework.stereotype.Service
import top.inept.videomcp.config.properties.VideoAnalysisProperties
import top.inept.videomcp.config.properties.VideoProcessingProperties
import top.inept.videomcp.config.properties.VideoTranscriptionProperties
import top.inept.videomcp.exception.process.ExternalCommandException
import top.inept.videomcp.infrastructure.process.ExternalProcessRunner
import top.inept.videomcp.service.video.model.VideoHealthCheckItem
import top.inept.videomcp.service.video.model.VideoHealthCheckRequest
import top.inept.videomcp.service.video.model.VideoHealthCheckResult
import top.inept.videomcp.service.video.model.VideoHealthCheckSummary
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.Duration

@Service
class VideoHealthCheckService(
    private val cacheService: VideoCacheService,
    private val processRunner: ExternalProcessRunner,
    private val processingProperties: VideoProcessingProperties,
    private val transcriptionProperties: VideoTranscriptionProperties,
    private val analysisProperties: VideoAnalysisProperties,
) {
    fun check(request: VideoHealthCheckRequest = VideoHealthCheckRequest()): VideoHealthCheckResult {
        val checks = buildList {
            add(cacheDirectoryCheck())
            add(commandCheck("yt-dlp", processingProperties.executables.ytDlp))
            add(commandCheck("ffmpeg", processingProperties.executables.ffmpeg))
            add(commandCheck("ffprobe", processingProperties.executables.ffprobe))
            add(whisperConfigurationCheck())
            add(openAiConfigurationCheck())
            if (request.probeRemote) {
                whisperTranscriptionsUri()?.let { add(remoteEndpointCheck("whisper", it)) }
                openAiResponsesUri()?.let { add(remoteEndpointCheck("openai", it)) }
            }
        }
        val summary = VideoHealthCheckSummary(
            ok = checks.count { it.status == STATUS_OK },
            warning = checks.count { it.status == STATUS_WARNING },
            error = checks.count { it.status == STATUS_ERROR },
        )
        return VideoHealthCheckResult(
            status = when {
                summary.error > 0 -> STATUS_ERROR
                summary.warning > 0 -> STATUS_WARNING
                else -> STATUS_OK
            },
            checks = checks,
            summary = summary
        )
    }

    private fun cacheDirectoryCheck(): VideoHealthCheckItem {
        val root = cacheService.cacheRoot()
        val writable = runCatching {
            val probe = Files.createTempFile(root, ".health-check-", ".tmp")
            Files.deleteIfExists(probe)
            true
        }.getOrDefault(false)

        return if (Files.isDirectory(root) && writable) {
            ok(
                name = "cache",
                message = "Video cache directory is writable.",
                details = mapOf("path" to root.toString())
            )
        } else {
            error(
                name = "cache",
                message = "Video cache directory is not writable.",
                details = mapOf("path" to root.toString())
            )
        }
    }

    private fun commandCheck(name: String, executable: String): VideoHealthCheckItem {
        if (executable.isBlank()) {
            return error(
                name = name,
                message = "$name executable is blank.",
                details = mapOf("configuredExecutable" to executable)
            )
        }

        return try {
            val result = processRunner.run(
                command = listOf(executable, "--version"),
                workingDirectory = cacheService.cacheRoot(),
                timeout = COMMAND_TIMEOUT
            )
            val output = result.stdout.lineSequence().firstOrNull { it.isNotBlank() }
                ?: result.stderr.lineSequence().firstOrNull { it.isNotBlank() }
                ?: ""
            if (result.success) {
                ok(
                    name = name,
                    message = "$name is available.",
                    details = mapOf(
                        "configuredExecutable" to executable,
                        "resolvedExecutable" to result.command.first(),
                        "version" to output.take(200)
                    )
                )
            } else {
                warning(
                    name = name,
                    message = "$name --version exited with code ${result.exitCode}.",
                    details = mapOf(
                        "configuredExecutable" to executable,
                        "resolvedExecutable" to result.command.first(),
                        "output" to output.take(200)
                    )
                )
            }
        } catch (cause: ExternalCommandException) {
            val status = if (cause.result.exitCode == -1) STATUS_ERROR else STATUS_WARNING
            VideoHealthCheckItem(
                name = name,
                status = status,
                message = "$name check failed: ${cause.message}",
                details = mapOf(
                    "configuredExecutable" to executable,
                    "exitCode" to cause.result.exitCode.toString(),
                    "stderr" to cause.result.stderr.take(200)
                )
            )
        } catch (cause: Exception) {
            error(
                name = name,
                message = "$name is not available: ${cause.message}",
                details = mapOf("configuredExecutable" to executable)
            )
        }
    }

    private fun whisperConfigurationCheck(): VideoHealthCheckItem {
        if (httpBaseUri(transcriptionProperties.whisper.baseUrl) == null) {
            return error(
                name = "whisper-config",
                message = "Whisper base URL must be an HTTP(S) URL with a host.",
                details = mapOf("baseUrl" to transcriptionProperties.whisper.baseUrl)
            )
        }
        return ok(
            name = "whisper-config",
            message = "Whisper configuration is present.",
            details = mapOf(
                "baseUrl" to transcriptionProperties.whisper.baseUrl,
                "connectTimeoutSeconds" to transcriptionProperties.whisper.connectTimeoutSeconds.toString(),
                "readTimeoutSeconds" to transcriptionProperties.whisper.readTimeoutSeconds.toString(),
                "trustLocalhostCertificates" to transcriptionProperties.whisper.trustLocalhostCertificates.toString()
            )
        )
    }

    private fun openAiConfigurationCheck(): VideoHealthCheckItem {
        val openai = analysisProperties.openai
        val details = linkedMapOf(
            "baseUrl" to openai.baseUrl,
            "model" to openai.model.ifBlank { "<missing>" },
            "apiKeyConfigured" to openai.apiKey.isNotBlank().toString(),
            "timeoutSeconds" to openai.timeoutSeconds.toString(),
            "maxRetries" to openai.maxRetries.toString()
        )
        if (httpBaseUri(openai.baseUrl) == null) {
            return error(
                name = "openai-config",
                message = "OpenAI base URL must be an HTTP(S) URL with a host.",
                details = details
            )
        }
        if (openai.apiKey.isBlank() || openai.model.isBlank()) {
            return warning(
                name = "openai-config",
                message = "OpenAI analysis is not fully configured; video_analyze requires api key and model.",
                details = details
            )
        }
        return ok(
            name = "openai-config",
            message = "OpenAI analysis configuration is present.",
            details = details
        )
    }

    private fun remoteEndpointCheck(name: String, uri: URI): VideoHealthCheckItem {
        val client = HttpClient.newBuilder()
            .connectTimeout(REMOTE_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()
        val httpRequest = HttpRequest.newBuilder(uri)
            .timeout(REMOTE_TIMEOUT)
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .build()

        return runCatching {
            val response = client.send(httpRequest, HttpResponse.BodyHandlers.discarding())
            val statusCode = response.statusCode()
            if (statusCode < 500) {
                ok(
                    name = "$name-remote",
                    message = "$name endpoint responded.",
                    details = mapOf(
                        "uri" to uri.toString(),
                        "statusCode" to statusCode.toString()
                    )
                )
            } else {
                warning(
                    name = "$name-remote",
                    message = "$name endpoint returned HTTP $statusCode.",
                    details = mapOf(
                        "uri" to uri.toString(),
                        "statusCode" to statusCode.toString()
                    )
                )
            }
        }.getOrElse { cause ->
            error(
                name = "$name-remote",
                message = "Failed to reach $name endpoint: ${cause.message}",
                details = mapOf("uri" to uri.toString())
            )
        }
    }

    private fun whisperTranscriptionsUri(): URI? {
        return httpBaseUri(transcriptionProperties.whisper.baseUrl)
            ?.resolve("v1/audio/transcriptions")
    }

    private fun openAiResponsesUri(): URI? {
        return httpBaseUri(analysisProperties.openai.baseUrl)
            ?.resolve("responses")
    }

    private fun httpBaseUri(baseUrl: String): URI? {
        val uri = runCatching { URI.create(baseUrl.trim().trimEnd('/') + "/") }.getOrNull()
        return uri?.takeIf { it.scheme in setOf("http", "https") && !it.host.isNullOrBlank() }
    }

    private fun ok(name: String, message: String, details: Map<String, String> = emptyMap()): VideoHealthCheckItem {
        return VideoHealthCheckItem(name = name, status = STATUS_OK, message = message, details = details)
    }

    private fun warning(name: String, message: String, details: Map<String, String> = emptyMap()): VideoHealthCheckItem {
        return VideoHealthCheckItem(name = name, status = STATUS_WARNING, message = message, details = details)
    }

    private fun error(name: String, message: String, details: Map<String, String> = emptyMap()): VideoHealthCheckItem {
        return VideoHealthCheckItem(name = name, status = STATUS_ERROR, message = message, details = details)
    }

    private companion object {
        const val STATUS_OK = "ok"
        const val STATUS_WARNING = "warning"
        const val STATUS_ERROR = "error"
        val COMMAND_TIMEOUT: Duration = Duration.ofSeconds(5)
        val REMOTE_TIMEOUT: Duration = Duration.ofSeconds(5)
    }
}
