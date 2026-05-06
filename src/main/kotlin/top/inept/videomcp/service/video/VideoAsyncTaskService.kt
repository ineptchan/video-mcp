package top.inept.videomcp.service.video

import jakarta.annotation.PreDestroy
import org.springframework.stereotype.Service
import top.inept.videomcp.service.video.model.VideoAnalyzeClipRequest
import top.inept.videomcp.service.video.model.VideoAnalyzeRequest
import top.inept.videomcp.service.video.model.VideoAsyncTaskCancelResult
import top.inept.videomcp.service.video.model.VideoAsyncTaskListResult
import top.inept.videomcp.service.video.model.VideoAsyncTaskSnapshot
import top.inept.videomcp.service.video.model.VideoAsyncTaskSubmitResult
import top.inept.videomcp.service.video.model.VideoTranscribeRequest
import java.time.Instant
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong

@Service
class VideoAsyncTaskService(
    private val transcriptionService: VideoTranscriptionService,
    private val analysisService: VideoAnalysisService,
    private val clipAnalysisService: VideoClipAnalysisService,
) {
    private val tasks = ConcurrentHashMap<String, TaskState>()
    private val sequence = AtomicLong()
    private val executor: ExecutorService = Executors.newFixedThreadPool(WORKER_COUNT) { runnable ->
        Thread(runnable, "video-task-worker-${sequence.incrementAndGet()}").apply {
            isDaemon = true
        }
    }

    fun submitTranscribe(request: VideoTranscribeRequest): VideoAsyncTaskSubmitResult {
        return submitTask(
            type = TYPE_TRANSCRIBE,
            request = mapOf(
                "source" to request.source,
                "language" to request.language,
                "diarization" to request.diarization,
                "format" to request.format
            )
        ) {
            transcriptionService.transcribe(request)
        }
    }

    fun submitAnalyze(request: VideoAnalyzeRequest): VideoAsyncTaskSubmitResult {
        return submitTask(
            type = TYPE_ANALYZE,
            request = mapOf(
                "source" to request.source,
                "analysisDepth" to request.analysisDepth,
                "focus" to request.focus,
                "frameSampling" to request.frameSampling,
                "modelProfile" to request.modelProfile,
                "language" to request.language
            )
        ) {
            analysisService.analyze(request)
        }
    }

    fun submitAnalyzeClip(request: VideoAnalyzeClipRequest): VideoAsyncTaskSubmitResult {
        return submitTask(
            type = TYPE_ANALYZE_CLIP,
            request = mapOf(
                "source" to request.source,
                "startSec" to request.startSec,
                "endSec" to request.endSec,
                "question" to request.question,
                "analysisDepth" to request.analysisDepth,
                "focus" to request.focus,
                "maxFrames" to request.maxFrames,
                "useCachedAnalysis" to request.useCachedAnalysis,
                "language" to request.language
            )
        ) {
            clipAnalysisService.analyze(request)
        }
    }

    internal fun submitTask(
        type: String,
        request: Map<String, Any?> = emptyMap(),
        operation: () -> Any?,
    ): VideoAsyncTaskSubmitResult {
        val id = "video-task-${Instant.now().toEpochMilli()}-${sequence.incrementAndGet()}"
        val task = TaskState(
            taskId = id,
            type = type,
            request = request,
            createdAt = Instant.now()
        )
        tasks[id] = task

        val future = executor.submit {
            task.startedAt = Instant.now()
            task.status = STATUS_RUNNING
            try {
                checkNotInterrupted(task)
                val result = operation()
                checkNotInterrupted(task)
                task.result = result
                task.status = STATUS_SUCCEEDED
            } catch (cause: CancellationException) {
                task.error = cause.message ?: "Task was cancelled."
                task.status = STATUS_CANCELLED
            } catch (cause: InterruptedException) {
                Thread.currentThread().interrupt()
                task.error = "Task was interrupted."
                task.status = STATUS_CANCELLED
            } catch (cause: Throwable) {
                if (task.cancelRequested || Thread.currentThread().isInterrupted) {
                    task.error = "Task was cancelled while running."
                    task.status = STATUS_CANCELLED
                } else {
                    task.error = describeThrowable(cause)
                    task.status = STATUS_FAILED
                }
            } finally {
                task.completedAt = Instant.now()
                trimCompletedTasks()
            }
        }
        task.future = future
        return VideoAsyncTaskSubmitResult(task.snapshot(includeResult = false))
    }

    fun getTask(taskId: String): VideoAsyncTaskSnapshot {
        val task = tasks[taskId] ?: throw IllegalArgumentException("Video task not found: $taskId")
        return task.snapshot(includeResult = true)
    }

    fun listTasks(status: String? = null, limit: Int? = null): VideoAsyncTaskListResult {
        val normalizedStatus = status?.trim()?.lowercase()?.takeIf(String::isNotBlank)
        val normalizedLimit = (limit ?: DEFAULT_LIST_LIMIT).coerceIn(1, MAX_LIST_LIMIT)
        val snapshots = tasks.values
            .asSequence()
            .filter { normalizedStatus == null || it.status == normalizedStatus }
            .sortedByDescending { it.createdAt }
            .take(normalizedLimit)
            .map { it.snapshot(includeResult = false) }
            .toList()
        return VideoAsyncTaskListResult(
            count = snapshots.size,
            tasks = snapshots
        )
    }

    fun cancelTask(taskId: String): VideoAsyncTaskCancelResult {
        val task = tasks[taskId] ?: throw IllegalArgumentException("Video task not found: $taskId")
        if (task.isTerminal()) {
            return VideoAsyncTaskCancelResult(
                taskId = task.taskId,
                status = task.status,
                cancelRequested = task.cancelRequested,
                message = "Task is already ${task.status}."
            )
        }

        task.cancelRequested = true
        val cancelled = task.future?.cancel(true) ?: false
        if (cancelled && task.status == STATUS_QUEUED) {
            task.status = STATUS_CANCELLED
            task.completedAt = Instant.now()
            task.error = "Task was cancelled before it started."
        } else if (!task.isTerminal()) {
            task.status = STATUS_CANCELLING
        }

        return VideoAsyncTaskCancelResult(
            taskId = task.taskId,
            status = task.status,
            cancelRequested = true,
            message = if (cancelled) {
                "Cancellation was requested."
            } else {
                "Cancellation was requested; the running operation may finish before it observes interruption."
            }
        )
    }

    @PreDestroy
    fun shutdown() {
        tasks.values.forEach { it.cancelRequested = true }
        executor.shutdownNow()
    }

    private fun checkNotInterrupted(task: TaskState) {
        if (task.cancelRequested || Thread.currentThread().isInterrupted) {
            throw CancellationException("Task was cancelled.")
        }
    }

    private fun trimCompletedTasks() {
        if (tasks.size <= MAX_RETAINED_TASKS) {
            return
        }
        val completed = tasks.values
            .filter(TaskState::isTerminal)
            .sortedBy { it.completedAt ?: it.createdAt }

        var overflow = tasks.size - MAX_RETAINED_TASKS
        for (task in completed) {
            if (overflow <= 0) {
                return
            }
            tasks.remove(task.taskId)
            overflow--
        }
    }

    private fun TaskState.snapshot(includeResult: Boolean): VideoAsyncTaskSnapshot {
        return VideoAsyncTaskSnapshot(
            taskId = taskId,
            type = type,
            status = status,
            createdAt = createdAt.toString(),
            startedAt = startedAt?.toString(),
            completedAt = completedAt?.toString(),
            cancelRequested = cancelRequested,
            request = request,
            result = if (includeResult) result else null,
            error = error
        )
    }

    private class TaskState(
        val taskId: String,
        val type: String,
        val request: Map<String, Any?>,
        val createdAt: Instant,
    ) {
        @Volatile
        var status: String = STATUS_QUEUED

        @Volatile
        var startedAt: Instant? = null

        @Volatile
        var completedAt: Instant? = null

        @Volatile
        var cancelRequested: Boolean = false

        @Volatile
        var result: Any? = null

        @Volatile
        var error: String? = null

        @Volatile
        var future: Future<*>? = null

        fun isTerminal(): Boolean = status in TERMINAL_STATUSES
    }

    private companion object {
        const val TYPE_TRANSCRIBE = "transcribe"
        const val TYPE_ANALYZE = "analyze"
        const val TYPE_ANALYZE_CLIP = "analyze_clip"
        const val STATUS_QUEUED = "queued"
        const val STATUS_RUNNING = "running"
        const val STATUS_CANCELLING = "cancelling"
        const val STATUS_SUCCEEDED = "succeeded"
        const val STATUS_FAILED = "failed"
        const val STATUS_CANCELLED = "cancelled"
        val TERMINAL_STATUSES = setOf(STATUS_SUCCEEDED, STATUS_FAILED, STATUS_CANCELLED)
        const val WORKER_COUNT = 2
        const val DEFAULT_LIST_LIMIT = 20
        const val MAX_LIST_LIMIT = 200
        const val MAX_RETAINED_TASKS = 200
    }
}
