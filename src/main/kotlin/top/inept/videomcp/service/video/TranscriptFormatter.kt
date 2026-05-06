package top.inept.videomcp.service.video

import top.inept.videomcp.service.video.model.TranscriptSegment
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToLong

object TranscriptFormatter {
    fun toPlain(segments: List<TranscriptSegment>, fallbackText: String): String {
        return segments.joinToString(System.lineSeparator()) { it.text.trim() }
            .ifBlank { fallbackText.trim() }
    }

    fun toSrt(segments: List<TranscriptSegment>): String {
        return segments.mapIndexed { index, segment ->
            """
            ${index + 1}
            ${formatSrtTime(segment.start)} --> ${formatSrtTime(segment.end)}
            ${segment.text.trim()}
            """.trimIndent()
        }.joinToString(System.lineSeparator() + System.lineSeparator())
    }

    fun toVtt(segments: List<TranscriptSegment>): String {
        val cues = segments.joinToString(System.lineSeparator() + System.lineSeparator()) { segment ->
            """
            ${formatVttTime(segment.start)} --> ${formatVttTime(segment.end)}
            ${segment.text.trim()}
            """.trimIndent()
        }

        return if (cues.isBlank()) {
            "WEBVTT${System.lineSeparator()}"
        } else {
            "WEBVTT${System.lineSeparator()}${System.lineSeparator()}$cues"
        }
    }

    fun contentFor(format: String, text: String, segments: List<TranscriptSegment>): String? {
        return when (format.lowercase()) {
            "plain" -> toPlain(segments, text)
            "srt" -> toSrt(segments)
            "vtt" -> toVtt(segments)
            "segments" -> null
            else -> throw IllegalArgumentException("format must be one of segments, srt, vtt, plain: $format")
        }
    }

    private fun formatSrtTime(seconds: Double): String {
        val (hours, minutes, secs, millis) = splitTime(seconds)
        return "%02d:%02d:%02d,%03d".format(Locale.ROOT, hours, minutes, secs, millis)
    }

    private fun formatVttTime(seconds: Double): String {
        val (hours, minutes, secs, millis) = splitTime(seconds)
        return "%02d:%02d:%02d.%03d".format(Locale.ROOT, hours, minutes, secs, millis)
    }

    private fun splitTime(seconds: Double): TimeParts {
        val totalMillis = (seconds.coerceAtLeast(0.0) * 1000.0).roundToLong()
        val hours = floor(totalMillis / 3_600_000.0).toLong()
        val minutes = floor((totalMillis % 3_600_000) / 60_000.0).toLong()
        val secs = floor((totalMillis % 60_000) / 1000.0).toLong()
        val millis = totalMillis % 1000
        return TimeParts(hours, minutes, secs, millis)
    }

    private data class TimeParts(
        val hours: Long,
        val minutes: Long,
        val seconds: Long,
        val millis: Long,
    )
}
