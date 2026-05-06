package top.inept.videomcp.clients.whisper.response

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhisperVerboseJsonResponse(
    val text: String? = null,
    val language: String? = null,
    val duration: Double? = null,
    val segments: List<WhisperSegment> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhisperSegment(
    val id: Int? = null,
    val start: Double? = null,
    val end: Double? = null,
    val text: String? = null,

    @param:JsonProperty("avg_logprob")
    @get:JsonProperty("avg_logprob")
    val avgLogprob: Double? = null,

    @param:JsonProperty("no_speech_prob")
    @get:JsonProperty("no_speech_prob")
    val noSpeechProb: Double? = null,
)
