package top.inept.videomcp.service.video

import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlin.io.path.extension

internal fun analysisResourcesWithServerOverrides(
    modelResources: Map<String, String>,
    serverResources: Map<String, String>,
): Map<String, String> = modelResources + serverResources

internal fun dataUrl(path: Path): String {
    val mimeType = when (path.extension.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "application/octet-stream"
    }
    val encoded = Base64.getEncoder().encodeToString(Files.readAllBytes(path))
    return "data:$mimeType;base64,$encoded"
}

internal fun describeThrowable(cause: Throwable): String {
    val parts = mutableListOf<String>()
    readableExceptionValue(cause, "statusCode")?.let { parts.add("statusCode=$it") }
    readableExceptionValue(cause, "status")?.let { parts.add("status=$it") }
    readableExceptionValue(cause, "code")?.let { parts.add("code=$it") }
    readableExceptionValue(cause, "requestId")?.let { parts.add("requestId=$it") }
    readableExceptionValue(cause, "body")?.let { parts.add("body=${it.take(2000)}") }
    val message = cause.message?.takeIf { it.isNotBlank() }
    if (message != null) {
        parts.add("message=$message")
    }
    if (parts.isEmpty()) {
        parts.add("exception=${cause::class.qualifiedName ?: cause::class.simpleName}")
    }
    return parts.joinToString("; ")
}

private fun readableExceptionValue(cause: Throwable, methodName: String): String? {
    return runCatching {
        val method = cause.javaClass.methods.firstOrNull { method ->
            method.name == methodName && method.parameterCount == 0
        } ?: return null
        val value = method.invoke(cause) ?: return null
        value.toString().takeIf { it.isNotBlank() && it != "Optional.empty" }
    }.getOrNull()
}
