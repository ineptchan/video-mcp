package top.inept.videomcp.service.video

import org.springframework.stereotype.Service
import top.inept.videomcp.service.video.model.ExtractAudioRequest
import top.inept.videomcp.service.video.model.ExtractFrameRequest
import top.inept.videomcp.service.video.model.PrepareVideoMaterialRequest
import top.inept.videomcp.service.video.model.PrepareVideoMaterialResult
import top.inept.videomcp.service.video.model.VideoDownloadRequest

@Service
class VideoMaterialPreparationService(
    private val downloadService: YtDlpVideoDownloadService,
    private val processingService: FfmpegVideoProcessingService,
) {
    fun prepare(request: PrepareVideoMaterialRequest): PrepareVideoMaterialResult {
        require(request.frameIntervalSeconds > 0) { "frameIntervalSeconds must be positive" }
        require(request.maxFrames >= 0) { "maxFrames must be zero or positive" }

        val download = downloadService.download(
            VideoDownloadRequest(
                sourceUrl = request.sourceUrl,
                cacheKey = request.cacheKey,
                cookiesFile = request.cookiesFile,
                forceRefresh = request.forceRefresh
            )
        )
        val probe = processingService.probe(download.video.path)
        val audio = if (request.extractAudio) {
            processingService.extractAudio(
                ExtractAudioRequest(source = download.video.path)
            )
        } else {
            null
        }
        val frames = frameTimestamps(
            durationSeconds = probe.format?.durationSeconds,
            intervalSeconds = request.frameIntervalSeconds,
            maxFrames = request.maxFrames
        ).map { timestamp ->
            processingService.extractFrame(
                ExtractFrameRequest(
                    source = download.video.path,
                    timestampSeconds = timestamp
                )
            )
        }

        return PrepareVideoMaterialResult(
            download = download,
            probe = probe,
            audio = audio,
            frames = frames
        )
    }

    private fun frameTimestamps(
        durationSeconds: Double?,
        intervalSeconds: Double,
        maxFrames: Int
    ): List<Double> {
        if (durationSeconds == null || durationSeconds <= 0 || maxFrames == 0) {
            return emptyList()
        }

        val timestamps = mutableListOf<Double>()
        var timestamp = 0.0
        while (timestamp < durationSeconds && timestamps.size < maxFrames) {
            timestamps.add(timestamp)
            timestamp += intervalSeconds
        }
        return timestamps
    }
}
